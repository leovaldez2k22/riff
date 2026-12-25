package com.musicglass.personal

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cache's part of the Storage page: automatic from the start, a size of one's own, and cleaning at once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class CacheKeeperTileTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @Test fun aSizeIsKeptAndCleaningTakesOnlyWhatIsLeftOver() {
        var notice = ""; var cleaned = 0; val old = File(context.cacheDir, "copy-old").apply { writeBytes(ByteArray(300_000)); setLastModified(System.currentTimeMillis() - 2 * 86_400_000L) }; val new = File(context.cacheDir, "copy-new").apply { writeText("x") }
        compose.setContent { CacheKeeperTile({ notice = it }) { cleaned++ } }
        compose.onNodeWithTag("cache_size_0").assertIsSelected(); compose.onNodeWithTag("cache_size_${CACHE_SIZES[2]}").performScrollTo().performClick(); compose.waitUntil(10_000) { cleaned == 1 }
        compose.onNodeWithTag("cache_size_${CACHE_SIZES[2]}").assertIsSelected(); assertEquals(CACHE_SIZES[2], CacheKeeper.chosen(context)); assertTrue(old.exists())
        compose.waitForIdle(); compose.onNodeWithTag("cache_clean_now").assertIsDisplayed().performClick(); compose.waitUntil(20_000) { notice.isNotEmpty() }; assertTrue(notice, notice.startsWith("Freed")); assertFalse(old.exists()); assertTrue(new.exists()); assertTrue(CacheKeeper.state(context).cleanedAt > 0)
    }
}
