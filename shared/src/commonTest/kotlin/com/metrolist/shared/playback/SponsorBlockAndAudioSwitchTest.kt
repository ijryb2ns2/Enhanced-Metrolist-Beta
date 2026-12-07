package com.metrolist.shared.playback

import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_LIVE
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_OMV
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.sponsorblock.SponsorBlockSegment
import com.metrolist.shared.playback.sponsorblock.activeSponsorBlockCategories
import com.metrolist.shared.playback.sponsorblock.canSkipMusicOfftopicSegments
import com.metrolist.shared.playback.sponsorblock.canSkipPodcastSegments
import com.metrolist.shared.playback.sponsorblock.parseSponsorBlockSegments
import com.metrolist.shared.playback.sponsorblock.skipTarget
import com.metrolist.shared.playback.sponsorblock.sponsorBlockCategories
import com.metrolist.shared.playback.sponsorblock.sponsorBlockMusicCategories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SponsorBlockAndAudioSwitchTest {
    private fun song(
        id: String,
        title: String = "Love Songs",
        duration: Long? = 160L,
        musicVideoType: String? = MUSIC_VIDEO_TYPE_OMV,
        isLocal: Boolean = false,
        isUploaded: Boolean = false,
    ): SongItem =
        SongItem(
            id = id,
            title = title,
            thumbnail = null,
            artists = listOf(ArtistTiny(id = "artist1", name = "Kaash Paige")),
            album = null,
            duration = duration,
            musicVideoType = musicVideoType,
            isLocal = isLocal,
            isUploaded = isUploaded,
        )

    @Test
    fun activeSponsorBlockCategoriesSeparatesPodcastsAndMusicOfftopic() {
        val podcast = song(id = "pod1", musicVideoType = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE")
        val mv = song(id = "mv1", musicVideoType = MUSIC_VIDEO_TYPE_OMV)
        val atv = song(id = "atv1", musicVideoType = "MUSIC_VIDEO_TYPE_ATV")
        val untyped = song(id = "vid1", musicVideoType = null)
        val local = song(id = "local_1", isLocal = true)
        val uploaded = song(id = "up1", isUploaded = true)
        val live = song(id = "live1", duration = null, musicVideoType = MUSIC_VIDEO_TYPE_LIVE)

        assertTrue(canSkipPodcastSegments(podcast, enabled = true))
        assertFalse(canSkipMusicOfftopicSegments(podcast, enabled = true))
        assertEquals(sponsorBlockCategories, activeSponsorBlockCategories(podcast, podcastsEnabled = true, musicOfftopicEnabled = true))
        assertEquals(emptySet(), activeSponsorBlockCategories(podcast, podcastsEnabled = false, musicOfftopicEnabled = true))

        assertFalse(canSkipPodcastSegments(mv, enabled = true))
        assertTrue(canSkipMusicOfftopicSegments(mv, enabled = true))
        assertTrue(canSkipMusicOfftopicSegments(atv, enabled = true))
        assertTrue(canSkipMusicOfftopicSegments(untyped, enabled = true))
        assertEquals(sponsorBlockMusicCategories, activeSponsorBlockCategories(mv, podcastsEnabled = false, musicOfftopicEnabled = true))
        assertEquals(emptySet(), activeSponsorBlockCategories(mv, podcastsEnabled = true, musicOfftopicEnabled = false))

        assertFalse(canSkipMusicOfftopicSegments(local, enabled = true))
        assertFalse(canSkipMusicOfftopicSegments(uploaded, enabled = true))
        assertFalse(canSkipMusicOfftopicSegments(live, enabled = true))
    }

    @Test
    fun parseSponsorBlockSegmentsRespectsAllowedCategoriesAndMergesOverlap() {
        val payload =
            """
            [
              {
                "videoID": "mv1",
                "segments": [
                  {"category": "music_offtopic", "actionType": "skip", "segment": [0.0, 12.0]},
                  {"category": "music_offtopic", "actionType": "skip", "segment": [11.5, 14.0]},
                  {"category": "music_offtopic", "actionType": "mute", "segment": [20.0, 25.0]},
                  {"category": "sponsor", "actionType": "skip", "segment": [30.0, 45.0]},
                  {"category": "music_offtopic", "actionType": "skip", "segment": [150.0, 160.0]}
                ]
              }
            ]
            """.trimIndent()

        val musicOnly = parseSponsorBlockSegments(payload, "mv1", sponsorBlockMusicCategories)
        assertEquals(
            listOf(
                SponsorBlockSegment(0L, 14_000L),
                SponsorBlockSegment(150_000L, 160_000L),
            ),
            musicOnly,
        )
        assertEquals(14_000L, musicOnly.skipTarget(positionMs = 500L, durationMs = 160_000L))
        assertNull(musicOnly.skipTarget(positionMs = 14_000L, durationMs = 160_000L))

        val podcastOnly = parseSponsorBlockSegments(payload, "mv1")
        assertEquals(listOf(SponsorBlockSegment(30_000L, 45_000L)), podcastOnly)
    }

    @Test
    fun shouldAutoSwitchVideoToAudioGuardsNonAudioAndLiveContexts() {
        val mv = song(id = "mv1", musicVideoType = MUSIC_VIDEO_TYPE_OMV)
        val atv = song(id = "atv1", musicVideoType = "MUSIC_VIDEO_TYPE_ATV")
        val live = song(id = "live1", duration = 200L, musicVideoType = MUSIC_VIDEO_TYPE_LIVE)
        val podcast = song(id = "pod1", musicVideoType = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE")

        assertTrue(
            shouldAutoSwitchVideoToAudio(
                song = mv,
                preferAudioOverVideo = true,
                isVideoModeActive = false,
                isVideoModeTarget = false,
                guestLocked = false,
                inListenTogether = false,
                isRemoteFollowing = false,
                startPositionMs = 0L,
            ),
        )
        assertFalse(
            shouldAutoSwitchVideoToAudio(
                song = mv,
                preferAudioOverVideo = false,
                isVideoModeActive = false,
                isVideoModeTarget = false,
                guestLocked = false,
                inListenTogether = false,
                isRemoteFollowing = false,
            ),
        )
        assertFalse(
            shouldAutoSwitchVideoToAudio(
                song = mv,
                preferAudioOverVideo = true,
                isVideoModeActive = true,
                isVideoModeTarget = false,
                guestLocked = false,
                inListenTogether = false,
                isRemoteFollowing = false,
            ),
        )
        assertFalse(
            shouldAutoSwitchVideoToAudio(
                song = mv,
                preferAudioOverVideo = true,
                isVideoModeActive = false,
                isVideoModeTarget = true,
                guestLocked = false,
                inListenTogether = false,
                isRemoteFollowing = false,
            ),
        )
        assertFalse(
            shouldAutoSwitchVideoToAudio(
                song = mv,
                preferAudioOverVideo = true,
                isVideoModeActive = false,
                isVideoModeTarget = false,
                guestLocked = false,
                inListenTogether = true,
                isRemoteFollowing = false,
            ),
        )
        assertFalse(
            shouldAutoSwitchVideoToAudio(
                song = mv,
                preferAudioOverVideo = true,
                isVideoModeActive = false,
                isVideoModeTarget = false,
                guestLocked = false,
                inListenTogether = false,
                isRemoteFollowing = false,
                startPositionMs = 15_000L,
            ),
        )
        assertFalse(
            shouldAutoSwitchVideoToAudio(
                song = atv,
                preferAudioOverVideo = true,
                isVideoModeActive = false,
                isVideoModeTarget = false,
                guestLocked = false,
                inListenTogether = false,
                isRemoteFollowing = false,
            ),
        )
        assertFalse(
            shouldAutoSwitchVideoToAudio(
                song = live,
                preferAudioOverVideo = true,
                isVideoModeActive = false,
                isVideoModeTarget = false,
                guestLocked = false,
                inListenTogether = false,
                isRemoteFollowing = false,
            ),
        )
        assertFalse(
            shouldAutoSwitchVideoToAudio(
                song = podcast,
                preferAudioOverVideo = true,
                isVideoModeActive = false,
                isVideoModeTarget = false,
                guestLocked = false,
                inListenTogether = false,
                isRemoteFollowing = false,
            ),
        )
    }

    @Test
    fun withAudioSwitchContextAndQueueReplaceAtPreserveIdentity() {
        val mv =
            song(id = "mv1", duration = 160L, musicVideoType = MUSIC_VIDEO_TYPE_OMV).copy(
                queueSourceTitle = "My Playlist",
                playlistSetVideoId = "set123",
                playlistAddedOrder = 4,
            )
        val atv = song(id = "atv1", duration = 148L, musicVideoType = "MUSIC_VIDEO_TYPE_ATV")
        val swapped = atv.withAudioSwitchContextFrom(mv)

        assertEquals("atv1", swapped.id)
        assertEquals(148L, swapped.duration)
        assertEquals("mv1", swapped.originalQueueItemId)
        assertEquals("My Playlist", swapped.queueSourceTitle)
        assertEquals("set123", swapped.playlistSetVideoId)
        assertEquals(4, swapped.playlistAddedOrder)

        val queue = MusicQueue()
        queue.setQueue(listOf(song(id = "cur"), mv), startIndex = 0)
        assertNull(queue.replaceAt(1, expectedSongId = "wrong", song = swapped))
        assertEquals(mv, queue.replaceAt(1, expectedSongId = "mv1", song = swapped))
        assertEquals(listOf("cur", "atv1"), queue.songs.value.map { it.id })
        assertEquals(0, queue.currentIndex.value)
    }
}
