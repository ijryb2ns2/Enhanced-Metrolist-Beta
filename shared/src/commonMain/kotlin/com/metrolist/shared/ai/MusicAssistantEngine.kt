/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ai

import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.mobileHistoryStatisticsSnapshot
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SongItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.roundToInt
import kotlin.time.Clock

enum class AssistantActionKind {
    CURATE_PLAYLIST,
    TASTE_ANALYSIS,
    SIMILAR_TO_CURRENT,
    FIND_SONG,
    REORDER_QUEUE,
}

enum class AssistantEngineUsed {
    APPLE_INTELLIGENCE,
    BUILTIN_SMART,
}

data class TasteArtistChip(
    val name: String,
    val playCount: Int,
    val thumbnailUrl: String?,
    val artistId: String?,
)

data class TasteSummary(
    val totalPlays: Int,
    val totalMinutes: Int,
    val topArtists: List<TasteArtistChip>,
    val peakListeningPeriod: String,
    val tags: List<String>,
)

data class AssistantCard(
    val id: Long,
    val userPrompt: String,
    val title: String,
    val summary: String,
    val kind: AssistantActionKind,
    val engineUsed: AssistantEngineUsed,
    val songs: List<SongItem>,
    val tasteSummary: TasteSummary? = null,
    val suggestedPlaylistName: String? = null,
    val canApplyQueueReorder: Boolean = false,
)

/**
 * Zero-quota, zero-API-key music curation and taste analysis engine.
 * Combines optional iOS 26 Apple Intelligence (`OnDeviceAiBridge`, guarded by a strict timeout)
 * with YouTube Music's real catalog search/radio and Metrolist's local listening history so every
 * request produces real playable tracks and never breaks on missing or unstable AI connections.
 */
object MusicAssistantEngine {
    private const val MAX_PLAYLIST_TRACKS = 14
    private const val MAX_SEARCH_TRACKS = 10

    private data class MoodProfile(
        val keywords: List<String>,
        val zhTitle: String,
        val enTitle: String,
        val queries: List<String>,
        val zhTag: String,
        val enTag: String,
    )

    private val moodProfiles =
        listOf(
            MoodProfile(
                keywords = listOf("深夜", "半夜", "凌晨", "夜晚", "睡前", "late night", "midnight", "night drive", "after hours"),
                zhTitle = "深夜微醺歌單",
                enTitle = "Late Night Mix",
                queries = listOf("late night r&b chill vibes", "midnight synthwave atmospheric pop", "深夜 放鬆 抒情 r&b"),
                zhTag = "深夜氛圍",
                enTag = "Late Night",
            ),
            MoodProfile(
                keywords = listOf("開車", "兜風", "公路", "駕駛", "通勤", "drive", "driving", "road trip", "commute"),
                zhTitle = "公路兜風精選",
                enTitle = "Night Drive Essentials",
                queries = listOf("night drive synth pop r&b", "cruising road trip hits", "開車 兜風 必聽 歌單"),
                zhTag = "兜風節奏",
                enTag = "Road Trip",
            ),
            MoodProfile(
                keywords = listOf("讀書", "專注", "工作", "念書", "寫作業", "study", "focus", "coding", "work", "lofi", "lo-fi"),
                zhTitle = "專注沉浸歌單",
                enTitle = "Deep Focus Flow",
                queries = listOf("lofi hip hop study beats", "ambient instrumental focus piano", "chillhop focus work"),
                zhTag = "專注沉浸",
                enTag = "Deep Focus",
            ),
            MoodProfile(
                keywords = listOf("健身", "運動", "重訓", "跑步", "有氧", "嗨", "workout", "gym", "running", "hype", "cardio"),
                zhTitle = "高能量運動節拍",
                enTitle = "High-Energy Workout",
                queries = listOf("workout hype hip hop pop hits", "gym motivation electronic bass", "running upbeat cardio mix"),
                zhTag = "高能節拍",
                enTag = "High Energy",
            ),
            MoodProfile(
                keywords = listOf("失戀", "難過", "傷心", "下雨", "雨天", "emo", "sad", "rainy", "heartbreak", "melancholy"),
                zhTitle = "雨天微痛抒情",
                enTitle = "Rainy Day Melancholy",
                queries = listOf("sad indie ballad emotional songs", "rainy day melancholic r&b", "雨天 失戀 抒情 歌"),
                zhTag = "情緒抒情",
                enTag = "Melancholic",
            ),
            MoodProfile(
                keywords = listOf("放鬆", "咖啡", "爵士", "慵懶", "放空", "chill", "relax", "cafe", "coffee", "jazz", "acoustic"),
                zhTitle = "咖啡廳慵懶選曲",
                enTitle = "Cafe & Chill Acoustic",
                queries = listOf("chill indie acoustic cafe", "smooth jazz bossa nova relax", "慵懶 放鬆 輕音樂"),
                zhTag = "慵懶放鬆",
                enTag = "Chill Vibes",
            ),
            MoodProfile(
                keywords = listOf("派對", "開心", "跳舞", "舞曲", "快樂", "party", "happy", "dance", "upbeat", "summer"),
                zhTitle = "活力派對節奏",
                enTitle = "Upbeat Party Mix",
                queries = listOf("upbeat dance pop party hits", "feel good funk disco pop", "夏日 派對 節奏 流行"),
                zhTag = "輕快派對",
                enTag = "Upbeat",
            ),
            MoodProfile(
                keywords = listOf("迷幻", "復古", "city pop", "synth", "r&b", "rnb", "soul", "vaporwave", "80s", "retro"),
                zhTitle = "迷幻復古 R&B / Synth",
                enTitle = "Dreamy Retro & R&B",
                queries = listOf("dark r&b synthwave weeknd vibes", "japanese city pop retro groove", "dreamy alt r&b soul"),
                zhTag = "迷幻復古",
                enTag = "Retro Synth",
            ),
            MoodProfile(
                keywords = listOf("華語", "中文", "國語", "台語", "粵語", "mandopop", "cantopop", "chinese"),
                zhTitle = "華語精選選曲",
                enTitle = "Mandopop Selection",
                queries = listOf("華語 經典 流行 r&b", "台灣 獨立音樂 熱門", "華語 抒情 必聽"),
                zhTag = "華語精選",
                enTag = "Mandopop",
            ),
            MoodProfile(
                keywords = listOf("日文", "日語", "動漫", "jpop", "j-pop", "anime", "japanese"),
                zhTitle = "日系精選歌單",
                enTitle = "J-Pop & Anime Selection",
                queries = listOf("j-pop trending hits yoasobi kenshi yonezu", "japanese city pop chill", "anime opening hits"),
                zhTag = "日系選曲",
                enTag = "J-Pop",
            ),
            MoodProfile(
                keywords = listOf("韓文", "韓語", "kpop", "k-pop", "korean", "krnb", "k-r&b"),
                zhTitle = "韓系潮流選曲",
                enTitle = "K-Pop & K-R&B Mix",
                queries = listOf("k-pop trending hits", "korean r&b chill vibes", "k-indie aesthetic playlist"),
                zhTag = "韓系潮流",
                enTag = "K-Pop",
            ),
        )

    private val tasteKeywords =
        listOf(
            "品味",
            "分析",
            "常聽",
            "統計",
            "偏好",
            "習慣",
            "風格",
            "taste",
            "analyze",
            "analysis",
            "my style",
            "profile",
            "dna",
            "stats",
        )

    private val reorderKeywords =
        listOf(
            "重排",
            "排序",
            "整理佇列",
            "整理待播",
            "排順序",
            "dj 排序",
            "reorder",
            "sequence",
            "dj flow",
            "sort queue",
            "arrange queue",
        )

    private val similarKeywords =
        listOf(
            "現在這首",
            "這首歌",
            "正在播",
            "類似",
            "相似",
            "接歌",
            "續播",
            "延伸",
            "similar",
            "like this",
            "current song",
            "more like",
            "radio",
        )

    private val findSongKeywords =
        listOf(
            "找歌",
            "哪一首",
            "哪首",
            "歌詞",
            "叫什麼",
            "忘記歌名",
            "find song",
            "what song",
            "lyrics",
            "identify",
            "looking for a song",
        )

    private data class AiQueryPlan(
        val title: String?,
        val note: String?,
        val queries: List<String>,
    )

    suspend fun handlePrompt(
        prompt: String,
        database: MusicDatabase,
        repository: YouTubeRepository,
        currentSong: SongItem?,
        queue: List<SongItem>,
        useAppleModel: Boolean,
        isChinese: Boolean,
    ): AssistantCard {
        val trimmed = prompt.trim()
        val lower = trimmed.lowercase()
        val intent = classifyIntent(lower, currentSong != null)
        return when (intent) {
            AssistantActionKind.TASTE_ANALYSIS -> {
                analyzeTaste(
                    userPrompt = trimmed,
                    database = database,
                    repository = repository,
                    useAppleModel = useAppleModel,
                    isChinese = isChinese,
                )
            }

            AssistantActionKind.REORDER_QUEUE -> {
                reorderCurrentQueue(
                    userPrompt = trimmed,
                    currentSong = currentSong,
                    queue = queue,
                    useAppleModel = useAppleModel,
                    isChinese = isChinese,
                )
            }

            AssistantActionKind.SIMILAR_TO_CURRENT -> {
                if (currentSong != null) {
                    curateSimilarToCurrent(
                        userPrompt = trimmed,
                        currentSong = currentSong,
                        repository = repository,
                        useAppleModel = useAppleModel,
                        isChinese = isChinese,
                    )
                } else {
                    curateFromPrompt(
                        userPrompt = trimmed,
                        database = database,
                        repository = repository,
                        useAppleModel = useAppleModel,
                        isChinese = isChinese,
                    )
                }
            }

            AssistantActionKind.FIND_SONG -> {
                findSongsByClue(
                    userPrompt = trimmed,
                    repository = repository,
                    useAppleModel = useAppleModel,
                    isChinese = isChinese,
                )
            }

            AssistantActionKind.CURATE_PLAYLIST -> {
                curateFromPrompt(
                    userPrompt = trimmed,
                    database = database,
                    repository = repository,
                    useAppleModel = useAppleModel,
                    isChinese = isChinese,
                )
            }
        }
    }

    suspend fun analyzeTaste(
        userPrompt: String,
        database: MusicDatabase,
        repository: YouTubeRepository,
        useAppleModel: Boolean,
        isChinese: Boolean,
    ): AssistantCard {
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val snapshot = runCatching { database.mobileHistoryStatisticsSnapshot(0L, nowMs) }.getOrNull()
        val topArtists =
            snapshot
                ?.artists
                .orEmpty()
                .take(6)
                .map {
                    TasteArtistChip(
                        name = it.name,
                        playCount = it.playCount,
                        thumbnailUrl = it.thumbnailUrl,
                        artistId = it.id,
                    )
                }
        val topSongs = snapshot?.songs.orEmpty().take(12)
        val totalPlays = snapshot?.totals?.playCount ?: 0
        val totalMinutes = ((snapshot?.totals?.playTimeMs ?: 0L) / 60_000L).toInt()
        val peakHour =
            snapshot
                ?.hourly
                .orEmpty()
                .maxByOrNull { it.playCount }
                ?.bucket
                ?.toIntOrNull()
        val peakPeriod = formatPeakPeriod(peakHour, isChinese)

        val tags =
            buildList {
                if (peakPeriod.isNotBlank()) add(peakPeriod)
                val replayRatio =
                    if (totalPlays > 0 && topSongs.isNotEmpty()) {
                        topSongs.take(3).sumOf { it.playCount }.toFloat() / totalPlays.toFloat()
                    } else {
                        0f
                    }
                if (replayRatio >= 0.25f) {
                    add(if (isChinese) "單曲循環派" else "Heavy Repeater")
                } else if (topArtists.size >= 4) {
                    add(if (isChinese) "多元探索派" else "Genre Explorer")
                }
                topArtists.take(2).forEach { add(it.name) }
            }.distinct().take(4)

        val tasteSummary =
            TasteSummary(
                totalPlays = totalPlays,
                totalMinutes = totalMinutes,
                topArtists = topArtists,
                peakListeningPeriod = peakPeriod,
                tags = tags,
            )

        // Discover fresh tracks inspired by top artists & songs, excluding overplayed top tracks.
        val playedIds = topSongs.map { it.songId }.toSet()
        val candidatePool =
            coroutineScope {
                val jobs =
                    buildList {
                        topArtists.take(2).forEach { artist ->
                            val channelId = artist.artistId
                            if (!channelId.isNullOrBlank()) {
                                add(async { runCatching { repository.startArtistRadio(channelId) }.getOrDefault(emptyList()) })
                            }
                            add(async { searchSongs(repository, "${artist.name} similar songs") })
                        }
                        topSongs.firstOrNull()?.let { seed ->
                            add(async { runCatching { repository.startRadio(seed.songId) }.getOrDefault(emptyList()) })
                        }
                    }
                if (jobs.isEmpty()) {
                    searchSongs(repository, if (isChinese) "熱門 精選 推薦 歌曲" else "trending indie pop r&b hits")
                } else {
                    jobs.awaitAll().flatten()
                }
            }

        val freshPicks =
            spaceArtists(
                deduplicateSongs(candidatePool.filterNot { it.id in playedIds }),
                limit = MAX_PLAYLIST_TRACKS,
            ).ifEmpty {
                spaceArtists(deduplicateSongs(candidatePool), limit = MAX_PLAYLIST_TRACKS)
            }

        val artistNames = topArtists.take(4).joinToString(", ") { it.name }
        val songNames = topSongs.take(3).joinToString(", ") { it.title }
        var usedApple = false
        val appleNote =
            if (useAppleModel && OnDeviceAiBridge.isAvailable && totalPlays > 0) {
                val instructions =
                    if (isChinese) {
                        "你是專業且親切的音樂品味顧問。請用繁體中文寫 2 句簡潔有溫度的聽歌品味分析，不要使用項目符號或 Markdown。"
                    } else {
                        "You are a warm, concise music taste curator. Write 2 short sentences " +
                            "summarizing the listener's taste without bullet points or Markdown."
                    }
                val modelPrompt =
                    "Plays: $totalPlays, Minutes: $totalMinutes, Peak time: $peakPeriod, Top artists: $artistNames, Top tracks: $songNames"
                OnDeviceAiBridge.generateOrNull(instructions, modelPrompt)?.also { usedApple = true }
            } else {
                null
            }

        val fallbackNote =
            when {
                totalPlays == 0 -> {
                    if (isChinese) {
                        "目前本機還沒有足夠的收聽紀錄，先為你精選一組高人氣探索歌單，多聽幾首後再來解鎖專屬品味 DNA！"
                    } else {
                        "Not enough local listening history yet—here's a starter discovery mix. " +
                            "Play a few songs to unlock your personal Taste DNA!"
                    }
                }

                isChinese -> {
                    val favText = topArtists.take(3).joinToString("、") { it.name }.ifBlank { "多元曲風" }
                    "你最常在「$peakPeriod」聽歌，近期最偏愛 $favText 等聲音氣質；以下從你的常聽軌跡延伸挑選了 ${freshPicks.size} 首適合探索的新歌。"
                }

                else -> {
                    val favText = topArtists.take(3).joinToString(", ") { it.name }.ifBlank { "eclectic artists" }
                    "Your peak listening window is $peakPeriod, anchored around $favText. " +
                        "Here are ${freshPicks.size} fresh picks tuned to your Taste DNA."
                }
            }

        return AssistantCard(
            id = nowMs,
            userPrompt = userPrompt,
            title = if (isChinese) "你的音樂品味 DNA" else "Your Music Taste DNA",
            summary = appleNote ?: fallbackNote,
            kind = AssistantActionKind.TASTE_ANALYSIS,
            engineUsed = if (usedApple) AssistantEngineUsed.APPLE_INTELLIGENCE else AssistantEngineUsed.BUILTIN_SMART,
            songs = freshPicks,
            tasteSummary = tasteSummary,
            suggestedPlaylistName = if (isChinese) "AI 品味探索精選" else "AI Taste Discovery",
        )
    }

    suspend fun curateSimilarToCurrent(
        userPrompt: String,
        currentSong: SongItem,
        repository: YouTubeRepository,
        useAppleModel: Boolean,
        isChinese: Boolean,
    ): AssistantCard {
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val artistName = currentSong.artists.firstOrNull()?.name.orEmpty()
        val (radioSongs, searchExtras) =
            coroutineScope {
                val radioJob = async { runCatching { repository.startRadio(currentSong.id) }.getOrDefault(emptyList()) }
                val extraJob =
                    async {
                        val query = listOf(currentSong.title, artistName, "similar vibe").filter { it.isNotBlank() }.joinToString(" ")
                        searchSongs(repository, query)
                    }
                radioJob.await() to extraJob.await()
            }

        val combined =
            spaceArtists(
                deduplicateSongs((radioSongs + searchExtras).filterNot { it.id == currentSong.id }),
                limit = MAX_PLAYLIST_TRACKS,
            )

        var usedApple = false
        val appleNote =
            if (useAppleModel && OnDeviceAiBridge.isAvailable) {
                val instructions =
                    if (isChinese) {
                        "你是音樂 DJ，請用繁體中文寫 1 句簡短自然的串場說明，介紹這份延續目前歌曲氛圍的歌單，不要用 Markdown。"
                    } else {
                        "You are a concise music DJ. Write 1 natural sentence introducing " +
                            "a mix matching the current track's vibe, without Markdown."
                    }
                val modelPrompt = "Current song: ${currentSong.title} by $artistName. Curated ${combined.size} follow-up tracks."
                OnDeviceAiBridge.generateOrNull(instructions, modelPrompt)?.also { usedApple = true }
            } else {
                null
            }

        val fallbackNote =
            if (isChinese) {
                "以《${currentSong.title}》的氛圍與節奏為起點，延伸挑出 ${combined.size} 首風格契合的續播曲目。"
            } else {
                "Built from the mood and texture of \"${currentSong.title}\"—here are ${combined.size} seamless follow-up tracks."
            }

        return AssistantCard(
            id = nowMs,
            userPrompt = userPrompt,
            title = if (isChinese) "延伸《${currentSong.title}》的氛圍" else "More Like \"${currentSong.title}\"",
            summary = appleNote ?: fallbackNote,
            kind = AssistantActionKind.SIMILAR_TO_CURRENT,
            engineUsed = if (usedApple) AssistantEngineUsed.APPLE_INTELLIGENCE else AssistantEngineUsed.BUILTIN_SMART,
            songs = combined,
            suggestedPlaylistName =
                if (isChinese) {
                    "像 ${currentSong.title} 一樣的歌"
                } else {
                    "${currentSong.title} Radio Mix"
                },
        )
    }

    suspend fun reorderCurrentQueue(
        userPrompt: String,
        currentSong: SongItem?,
        queue: List<SongItem>,
        useAppleModel: Boolean,
        isChinese: Boolean,
    ): AssistantCard {
        val nowMs = Clock.System.now().toEpochMilliseconds()
        if (queue.size < 2) {
            return AssistantCard(
                id = nowMs,
                userPrompt = userPrompt,
                title = if (isChinese) "DJ 智慧重排佇列" else "DJ Flow Queue Reorder",
                summary =
                    if (isChinese) {
                        "目前待播清單少於 2 首歌，先播放一份歌單或讓我幫你排幾首歌，再來使用 DJ 智慧排序！"
                    } else {
                        "Add at least 2 tracks to your queue first, then tap DJ Flow to smooth out artist spacing and pacing."
                    },
                kind = AssistantActionKind.REORDER_QUEUE,
                engineUsed = AssistantEngineUsed.BUILTIN_SMART,
                songs = queue,
                canApplyQueueReorder = false,
            )
        }

        val anchor = currentSong ?: queue.first()
        val upcoming = deduplicateSongs(queue.filterNot { it.id == anchor.id })
        val flowSorted = buildDjFlowOrder(upcoming)
        val reordered = listOf(anchor) + flowSorted

        var usedApple = false
        val appleNote =
            if (useAppleModel && OnDeviceAiBridge.isAvailable) {
                val instructions =
                    if (isChinese) {
                        "你是音樂 DJ，請用繁體中文寫 1 句簡短說明，告訴聽眾這份佇列已依同歌手錯開與節奏弧線重新編排，不要用 Markdown。"
                    } else {
                        "You are a concise music DJ. Write 1 short sentence explaining that the queue " +
                            "was arranged for smooth pacing and artist spacing, without Markdown."
                    }
                val modelPrompt = "Anchor song: ${anchor.title}. Total tracks: ${reordered.size}."
                OnDeviceAiBridge.generateOrNull(instructions, modelPrompt)?.also { usedApple = true }
            } else {
                null
            }

        val fallbackNote =
            if (isChinese) {
                "已保留正在播放的《${anchor.title}》，並把後續 ${flowSorted.size} 首待播曲目依「同歌手錯開＋暖場到高潮再舒緩」的 DJ 弧線重排，點下方即可套用。"
            } else {
                "Kept \"${anchor.title}\" playing now and arranged ${flowSorted.size} upcoming tracks " +
                    "with artist-spaced DJ pacing. Tap below to apply."
            }

        return AssistantCard(
            id = nowMs,
            userPrompt = userPrompt,
            title = if (isChinese) "DJ 流派重排完成" else "DJ Flow Queue Ready",
            summary = appleNote ?: fallbackNote,
            kind = AssistantActionKind.REORDER_QUEUE,
            engineUsed = if (usedApple) AssistantEngineUsed.APPLE_INTELLIGENCE else AssistantEngineUsed.BUILTIN_SMART,
            songs = reordered,
            canApplyQueueReorder = true,
        )
    }

    suspend fun findSongsByClue(
        userPrompt: String,
        repository: YouTubeRepository,
        useAppleModel: Boolean,
        isChinese: Boolean,
    ): AssistantCard {
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val cleanedClue = stripFinderPrefix(userPrompt)
        var usedApple = false
        val aiPlan =
            if (useAppleModel && OnDeviceAiBridge.isAvailable) {
                requestApplePlan(
                    userPrompt = userPrompt,
                    isFinderMode = true,
                    tasteHint = "",
                    isChinese = isChinese,
                )?.also { usedApple = true }
            } else {
                null
            }

        val queries =
            buildList {
                aiPlan?.queries?.forEach { if (it.isNotBlank()) add(it) }
                if (cleanedClue.isNotBlank()) add(cleanedClue)
            }.distinct().take(3)

        val results =
            coroutineScope {
                queries.map { q -> async { searchSongs(repository, q) } }.awaitAll().flatten()
            }
        val tracks = deduplicateSongs(results).take(MAX_SEARCH_TRACKS)

        val fallbackNote =
            if (tracks.isNotEmpty()) {
                if (isChinese) {
                    "根據線索「$cleanedClue」在曲庫中找到 ${tracks.size} 首最接近的可播歌曲，點擊即可立即試聽。"
                } else {
                    "Found ${tracks.size} closest playable matches for \"$cleanedClue\". Tap any track to preview."
                }
            } else {
                if (isChinese) {
                    "這段線索比較模糊，試著多給我一句歌詞、歌手特徵或曲風關鍵字，我再幫你精準縮小範圍！"
                } else {
                    "Couldn't lock onto a close match—try adding a lyric line, artist hint, or genre keyword."
                }
            }

        return AssistantCard(
            id = nowMs,
            userPrompt = userPrompt,
            title = aiPlan?.title ?: if (isChinese) "線索找歌結果" else "Song Finder Results",
            summary = aiPlan?.note ?: fallbackNote,
            kind = AssistantActionKind.FIND_SONG,
            engineUsed = if (usedApple) AssistantEngineUsed.APPLE_INTELLIGENCE else AssistantEngineUsed.BUILTIN_SMART,
            songs = tracks,
            suggestedPlaylistName = if (isChinese) "線索找歌精選" else "Found Songs",
        )
    }

    suspend fun curateFromPrompt(
        userPrompt: String,
        database: MusicDatabase,
        repository: YouTubeRepository,
        useAppleModel: Boolean,
        isChinese: Boolean,
    ): AssistantCard {
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val lower = userPrompt.lowercase()
        val matchedMoods = moodProfiles.filter { profile -> profile.keywords.any { lower.contains(it) } }
        val referenceSeed = extractReferenceHint(userPrompt)

        val recentTopArtist =
            runCatching {
                database.mobileHistoryStatisticsSnapshot(0L, nowMs).artists.firstOrNull()?.name.orEmpty()
            }.getOrDefault("")

        var usedApple = false
        val aiPlan =
            if (useAppleModel && OnDeviceAiBridge.isAvailable) {
                requestApplePlan(
                    userPrompt = userPrompt,
                    isFinderMode = false,
                    tasteHint = recentTopArtist,
                    isChinese = isChinese,
                )?.also { usedApple = true }
            } else {
                null
            }

        val queries =
            buildList {
                aiPlan?.queries?.forEach { if (it.isNotBlank()) add(it) }
                if (!referenceSeed.isNullOrBlank()) add(referenceSeed)
                matchedMoods.take(2).forEach { profile ->
                    profile.queries.take(2).forEach { add(it) }
                }
                val cleanedPrompt = stripCurationFiller(userPrompt)
                if (cleanedPrompt.isNotBlank() && size < 3) add(cleanedPrompt)
            }.distinct().take(3)

        val fetchedSongs =
            coroutineScope {
                val searchJobs = queries.map { q -> async { searchSongs(repository, q) } }
                val searchPool = searchJobs.awaitAll().flatten()
                // Expand from the top matched seed track via YouTube Music's real Radio engine for rich cohesion.
                val seedTrack = searchPool.firstOrNull()
                val radioPool =
                    if (seedTrack != null) {
                        runCatching { repository.startRadio(seedTrack.id) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                searchPool + radioPool
            }

        val curated =
            spaceArtists(
                deduplicateSongs(fetchedSongs),
                limit = MAX_PLAYLIST_TRACKS,
            )

        val defaultTitle =
            aiPlan?.title
                ?: matchedMoods.firstOrNull()?.let { if (isChinese) it.zhTitle else it.enTitle }
                ?: if (isChinese) "專屬精選歌單" else "Curated Mix"

        val fallbackNote =
            if (curated.isNotEmpty()) {
                if (isChinese) {
                    "已依「$userPrompt」從真實曲庫挑出 ${curated.size} 首契合曲目，並自動將同歌手錯開保持順暢聽感。"
                } else {
                    "Curated ${curated.size} real playable tracks for \"$userPrompt\" with balanced artist spacing."
                }
            } else {
                if (isChinese) {
                    "目前網路或曲庫暫時回傳空白，換個情境關鍵字或稍後再試一次即可。"
                } else {
                    "No playable matches came back right now—try a different mood, artist, or genre keyword."
                }
            }

        return AssistantCard(
            id = nowMs,
            userPrompt = userPrompt,
            title = defaultTitle,
            summary = aiPlan?.note ?: fallbackNote,
            kind = AssistantActionKind.CURATE_PLAYLIST,
            engineUsed = if (usedApple) AssistantEngineUsed.APPLE_INTELLIGENCE else AssistantEngineUsed.BUILTIN_SMART,
            songs = curated,
            suggestedPlaylistName = defaultTitle,
        )
    }

    private suspend fun requestApplePlan(
        userPrompt: String,
        isFinderMode: Boolean,
        tasteHint: String,
        isChinese: Boolean,
    ): AiQueryPlan? {
        val lang = if (isChinese) "Traditional Chinese" else "English"
        val instructions =
            if (isFinderMode) {
                "You help identify real songs from clues. Reply strictly in 3 lines without Markdown:\n" +
                    "TITLE: short title in $lang\n" +
                    "NOTE: 1 concise sentence in $lang\n" +
                    "QUERIES: up to 3 likely Song Title Artist search queries separated by |"
            } else {
                "You are a concise music DJ planner. Reply strictly in 3 lines without Markdown:\n" +
                    "TITLE: catchy short playlist name in $lang\n" +
                    "NOTE: 1 concise warm sentence in $lang\n" +
                    "QUERIES: 3 crisp YouTube Music search queries (artists, songs, or genre vibes) separated by |"
            }
        val prompt =
            buildString {
                append("User request: ")
                append(userPrompt)
                if (tasteHint.isNotBlank()) {
                    append("\nListener also likes: ")
                    append(tasteHint)
                }
            }
        val raw = OnDeviceAiBridge.generateOrNull(instructions, prompt) ?: return null
        return parseAiPlan(raw)
    }

    private fun parseAiPlan(raw: String): AiQueryPlan? {
        var title: String? = null
        var note: String? = null
        var queries: List<String> = emptyList()
        raw.lines().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("TITLE:", ignoreCase = true) -> {
                    title = trimmed.substringAfter(":").trim().take(48).ifBlank { null }
                }

                trimmed.startsWith("NOTE:", ignoreCase = true) -> {
                    note = trimmed.substringAfter(":").trim().take(180).ifBlank { null }
                }

                trimmed.startsWith("QUERIES:", ignoreCase = true) -> {
                    queries =
                        trimmed
                            .substringAfter(":")
                            .split("|", ",", "、")
                            .map { it.trim().trim('"', '\'') }
                            .filter { it.length >= 2 }
                            .take(3)
                }
            }
        }
        if (title == null && note == null && queries.isEmpty()) return null
        return AiQueryPlan(title = title, note = note, queries = queries)
    }

    private suspend fun searchSongs(
        repository: YouTubeRepository,
        query: String,
    ): List<SongItem> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return emptyList()
        val filtered =
            runCatching {
                repository.searchFiltered(cleaned, SearchFilter.SONG).items.filterIsInstance<SongItem>()
            }.getOrDefault(emptyList())
        if (filtered.isNotEmpty()) return filtered
        return runCatching {
            repository.search(cleaned, recordSearchHistory = false).filterIsInstance<SongItem>()
        }.getOrDefault(emptyList())
    }

    private fun classifyIntent(
        lowerPrompt: String,
        hasCurrentSong: Boolean,
    ): AssistantActionKind =
        when {
            reorderKeywords.any { lowerPrompt.contains(it) } -> AssistantActionKind.REORDER_QUEUE
            tasteKeywords.any { lowerPrompt.contains(it) } -> AssistantActionKind.TASTE_ANALYSIS
            findSongKeywords.any { lowerPrompt.contains(it) } -> AssistantActionKind.FIND_SONG
            hasCurrentSong && similarKeywords.any { lowerPrompt.contains(it) } -> AssistantActionKind.SIMILAR_TO_CURRENT
            else -> AssistantActionKind.CURATE_PLAYLIST
        }

    private fun formatPeakPeriod(
        hour: Int?,
        isChinese: Boolean,
    ): String =
        when (hour) {
            null -> if (isChinese) "隨時開聽" else "Anytime Listener"
            in 0..4 -> if (isChinese) "深夜夜貓" else "Late Night Owl"
            in 5..11 -> if (isChinese) "清晨活力" else "Morning Ritual"
            in 12..17 -> if (isChinese) "午後沉浸" else "Afternoon Flow"
            else -> if (isChinese) "夜晚放鬆" else "Evening Wind-Down"
        }

    private fun extractReferenceHint(prompt: String): String? {
        val markers = listOf("像 ", "像", "類似 ", "類似", "like ", "similar to ", "vibe of ")
        val lower = prompt.lowercase()
        for (marker in markers) {
            val idx = lower.indexOf(marker)
            if (idx >= 0) {
                val tail =
                    prompt
                        .substring(idx + marker.length)
                        .trim()
                        .split("，", ",", "。", "的歌", "那種", "風格")
                        .firstOrNull()
                        ?.trim()
                if (!tail.isNullOrBlank() && tail.length in 2..40) return tail
            }
        }
        return null
    }

    private fun stripFinderPrefix(prompt: String): String =
        prompt
            .replace(Regex("""^(幫我|請幫我|請問|我想)?(找歌|找一首歌|找這首歌|哪一首歌|哪首歌|find a? song|what song is)\s*[:：]?\s*""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { prompt.trim() }

    private fun stripCurationFiller(prompt: String): String =
        prompt
            .replace(Regex("""(幫我排|幫我找|幫我組|推薦我|來點|給我|歌單|歌曲|\d+\s*首)"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun deduplicateSongs(songs: List<SongItem>): List<SongItem> {
        val seenIds = HashSet<String>()
        val seenKeys = HashSet<String>()
        val result = mutableListOf<SongItem>()
        for (song in songs) {
            val key = "${song.title.lowercase().trim()}|${song.artists.firstOrNull()?.name?.lowercase()?.trim().orEmpty()}"
            if (seenIds.add(song.id) && seenKeys.add(key)) {
                result += song
            }
        }
        return result
    }

    /**
     * Spaces tracks from the same primary artist apart so no artist dominates consecutive slots.
     */
    private fun spaceArtists(
        songs: List<SongItem>,
        limit: Int,
    ): List<SongItem> {
        if (songs.size <= 2) return songs.take(limit)
        val remaining = songs.toMutableList()
        val ordered = mutableListOf<SongItem>()
        val artistCounts = HashMap<String, Int>()
        while (remaining.isNotEmpty() && ordered.size < limit) {
            val lastArtist = ordered.lastOrNull()?.artists?.firstOrNull()?.name?.lowercase().orEmpty()
            val pickIndex =
                remaining.indexOfFirst { song ->
                    val artist = song.artists.firstOrNull()?.name?.lowercase().orEmpty()
                    (artist.isBlank() || artist != lastArtist) && (artistCounts[artist] ?: 0) < 2
                }.takeIf { it >= 0 }
                    ?: remaining.indexOfFirst { song ->
                        val artist = song.artists.firstOrNull()?.name?.lowercase().orEmpty()
                        artist.isBlank() || artist != lastArtist
                    }.takeIf { it >= 0 }
                    ?: 0
            val chosen = remaining.removeAt(pickIndex)
            val key = chosen.artists.firstOrNull()?.name?.lowercase().orEmpty()
            if (key.isNotBlank()) artistCounts[key] = (artistCounts[key] ?: 0) + 1
            ordered += chosen
        }
        return ordered
    }

    /**
     * Builds a smooth DJ pacing arc (Warm-Up -> Peak -> Cooldown) while keeping consecutive artists spaced apart.
     */
    private fun buildDjFlowOrder(songs: List<SongItem>): List<SongItem> {
        if (songs.size <= 2) return songs
        // Approximate energy/pacing curve using track length variance + artist spacing.
        val sortedByDuration = songs.sortedBy { it.duration ?: 210L }
        val peakBand = sortedByDuration.take((sortedByDuration.size / 2).coerceAtLeast(1))
        val warmAndCool = sortedByDuration.drop(peakBand.size)
        val warmUp = warmAndCool.filterIndexed { index, _ -> index % 2 == 0 }
        val coolDown = warmAndCool.filterIndexed { index, _ -> index % 2 == 1 }.reversed()
        return spaceArtists(warmUp + peakBand + coolDown, limit = songs.size)
    }

    fun formatMinutesReadable(
        minutes: Int,
        isChinese: Boolean,
    ): String {
        if (minutes < 60) {
            return if (isChinese) "$minutes 分鐘" else "$minutes min"
        }
        val hours = (minutes / 60.0 * 10.0).roundToInt() / 10.0
        return if (isChinese) "$hours 小時" else "$hours hr"
    }
}
