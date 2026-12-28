package com.musicglass.personal

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Wi-Fi is kept awake for what is streamed, and for nothing else. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
class StreamAwakeTest {
    private val file = MediaItem.fromUri("file:///song.m4a"); private val web = MediaItem.fromUri("https://a.test/song"); private val sabr = MediaItem.fromUri("sabr://key")
    @Test fun onlyWhatIsStreamedKeepsWifiAwake() {
        for (one in listOf(web, sabr, MediaItem.fromUri("catalog://id"))) assertTrue(streamWanted(true, Player.STATE_BUFFERING, one, null) && streamWanted(true, Player.STATE_READY, one, null))
        assertFalse(streamWanted(true, Player.STATE_READY, file, null)); assertFalse(streamWanted(true, Player.STATE_READY, MediaItem.fromUri("content://media/1"), file)); assertFalse(streamWanted(true, Player.STATE_READY, null, null))
        assertTrue("The next song is loaded meanwhile", streamWanted(true, Player.STATE_READY, file, web)) }
    @Test fun aPauseOrTheEndLetsItSleep() { assertFalse(streamWanted(false, Player.STATE_READY, web, web)); assertFalse(streamWanted(true, Player.STATE_ENDED, web, null)); assertFalse(streamWanted(true, Player.STATE_IDLE, web, null)) }
}
