package com.metrolist.shared.api.artwork

import com.metrolist.shared.network.ExpectedHttpFailureStatusCodes
import com.metrolist.shared.network.bodyAsTextLimited
import com.metrolist.shared.network.readTextLimited
import com.metrolist.shared.youtube.logging.YtLogger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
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
// an anonymous web-player access token + client-token handshake plus Spotify's public persisted
// search query resolves matching track ids, and the canvas video itself comes from the same public
// canvas indexes the Android provider falls back to. Nothing here ever asks for a Spotify account.
@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
object SpotifyCanvasResolver {
    private const val UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    private const val ACCESS_TOKEN_URL = "https://open.spotify.com/api/token"
    private const val EMBED_TOKEN_URL = "https://open.spotify.com/embed/track/4cOdK2wGLETKBW3PvgPWqT"
    private const val CLIENT_TOKEN_URL = "https://clienttoken.spotify.com/v1/clienttoken"
    private const val PATHFINDER_URL = "https://api-partner.spotify.com/pathfinder/v2/query"
    private const val WEB_CLIENT_ID = "d8a5ed958d274c2e8ee717e6a4b0971d"
    private const val APP_VERSION = "1.2.96.390.gd46a85db"
    private const val SEARCH_HASH = "12d940b3f7381506a82ff5382eb59b0ed65118656e6bcdfbe4cebc528f75d29d"
    private const val TOTP_SECRET = ",7/*F(\"rLJ2oxaKL^f+E1xvP@N"
    private const val TOTP_VERSION = 61
    private const val TOTP_PERIOD_SECONDS = 30L
    private const val MAX_CANDIDATE_TRACKS = 4
    private const val MAX_EMBED_HTML_BYTES = 512 * 1024
    private val nextDataRegex = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
    private val titleStopWords =
        setOf(
            "feat",
            "ft",
            "featuring",
            "official",
            "music",
            "video",
            "mv",
            "audio",
            "lyric",
            "lyrics",
            "visualizer",
            "hd",
            "4k",
        )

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
    private val accessTokenMutex = Mutex()
    private var cachedAccessToken: String? = null
    private var accessTokenExpiresAtMs = 0L

    suspend fun resolve(
        title: String,
        artist: String,
        album: String? = null,
        durationMs: Long? = null,
        primaryArtist: String? = null,
    ): String? =
        try {
            withTimeoutOrNull(12_000) {
                if (title.isBlank() || artist.isBlank()) return@withTimeoutOrNull null
                val clientTok = clientToken() ?: return@withTimeoutOrNull null
                val bearerTok = accessToken() ?: return@withTimeoutOrNull null
                val trackIds = searchTrackIds(clientTok, bearerTok, title, artist, album, durationMs, primaryArtist)
                for (trackId in trackIds.take(MAX_CANDIDATE_TRACKS)) {
                    val canvas = publicCanvas(trackId)?.takeIf { trustedMedia(it) }
                    if (canvas != null) return@withTimeoutOrNull canvas
                }
                null
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            YtLogger.w("Canvas", "Spotify canvas lookup failed (${error::class.simpleName})")
            null
        }

    private suspend fun accessToken(forceRefresh: Boolean = false): String? =
        accessTokenMutex.withLock {
            val now = Clock.System.now().toEpochMilliseconds()
            if (!forceRefresh) {
                cachedAccessToken?.takeIf { now < accessTokenExpiresAtMs }?.let { return it }
            }
            val fetched = fetchTotpAccessToken(now) ?: fetchEmbedAccessToken(now) ?: return null
            cachedAccessToken = fetched.first
            accessTokenExpiresAtMs = fetched.second
            fetched.first
        }

    private suspend fun invalidateAccessToken(failedToken: String) {
        accessTokenMutex.withLock {
            if (cachedAccessToken == failedToken) {
                cachedAccessToken = null
                accessTokenExpiresAtMs = 0L
            }
        }
    }

    private suspend fun fetchTotpAccessToken(nowMs: Long): Pair<String, Long>? =
        try {
            val code = totpCode(nowMs)
            val url = "$ACCESS_TOKEN_URL?reason=init&productType=web-player&totp=$code&totpServer=$code&totpVer=$TOTP_VERSION"
            val response =
                withTimeoutOrNull(5_000) {
                    http.get(url) {
                        attributes.put(ExpectedHttpFailureStatusCodes, setOf(400, 401, 403, 429))
                        header(HttpHeaders.UserAgent, UA)
                        header(HttpHeaders.Accept, "*/*")
                        header(HttpHeaders.Referrer, "https://open.spotify.com/")
                    }
                } ?: return null
            if (!response.status.isSuccess()) return null
            val root = runCatching { json.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull() ?: return null
            val token = root.text("accessToken")?.takeIf(String::isNotBlank) ?: return null
            val expMs = root.text("accessTokenExpirationTimestampMs")?.toLongOrNull() ?: (nowMs + 3_600_000L)
            token to (expMs - 60_000L).coerceAtLeast(nowMs + 30_000L)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }

    private suspend fun fetchEmbedAccessToken(nowMs: Long): Pair<String, Long>? =
        try {
            val response =
                withTimeoutOrNull(5_000) {
                    http.get(EMBED_TOKEN_URL) {
                        attributes.put(ExpectedHttpFailureStatusCodes, setOf(403, 404, 429))
                        header(HttpHeaders.UserAgent, UA)
                        header(HttpHeaders.Accept, "text/html")
                    }
                } ?: return null
            if (!response.status.isSuccess()) return null
            val html = response.bodyAsTextLimited(MAX_EMBED_HTML_BYTES) ?: return null
            val nextData = nextDataRegex.find(html)?.groupValues?.getOrNull(1) ?: return null
            val session =
                runCatching { json.parseToJsonElement(nextData) as? JsonObject }
                    .getOrNull()
                    ?.obj("props")
                    ?.obj("pageProps")
                    ?.obj("state")
                    ?.obj("settings")
                    ?.obj("session")
                    ?: return null
            val token = session.text("accessToken")?.takeIf(String::isNotBlank) ?: return null
            val expMs = session.text("accessTokenExpirationTimestampMs")?.toLongOrNull() ?: (nowMs + 3_600_000L)
            token to (expMs - 60_000L).coerceAtLeast(nowMs + 30_000L)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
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
                        attributes.put(ExpectedHttpFailureStatusCodes, setOf(429))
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

    private suspend fun searchTrackIds(
        clientToken: String,
        initialBearer: String,
        title: String,
        artist: String,
        album: String?,
        durationMs: Long?,
        primaryArtist: String?,
    ): List<String> {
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
        val encodedBody = json.encodeToString(JsonObject.serializer(), body)

        suspend fun postSearch(bearer: String) =
            http.post(PATHFINDER_URL) {
                attributes.put(ExpectedHttpFailureStatusCodes, setOf(401, 429))
                header(HttpHeaders.Authorization, "Bearer $bearer")
                header("client-token", clientToken)
                header(HttpHeaders.Accept, "application/json")
                header(HttpHeaders.Origin, "https://open.spotify.com")
                header(HttpHeaders.Referrer, "https://open.spotify.com/")
                header("app-platform", "WebPlayer")
                header("spotify-app-version", APP_VERSION)
                header(HttpHeaders.UserAgent, UA)
                contentType(ContentType.Application.Json)
                setBody(encodedBody)
            }

        var response = postSearch(initialBearer)
        if (response.status == HttpStatusCode.Unauthorized) {
            invalidateAccessToken(initialBearer)
            val refreshed = accessToken(forceRefresh = true) ?: return emptyList()
            response = postSearch(refreshed)
        }
        if (!response.status.isSuccess()) return emptyList()
        val root = runCatching { json.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull() ?: return emptyList()
        val items =
            root
                .obj("data")
                ?.obj("searchV2")
                ?.obj("topResultsV2")
                ?.array("itemsV2")
                ?: return emptyList()
        val matched = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        // Try album-strict matches first, then relax album so single/deluxe releases with Canvas still match.
        for (candidateAlbum in listOf(album, null).distinct()) {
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
                        album = candidateAlbum,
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
                if (seen.add(id)) matched += id
            }
        }
        return matched
    }

    private suspend fun publicCanvas(trackId: String): String? {
        if (!trackId.matches(Regex("[A-Za-z0-9]{22}"))) return null
        val spicyUrl =
            try {
                withTimeoutOrNull(4_500) {
                    val spicy =
                        http
                            .prepareGet("https://regional.canvasstore.slnode.spicylyrics.org/provider/canvaslist/$trackId")
                            .readTextLimited(64 * 1024)
                    if (!spicy.status.isSuccess()) return@withTimeoutOrNull null
                    spicy.body
                        ?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
                        ?.obj("data")
                        ?.obj(trackId)
                        ?.text("url")
                        ?.takeIf(::trustedMedia)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        if (spicyUrl != null) return spicyUrl
        return try {
            withTimeoutOrNull(4_500) {
                val aura =
                    http
                        .prepareGet("https://canvas.auramusic.site/api/canvas") {
                            attributes.put(ExpectedHttpFailureStatusCodes, setOf(HttpStatusCode.NotFound.value))
                            parameter("trackId", trackId)
                        }.readTextLimited(256 * 1024)
                if (!aura.status.isSuccess()) return@withTimeoutOrNull null
                aura.body
                    ?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
                    ?.text("canvasUrl")
                    ?.takeIf(::trustedMedia)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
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

    // Use Char.isLetterOrDigit() instead of ASCII-only regex so CJK, kana, hangul, and accented titles match on iOS too.
    private fun words(value: String?): Set<String> {
        val text = value?.lowercase().orEmpty()
        if (text.isEmpty()) return emptySet()
        val rawTokens = mutableSetOf<String>()
        val filteredTokens = mutableSetOf<String>()
        val current = StringBuilder()

        fun flush() {
            if (current.isEmpty()) return
            val token = current.toString()
            rawTokens += token
            if (token !in titleStopWords) filteredTokens += token
            current.clear()
        }
        for (ch in text) {
            if (ch.isLetterOrDigit()) current.append(ch) else flush()
        }
        flush()
        return filteredTokens.ifEmpty { rawTokens }
    }

    private fun totpCode(nowEpochMillis: Long): String {
        val key =
            TOTP_SECRET
                .mapIndexed { index, ch -> ch.code xor (index % 33 + 9) }
                .joinToString("")
                .encodeToByteArray()
        val counter = nowEpochMillis / 1000L / TOTP_PERIOD_SECONDS
        val data = ByteArray(8)
        for (index in 0 until 8) {
            data[7 - index] = ((counter shr (8 * index)) and 0xFF).toByte()
        }
        val digest = hmacSha1(key, data)
        val offset = digest[digest.size - 1].toInt() and 0x0F
        val binary =
            ((digest[offset].toInt() and 0x7F) shl 24) or
                ((digest[offset + 1].toInt() and 0xFF) shl 16) or
                ((digest[offset + 2].toInt() and 0xFF) shl 8) or
                (digest[offset + 3].toInt() and 0xFF)
        return (binary % 1_000_000).toString().padStart(6, '0')
    }

    private fun hmacSha1(
        key: ByteArray,
        data: ByteArray,
    ): ByteArray {
        val normalizedKey = if (key.size > 64) sha1(key) else key
        val kPad = ByteArray(64)
        normalizedKey.copyInto(kPad)
        val inner = ByteArray(64 + data.size)
        val outer = ByteArray(64 + 20)
        for (i in 0 until 64) {
            val b = kPad[i].toInt()
            inner[i] = (b xor 0x36).toByte()
            outer[i] = (b xor 0x5C).toByte()
        }
        data.copyInto(inner, destinationOffset = 64)
        sha1(inner).copyInto(outer, destinationOffset = 64)
        return sha1(outer)
    }

    private fun sha1(message: ByteArray): ByteArray {
        val bitLen = message.size.toLong() * 8L
        val paddedLen = ((message.size + 9 + 63) / 64) * 64
        val padded = ByteArray(paddedLen)
        message.copyInto(padded)
        padded[message.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[paddedLen - 1 - i] = ((bitLen ushr (8 * i)) and 0xFF).toByte()
        }
        var h0 = 0x67452301
        var h1 = 0xEFCDAB89.toInt()
        var h2 = 0x98BADCFE.toInt()
        var h3 = 0x10325476
        var h4 = 0xC3D2E1F0.toInt()
        val w = IntArray(80)
        var chunk = 0
        while (chunk < paddedLen) {
            for (i in 0 until 16) {
                val base = chunk + i * 4
                w[i] =
                    ((padded[base].toInt() and 0xFF) shl 24) or
                        ((padded[base + 1].toInt() and 0xFF) shl 16) or
                        ((padded[base + 2].toInt() and 0xFF) shl 8) or
                        (padded[base + 3].toInt() and 0xFF)
            }
            for (i in 16 until 80) {
                w[i] = (w[i - 3] xor w[i - 8] xor w[i - 14] xor w[i - 16]).rotateLeft(1)
            }
            var a = h0
            var b = h1
            var c = h2
            var d = h3
            var e = h4
            for (i in 0 until 80) {
                val (f, k) =
                    when (i) {
                        in 0..19 -> ((b and c) or (b.inv() and d)) to 0x5A827999
                        in 20..39 -> (b xor c xor d) to 0x6ED9EBA1
                        in 40..59 -> ((b and c) or (b and d) or (c and d)) to 0x8F1BBCDC.toInt()
                        else -> (b xor c xor d) to 0xCA62C1D6.toInt()
                    }
                val temp = a.rotateLeft(5) + f + e + k + w[i]
                e = d
                d = c
                c = b.rotateLeft(30)
                b = a
                a = temp
            }
            h0 += a
            h1 += b
            h2 += c
            h3 += d
            h4 += e
            chunk += 64
        }
        val out = ByteArray(20)
        val state = intArrayOf(h0, h1, h2, h3, h4)
        for (i in 0 until 5) {
            val v = state[i]
            out[i * 4] = ((v ushr 24) and 0xFF).toByte()
            out[i * 4 + 1] = ((v ushr 16) and 0xFF).toByte()
            out[i * 4 + 2] = ((v ushr 8) and 0xFF).toByte()
            out[i * 4 + 3] = (v and 0xFF).toByte()
        }
        return out
    }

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
