package com.musicglass.personal

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.provider.Settings
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ResourceEfficiencyTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun systemVolumeObserverSharesOneRegistrationAndFiltersUnrelatedSettings() {
        val audio = context.getSystemService(AudioManager::class.java)
        val shadowResolver = shadowOf(context.contentResolver)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)

        val first = mutableListOf<Int>()
        val second = mutableListOf<Int>()
        val stopA = SystemVolumeObserver.watch(context) { first += it }
        val stopB = SystemVolumeObserver.watch(context) { second += it }
        try {
            assertTrue(SystemVolumeObserver.isRegistered)
            val observers = shadowResolver.getContentObservers(Settings.System.CONTENT_URI)
            assertEquals("multiple callers share one ContentObserver", 1, observers.size)

            // Unrelated system setting write (e.g. auto-brightness): STREAM_MUSIC unchanged -> zero callbacks.
            observers.first().dispatchChange(false, Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS))
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("unchanged music volume fires nothing", first.isEmpty() && second.isEmpty())

            // Actual music volume change notifies every listener once.
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 9, 0)
            observers.first().dispatchChange(false, Settings.System.CONTENT_URI)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(listOf(9), first)
            assertEquals(listOf(9), second)

            // Removing one listener keeps the shared observer active for the remaining listener.
            stopA()
            assertTrue(SystemVolumeObserver.isRegistered)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
            observers.first().dispatchChange(false, Settings.System.CONTENT_URI)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(listOf(9), first)
            assertEquals(listOf(9, 3), second)
        } finally {
            stopA()
            stopB()
        }
        assertFalse("last listener unregisters the shared ContentObserver", SystemVolumeObserver.isRegistered)
    }

    @androidx.annotation.OptIn(markerClass = [UnstableApi::class])
    @Test fun media3CachesShareOneDatabaseProvider() {
        assertSame(MusicDiskCache.databaseProvider(context), MusicDiskCache.databaseProvider(context))
    }

    @Test fun resourceCapsMatchEfficiencyTargets() {
        assertEquals(16 * 1024 * 1024, RIFF_AHEAD_BYTES)
        assertEquals(720, MAX_ANIMATED_VIDEO_SIZE)
        assertEquals(4 * 1024 * 1024, ANIMATED_COVER_BUFFER_BYTES)
        assertEquals(0.12, ARTWORK_MEMORY_PERCENT, 0.0001)
        assertEquals(2 * 60_000L, SOLVER_IDLE_MS)
        assertEquals(49L, LIVING_BACKDROP_FRAME_MS)
    }
}
