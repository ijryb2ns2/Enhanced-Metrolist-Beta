package com.metrolist.shared.api.artwork

import com.metrolist.shared.network.ExpectedHttpFailureStatusCodes
import com.metrolist.shared.network.readTextLimited
import com.metrolist.shared.youtube.logging.YtLogger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.uuid.Uuid

// Login-free Spotify Canvas lookup for platforms without the JVM spotlib client (iOS/desktop):
// an anonymous client-token handshake plus Spotify's public persisted search query resolves the
// track id, and the canvas video itself comes from the same public canvas indexes the Android
// provider falls back to. Nothing here ever asks for a Spotify account.
@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
object SpotifyCanvasResolver {
    private const val UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    private const val CLIENT_TOKEN_URL = "https://clienttoken.spotify.com/v1/clienttoken"
    private const val PATHFINDER_URL = "https://api-partner.spotify.com/pathfinder/v2/query"
    private const val WEB_CLIENT_ID = "d8a5ed958d274c2e8ee717e6a4b0971d"
    private const val APP_VERSION = "1.2.96.390.gd46a85db"
    private const val SEARCH_HASH = "12d940b3f7381506a82ff5382eb59b0ed65118656e6bcdfbe4cebc528f75d29d"

    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    private val http by lazy {
        HttpClient {
            expectSuccess = false
            followRedirects = false
            install(HttpTimeout) {
                requestTimeoutMillis = 8_000
                connectTimeoutMillis = 8_000
                socketTimeoutMillis = 8_000
            }
        }
    }
    private val tokenMutex = Mutex()
    private var cachedToken: String? = null
    private var tokenExpiresAtMs = 0L

    suspend fun resolve(
        title: String,
        artist: String,
        album: String? = null,
        durationMs: Long? = null,
        primaryArtist: String? = null,
    ): String? =
        try {
            withTimeoutOrNull(8_000) {
                if (title.isBlank() || artist.isBlank()) return@withTimeoutOrNull null
                val token = clientToken() ?: return@withTimeoutOrNull null
                val trackId =
                    searchTrackId(token, title, artist, album, durationMs, primaryArtist)
                        ?: return@withTimeoutOrNull null
                publicCanvas(trackId)?.takeIf { trustedMedia(it) }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            YtLogger.w("Canvas", "Spotify canvas lookup failed (${error::class.simpleName})")
            null
        }

    private suspend fun clientToken(): String? =
        tokenMutex.withLock {
            val now = Clock.System.now().toEpochMilliseconds()
            cachedToken?.takeIf { now < tokenExpiresAtMs }?.let { return it }
            val payload =
                buildJsonObject {
                    put(
                        "client_data",
                        buildJsonObject {
                            put("client_version", APP_VERSION)
                            put("client_id", WEB_CLIENT_ID)
                            put(
                                "js_sdk_data",
                                buildJsonObject {
                                    put("device_brand", "unknown")
                                    put("device_model", "unknown")
                                    put("os", "ios")
                                    put("os_version", "unknown")
                                    put("device_id", Uuid.random().toString())
                                    put("device_type", "computer")
                                },
                            )
                        },
                    )
                }
            val response =
                http
                    .post(CLIENT_TOKEN_URL) {
                        header(HttpHeaders.UserAgent, UA)
                        header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                        header(HttpHeaders.Origin, "https://open.spotify.com")
                        header(HttpHeaders.Referrer, "https://open.spotify.com/")
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(JsonObject.serializer(), payload))
                    }
            if (!response.status.isSuccess()) return null
            val root = runCatching { json.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull() ?: return null
            val granted = root.obj("granted_token") ?: return null
            val token = granted.text("token") ?: return null
            val expiresAfterSec = granted.text("expires_after_seconds")?.toLongOrNull() ?: 1209600L
            cachedToken = token
            tokenExpiresAtMs = now + (expiresAfterSec * 1000L) - 60_000L
            token
        }

    private suspend fun searchTrackId(
        token: String,
        title: String,
        artist: String,
        album: String?,
        durationMs: Long?,
        primaryArtist: String?,
    ): String? {
        val variables =
            buildJsonObject {
                put("query", "$title $artist")
                put("limit", 10)
                put("offset", 0)
                put("numberOfTopResults", 10)
                put("includeArtistHasConcertsField", false)
                put("includeAudiobooks", true)
                put("includeAuthors", false)
                put("includePreReleases", true)
                put("includeAlbumPreReleases", false)
                put("includeEpisodeContentRatingsV2", true)
                put(
                    "sectionFilters",
                    buildJsonArray {
                        add("GENERIC")
                        add("VIDEO_CONTENT")
                    },
                )
            }
        val body =
            buildJsonObject {
                put("operationName", "searchTopResultsList")
                put("variables", variables)
                put(
                    "extensions",
                    buildJsonObject {
                        put(
                            "persistedQuery",
                            buildJsonObject {
                                put("version", 1)
                                put("sha256Hash", SEARCH_HASH)
                            },
                        )
                    },
                )
            }
        val response =
            http
                .post(PATHFINDER_URL) {
                    attributes.put(ExpectedHttpFailureStatusCodes, setOf(429))
                    header("client-token", token)
                    header(HttpHeaders.Accept, "application/json")
                    header(HttpHeaders.Origin, "https://open.spotify.com")
                    header(HttpHeaders.Referrer, "https://open.spotify.com/")
                    header("app-platform", "WebPlayer")
                    header("spotify-app-version", APP_VERSION)
                    header(HttpHeaders.UserAgent, UA)
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(JsonObject.serializer(), body))
                }
        if (!response.status.isSuccess()) return null
        val root = runCatching { json.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull() ?: return null
        val items =
            root
                .obj("data")
                ?.obj("searchV2")
                ?.obj("topResultsV2")
                ?.array("itemsV2")
                ?: return null
        val attempted = mutableSetOf<String>()
        for (element in items.take(10)) {
            val track = (element as? JsonObject)?.obj("item")?.obj("data") ?: continue
            if (track.text("__typename") != "Track") continue
            val id = track.text("id") ?: continue
            val artistNames =
                track
                    .obj("artists")
                    ?.array("items")
                    ?.mapNotNull { (it as? JsonObject)?.obj("profile")?.text("name") }
                    .orEmpty()
            if (!matches(
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    foundTitle = track.text("name"),
                    foundArtist = artistNames.joinToString(", "),
                    foundAlbum = track.obj("albumOfTrack")?.text("name"),
                    foundDurationMs = track.obj("duration")?.text("totalMilliseconds")?.toLongOrNull(),
                    primaryArtist = primaryArtist,
                    foundPrimaryArtist = artistNames.firstOrNull(),
                )
            ) {
                continue
            }
            if (attempted.add(id)) return id
        }
        return null
    }

    private suspend fun publicCanvas(trackId: String): String? {
        if (!trackId.matches(Regex("[A-Za-z0-9]{22}"))) return null
        val spicy =
            http
                .prepareGet("https://regional.canvasstore.slnode.spicylyrics.org/provider/canvaslist/$trackId")
                .readTextLimited(64 * 1024)
        if (spicy.status.isSuccess()) {
            val url =
                spicy.body
                    ?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
                    ?.obj("data")
                    ?.obj(trackId)
                    ?.text("url")
            if (trustedMedia(url)) return url
        }
        val aura =
            http
                .prepareGet("https://canvas.auramusic.site/api/canvas") {
                    attributes.put(ExpectedHttpFailureStatusCodes, setOf(HttpStatusCode.NotFound.value))
                    parameter("trackId", trackId)
                }.readTextLimited(256 * 1024)
        if (!aura.status.isSuccess()) return null
        return aura.body
            ?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            ?.text("canvasUrl")
    }

    internal fun trustedMedia(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val parsed = runCatching { Url(url) }.getOrNull() ?: return false
        return parsed.protocol == URLProtocol.HTTPS &&
            parsed.user == null &&
            parsed.password == null &&
            parsed.port == 443 &&
            (parsed.host == "scdn.co" || parsed.host.endsWith(".scdn.co"))
    }

    private fun words(value: String?): Set<String> =
        value
            ?.lowercase()
            .orEmpty()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() && it !in setOf("feat", "ft", "featuring", "official", "video", "audio") }
            .toSet()

    private fun similarity(
        left: String?,
        right: String?,
    ): Double {
        val a = words(left)
        val b = words(right)
        return if (a.isEmpty() || b.isEmpty()) 0.0 else a.intersect(b).size.toDouble() / maxOf(a.size, b.size)
    }

    private fun matches(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long?,
        foundTitle: String?,
        foundArtist: String?,
        foundAlbum: String?,
        foundDurationMs: Long?,
        primaryArtist: String?,
        foundPrimaryArtist: String?,
    ): Boolean {
        val requestedArtist = words(artist)
        val actualArtist = words(foundArtist)
        val requestedPrimary = words(primaryArtist)
        val actualPrimary = words(foundPrimaryArtist)
        val completeMatch = requestedArtist.isNotEmpty() && requestedArtist == actualArtist
        val primaryMatch = requestedPrimary.isNotEmpty() && requestedPrimary == actualPrimary
        if (!completeMatch && !primaryMatch) return false
        return similarity(title, foundTitle) >= 0.75 &&
            (durationMs == null || durationMs <= 0 || foundDurationMs == null || kotlin.math.abs(durationMs - foundDurationMs) <= 10_000) &&
            (album.isNullOrBlank() || foundAlbum.isNullOrBlank() || similarity(album, foundAlbum) >= 0.5)
    }
}

/**
 * True for the https `scdn.co` hosts Spotify Canvas videos are served from. Lock Screen animated
 * artwork downloads canvas masters through the same trusted-media pipeline as Apple motion artwork.
 */
internal fun isTrustedCanvasVideoUrl(url: String?): Boolean = SpotifyCanvasResolver.trustedMedia(url)

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
