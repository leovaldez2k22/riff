@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertTrue

/** Recovery R4.22: the shared empty, offline, failed and loading states. */
class RiffStatesTest {
    private class Rig(val scene: ImageComposeScene, val calls: MutableList<String>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 20) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withContent(content: @androidx.compose.runtime.Composable () -> Unit, block: suspend (Rig) -> Unit) =
        withOffscreenUi { ui ->
            assertTrue(java.awt.Window.getWindows().isEmpty())
            val calls = mutableListOf<String>()
            val scene = ImageComposeScene(1000, 700, Density(1f), ui) {
                RiffTheme(true) {
                    CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                        LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) { content() }
                    }
                }
            }
            try { block(Rig(scene, calls)) } finally { scene.close() }
            assertTrue(java.awt.Window.getWindows().isEmpty())
        }

    @Test fun anEmptyStateHasAHeadingLineAndButton() = withContent({
        RiffEmptyState(RiffIcons.Library, "No songs yet", "Import a folder or save a song offline.", "Import", {})
    }) { r ->
        r.settle()
        assertTrue(r.text("No songs yet") != null)
        assertTrue(r.text("Import a folder or save a song offline.") != null)
        assertTrue(r.text("Import") != null)
    }

    @Test fun offlineOffersDownloads() {
        var opened = false
        withContent({ RiffOfflineState({ opened = true }) }) { r ->
            r.settle()
            assertTrue(r.text("You're offline") != null)
            assertTrue(r.text("Go to Downloads") != null)
            r.click(r.text("Go to Downloads")!!)
            r.settle()
            assertTrue(opened, "Go to Downloads calls back")
        }
    }

    @Test fun failedUsesRetryOrSignInByAccountProblem() = withContent({
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
            RiffFailedState("Home", false, {}, {})
            RiffFailedState("Library", true, {}, {})
        }
    }) { r ->
        r.settle()
        assertTrue(r.text("Retry") != null, "an ordinary failure offers Retry")
        assertTrue(r.text("Sign in") != null, "an account problem offers Sign in")
    }

    @Test fun loadingShowsTheSkeletonThenTheContent() = withContent({
        RiffPageState(PageState.Loading as PageState<String>, { HomeSkeleton() }, { RiffText("Empty") }) { items ->
            items.forEach { RiffText(it) }
        }
    }) { r ->
        r.settle()
        assertTrue(r.text("Empty") == null, "the skeleton is shown, not the empty state")
        // Android ShelfSkeleton: announced once, politely; the placeholder blocks are not separate nodes.
        val loading = r.nodes().filter { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Loading Home") }
        assertTrue(loading.size == 1, "one Loading Home announcement")
        assertTrue(loading.single().config.getOrNull(SemanticsProperties.LiveRegion) == androidx.compose.ui.semantics.LiveRegionMode.Polite)
        fun merged(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::merged)
        val spoken = r.scene.semanticsOwners.flatMap { merged(it.rootSemanticsNode) }
            .single { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Loading Home") }
        assertTrue(spoken.children.isEmpty(), "the blocks are hidden from screen readers")
    }

    /** Night plan 5B: the empty queue is the shared empty state, and its button opens History. */
    @Composable private fun lastSongQueue(onShowHistory: (() -> Unit)?) {
        val only = QueueEntry(song = FixtureTracks.all.first())
        QueueView(currentTrack = only.song, queueEntries = listOf(only), queueRevision = 1, currentEntryId = only.queueId,
            lastRemovedItem = null, onPlayQueueEntry = { _, _ -> }, onReorder = { _, _ -> }, onReorderEntry = { _, _, _ -> },
            onMoveEntryToPosition = { _, _, _ -> }, onRemoveEntry = {}, onUndoRemove = {}, onOpenAlbum = {}, onOpenArtist = {},
            onShowHistory = onShowHistory)
    }

    @Test fun anEmptyQueueUsesTheSharedStateAndItsButtonShowsHistory() {
        var shown = 0
        withContent({ lastSongQueue { shown++ } }) { r ->
            r.settle()
            assertTrue(r.text("Nothing up next") != null)
            assertTrue(r.text("Add songs from any page, or open History.") != null)
            r.click(r.text("Show history")!!)
            r.settle()
            assertTrue(shown == 1, "Show history calls back")
        }
    }

    @Test fun anEmptyQueueWithoutHistoryOffersNoButton() = withContent({ lastSongQueue(null) }) { r ->
        r.settle()
        assertTrue(r.text("Nothing up next") != null)
        assertTrue(r.text("Show history") == null)
    }
}
