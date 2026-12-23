@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertTrue

/**
 * T1.7 focused bounds & contract tests at 1920 × 1080 for every §10 building block (tolerance <= 1 dp).
 */
class RedesignBuildingBlocksTest {
    private fun renderAndMeasure(
        content: @Composable () -> Unit,
    ): Map<String, List<Rect>> {
        val scene = ImageComposeScene(1920, 1080, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                RiffTheme(true) {
                    Box(Modifier.fillMaxSize()) { content() }
                }
            }
        }
        return try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            val result = linkedMapOf<String, MutableList<Rect>>()
            for (node in scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }) {
                val tag = node.config.getOrNull(SemanticsProperties.TestTag) ?: continue
                result.getOrPut(tag) { mutableListOf() } += node.boundsInRoot
            }
            result
        } finally {
            scene.close()
        }
    }

    private fun Map<String, List<Rect>>.byTag(tag: String): Rect =
        getValue(tag).first()

    private fun assertNear(expected: Float, actual: Float, label: String) {
        assertTrue(abs(expected - actual) <= 1f, "$label: expected $expected ± 1 dp, got $actual")
    }

    @Test fun pageTitleRowAndBackButtonMatchShellCssBounds() {
        val rects = renderAndMeasure {
            BackButton(onClick = {})
            Box(Modifier.fillMaxSize().padding(start = RiffRedesignShell.contentLeft, end = RiffRedesignShell.edge)) {
                PageTitleRow(title = "Home", account = AccountState.SignedIn(AccountProfile("Alex")), accountName = "Alex")
            }
        }
        val back = rects.byTag("redesign_back_button")
        assertNear(38f, back.left, "BackButton left")
        assertNear(34f, back.top, "BackButton top")
        assertNear(48f, back.width, "BackButton width")
        assertNear(48f, back.height, "BackButton height")

        val row = rects.byTag("redesign_page_title_row")
        assertNear(140f, row.left, "PageTitleRow left")
        assertNear(1740f, row.width, "PageTitleRow width")
        assertNear(34f, row.top, "PageTitleRow top")
        assertNear(64f, row.height, "PageTitleRow height")

        val avatar = rects.byTag("redesign_page_avatar")
        assertNear(48f, avatar.width, "PageTitleRow avatar width")
        assertNear(48f, avatar.height, "PageTitleRow avatar height")
        assertNear(1880f, avatar.right, "PageTitleRow avatar right")
    }

}
