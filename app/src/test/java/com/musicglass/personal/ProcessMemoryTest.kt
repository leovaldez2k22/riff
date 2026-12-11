package com.musicglass.personal

import android.content.ComponentCallbacks2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessMemoryTest {
    @Suppress("DEPRECATION")
    @Test fun pageCachesGoOnlyWhenRiffIsInTheBackgroundOrThePhoneIsShortOfMemory() {
        assertTrue(trimsPageMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertTrue(trimsPageMemory(ComponentCallbacks2.TRIM_MEMORY_MODERATE))
        assertTrue(trimsPageMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
        assertTrue(trimsPageMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertTrue(trimsPageMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        // Leaving the screen for a moment, or a phone only beginning to run low, reloads nothing.
        assertFalse(trimsPageMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertFalse(trimsPageMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
    }

    @Test fun startupWarmsTheFilesTheFirstFramesRead() {
        assertEquals(STARTUP_PREFERENCE_FILES.distinct(), STARTUP_PREFERENCE_FILES)
        for (name in listOf("music_collections", "accessibility_display", "provider_session", CROSSFADE_PREFS))
            assertTrue(name, name in STARTUP_PREFERENCE_FILES)
    }

    @Test fun theApplicationTrimsAndWarmsInItsMainProcessOnly() {
        val source = java.io.File("src/main/java/com/musicglass/personal/Strings.kt").readText()
        assertTrue(source.contains("if (role == ProcessRole.Main) warmStartupPreferences(this)"))
        assertTrue(source.contains("if (role == ProcessRole.Main) trimProcessMemory(level)"))
    }
}
