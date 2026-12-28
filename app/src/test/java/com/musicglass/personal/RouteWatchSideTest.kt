package com.musicglass.personal

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What volume 0 does is Listen's to say for its music and Watch's for its videos (owner, 26 December 2026). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RouteWatchSideTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val audio = context.getSystemService(AudioManager::class.java)
    private var item = song(); private var playing = true; private val asked = mutableListOf<String>()
    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, _ -> when (method.name) {
        "getCurrentMediaItem" -> item
        "isPlaying", "getPlayWhenReady" -> playing
        "getPlaybackState" -> Player.STATE_READY
        "getMediaItemCount" -> 1
        "play" -> { asked += "play"; playing = true; null }
        "pause" -> { asked += "pause"; playing = false; null }
        else -> error(method.name) } } as Player
    private val watch by lazy { volume(5); RouteWatch(context, player, PlaybackEventLog(context)) { true } }
    @After fun release() = watch.release()

    private fun song() = MediaItem.Builder().setMediaId("yt:aaaaaaaaaaa").build()
    private fun video() = MediaItem.Builder().setMediaId("yt:bbbbbbbbbbb").setMediaMetadata(MediaMetadata.Builder().setExtras(Bundle().apply { putBoolean(WATCH_ITEM, true) }).build()).build()
    private fun volume(level: Int) { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0); context.contentResolver.notifyChange(Settings.System.CONTENT_URI, null); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun answers(mute: Boolean) = context.getSharedPreferences(WATCH_PREFS, Context.MODE_PRIVATE).edit().putBoolean(WATCH_MUTE_KEY, mute).commit()

    @Test fun aVideoPlaysOnAtNothingWhateverListenSays() {
        watch; item = video(); volume(0); assertTrue(playing); volume(4); assertEquals(emptyList<String>(), asked)
    }

    @Test fun askedForAVideoPausesAndPlaysAgain() {
        answers(mute = true); watch; item = video(); volume(0); assertFalse(playing); volume(3); assertEquals(listOf("pause", "play"), asked)
    }

    @Test fun musicStillPausesAsItsOwnSettingSays() {
        answers(mute = false); watch; volume(0); volume(3); assertEquals(listOf("pause", "play"), asked)
        AudioBoostSettings(context).updatePauseOnMute(false); volume(0); assertEquals(2, asked.size); assertTrue(playing)
    }

    @Test fun turningItUpOnTheOtherSideStartsNothing() {
        answers(mute = true); watch; item = video(); volume(0); item = song(); volume(3); assertEquals("Listen's music stays as it was left", listOf("pause"), asked)
    }
}
