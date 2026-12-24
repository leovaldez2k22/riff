package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 24 December 2026: Library drawn ahead of its first visit had its covers still growing in, so the visit froze anyway. */
class LibraryDriftEntranceTest {
    /** Whether the field looks the same in its first drawn frames as it does long after. */
    private fun fullSizeAtOnce(hidden: Boolean): Boolean {
        // Songs without a picture: a cover would load and fade in at its own pace.
        val items = (1..12).map { LibraryFieldItem("song:$it", "Song $it", "Artist $it", LibraryFieldKind.Song) }
        val scene = ImageComposeScene(1000, 700, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalPageHidden provides hidden, LocalMotionPolicy provides MotionPolicy(false, 1f)) {
                Box(Modifier.fillMaxSize().background(Color.Black)) { LibraryDriftField(items, false, null, null, {}, {}) }
            }
        }
        fun at(ms: Long): ByteArray {
            Snapshot.sendApplyNotifications()
            return scene.render(ms * 1_000_000L).use { it.encodeToData()!!.bytes }
        }
        try {
            repeat(3) { at(it * 16L) }
            val early = at(48)
            for (ms in 64L..4_000L step 32L) at(ms)
            return early.contentEquals(at(4_016))
        } finally { scene.close() }
    }

    @Test fun aFieldBuiltOutOfSightHasItsCoversAtFullSizeAtOnce() = assertTrue(fullSizeAtOnce(hidden = true))

    @Test fun aFieldBuiltInViewStillGrowsIn() = assertFalse(fullSizeAtOnce(hidden = false))
}
