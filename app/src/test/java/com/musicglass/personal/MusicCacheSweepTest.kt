package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cache reduction, stage 2: the sweep runs at most once in 24 hours, and writes one line. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
class MusicCacheSweepTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun `the sweep runs once a day unless forced, and writes one line the event log keeps`() {
        MusicDiskCache.get(context)
        context.getSharedPreferences(MUSIC_CACHE_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        val lines = mutableListOf<String>()
        val day = 86_400_000L; val start = 1_000 * day
        assertTrue(sweepCache(context, start) { lines += it })
        assertFalse(sweepCache(context, start + day - 1) { lines += it })
        assertTrue(sweepCache(context, start + day - 1, force = true) { lines += it })
        assertTrue(sweepCache(context, start + 2 * day) { lines += it })
        assertEquals(3, lines.size)
        assertTrue(lines.first(), lines.first().matches(Regex("""cache_sweep never_heard=0 downloaded=0 quality=0 aged=0 mb=0\.0 ms=\d+""")))
        assertEquals(lines.first().substringBefore(" ms="), DiagnosticEvent.parse(lines.first()).toString().substringBefore(" ms="))
    }

    @Test fun `the age setting keeps one of its choices`() {
        context.getSharedPreferences(MUSIC_CACHE_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        assertEquals(30, cacheMaxAgeDays(context))
        setCacheMaxAgeDays(context, 0); assertEquals(0, cacheMaxAgeDays(context))
        context.getSharedPreferences(MUSIC_CACHE_PREFS, Context.MODE_PRIVATE).edit().putInt(CACHE_MAX_AGE_KEY, 7).commit()
        assertEquals(30, cacheMaxAgeDays(context))
    }
}
