package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Roadmap 5.6.1: the mini player says why it is silent, in the full player's words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MiniStatusTest {
    private fun state(status: PlaybackStatus, wants: Boolean = true, failure: PlaybackFailure? = null, notice: String? = null) =
        PlaybackUiState(wantsPlayback = wants, error = failure?.message(), notice = notice,
            playback = PlaybackState(status = status, failure = failure))

    @Test fun playingAndPausedShowTheArtist() {
        assertNull(miniPlayerStatus(state(PlaybackStatus.Playing)))
        assertNull(miniPlayerStatus(state(PlaybackStatus.Paused, wants = false)))
        // Buffering while paused (a seek) is not worth a word.
        assertNull(miniPlayerStatus(state(PlaybackStatus.Buffering, wants = false)))
    }

    @Test fun lookingUpOrBufferingToPlaySaysLoading() {
        assertEquals(string(R.string.loading_2), miniPlayerStatus(state(PlaybackStatus.Resolving))?.text)
        assertEquals(string(R.string.loading_2), miniPlayerStatus(state(PlaybackStatus.Buffering))?.text)
    }

    @Test fun aNoticeAndAFailureUseTheFullPlayersWords() {
        val notice = miniPlayerStatus(state(PlaybackStatus.Recovering, notice = "Reconnecting…"))!!
        assertEquals("Reconnecting…", notice.text); assertTrue(!notice.failed)
        val failure = PlaybackFailure(PlaybackFailureKind.CouldNotPlay)
        val failed = miniPlayerStatus(state(PlaybackStatus.Failed, failure = failure))!!
        assertEquals(failure.message(), failed.text); assertTrue(failed.failed); assertTrue("Could not play offers Retry", failed.retry)
        val missing = miniPlayerStatus(state(PlaybackStatus.Failed, failure = PlaybackFailure(PlaybackFailureKind.LocalFileMissing)))!!
        assertTrue("a missing file has no Retry", !missing.retry)
    }
}
