package com.musicglass.personal

import androidx.compose.ui.test.performScrollTo
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cache reduction, stage 6: the Storage page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorageScreenTest {
    @get:Rule val compose = createComposeRule()
    // Another test class may have left downloads of its own behind.
    @org.junit.Before fun fresh() = resetOfflineStoreForTest()
    @org.junit.After fun gone() = resetOfflineStoreForTest()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun `every store has its row, and the age choice is saved`() {
        compose.setContent { MaterialTheme { Column { StorageScreen(ShellModel(), 0.dp) {} } } }
        for (tag in listOf("storage_downloads", "settings_clear_cache", "storage_clear_unplayed", "storage_clear_lyrics", "storage_clear_artwork", "storage_clear_animated_artwork", "storage_other"))
            compose.onNodeWithTag(tag, useUnmergedTree = true).assertExists()
        for (days in CACHE_AGE_CHOICES) compose.onNodeWithTag("storage_age_$days").assertExists()
        // The page scrolls first: a chip only scrolls its own row.
        compose.onNodeWithTag("storage_clear_lyrics").performScrollTo()
        compose.onNodeWithTag("storage_age_90").performScrollTo().performClick()
        assertEquals(90, cacheMaxAgeDays(context))
        compose.onNodeWithTag("storage_age_0").performScrollTo().performClick()
        assertEquals(0, cacheMaxAgeDays(context))
    }

    @Test fun `the downloads and cache rows show a song count and a size`() {
        // 0.40.0 passed the count twice, so the size slot showed the count again ("2 songs · 2").
        val label = "0 songs · ${storageLabel(0L)}"
        compose.setContent { MaterialTheme { Column { StorageScreen(ShellModel(), 0.dp) {} } } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().size >= 2 }
        assertEquals("1 song · 1.0 MB", quantity(R.plurals.n_songs_n, 1, storageLabel(1024L * 1024)))
        assertEquals("3 days", quantity(R.plurals.n_days, 3))
    }

    @Test fun `clearing lyrics asks first, Cancel keeps them, and the clear reports it`() {
        val lyrics = File(context.cacheDir, LYRICS_DIR).apply { mkdirs() }
        val saved = File(lyrics, "song.json").apply { writeText("lyrics") }
        var notice = ""
        compose.setContent { MaterialTheme { Column { StorageScreen(ShellModel(), 0.dp) { notice = it } } } }
        compose.onNodeWithTag("storage_clear_lyrics").performScrollTo().performClick()
        compose.onNodeWithText("Clear saved lyrics?").assertIsDisplayed()
        compose.onNodeWithTag("storage_clear_prompt").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(saved.exists()); assertEquals("", notice)
        compose.onNodeWithTag("storage_clear_lyrics").performScrollTo().performClick()
        compose.onNodeWithTag("storage_confirm_clear").performClick()
        compose.waitUntil(10_000) { notice.isNotEmpty() }
        assertEquals("Saved lyrics cleared", notice); assertFalse(saved.exists()); assertTrue(lyrics.exists())
    }

    @Test fun `the unplayed choices count only songs past each period and never a protected one`() {
        val day = 86_400_000L
        val now = 100 * day
        fun entry(key: String, daysAgo: Int) = CacheEntryInfo(key, "me", key, "HIGH", 1_000, now - daysAgo * day, true)
        val entries = listOf(entry("8", 8), entry("20", 20), entry("40", 40), entry("playing", 40), CacheEntryInfo("other", null, null, null, 5_000, 0, false))
        CacheProtection.clearForTest()
        CacheProtection.hold("player", setOf("playing"))
        try {
            assertEquals(mapOf(7 to 3_000L, 14 to 2_000L, 30 to 1_000L), manualClearSizes(entries, now))
        } finally { CacheProtection.clearForTest() }
    }

    @Test fun `the artwork cache keeps Coil's folder and has a 100 MB limit`() {
        val disk = artworkDiskCache(context)
        assertEquals(100L * 1024 * 1024, disk.maxSize)
        assertEquals(File(context.cacheDir, "coil3_disk_cache").absolutePath, disk.directory.toFile().absolutePath)
        disk.shutdown()
    }

    @Test fun `other is the cache folder less the stores that have rows`() {
        val cache = context.cacheDir
        File(cache, LYRICS_DIR).apply { mkdirs() }.resolve("a").writeBytes(ByteArray(100))
        File(cache, ARTWORK_DISK_DIR).apply { mkdirs() }.resolve("b").writeBytes(ByteArray(200))
        File(cache, ANIMATED_ARTWORK_DIR).apply { mkdirs() }.resolve("c").writeBytes(ByteArray(150))
        File(cache, "player-script.js").writeBytes(ByteArray(300))
        val sizes = measureStorage(context)
        assertTrue(sizes.lyricsBytes >= 100); assertTrue(sizes.artworkBytes >= 200)
        assertTrue(sizes.animatedBytes >= 150); assertTrue(sizes.otherBytes >= 300)
        assertEquals(folderBytes(cache) - folderBytes(File(cache, AUDIO_CACHE_DIR)) - File(cache, "audio-cache-index-v1.tsv").length()
            - sizes.lyricsBytes - sizes.artworkBytes - sizes.animatedBytes, sizes.otherBytes)
    }
}
