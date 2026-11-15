package com.musicglass.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R3.8 (finding V4): the transport cluster keeps its place at the ends of the queue, the title block is centred,
 * and the lyric tools are icons whose tooltips carry their value. Offscreen; no window or audio.
 *
 * The deck also draws "Previous track"/"Next track" over the side artwork, so a lookup for the transport button filters
 * by size: the transport controls are 32 dp, the deck previews are artwork-sized.
 */
class NowPlayingLayoutTest {
    private val songs = FixtureTracks.all
    /** The same track with different neighbours, so only the queue ends change between the three renders. */
    private fun state(previous: SongItem?, next: SongItem?, track: SongItem = songs[0]) = NowPlayingState(
        track = track, previous = previous, next = next,
        playing = false, buffering = false, canGoBack = true,
        entryId = "e0", previousId = previous?.let { "prev" }, nextId = next?.let { "next" },
        revision = 0, queueOpen = false)

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }
    private fun transport(scene: ImageComposeScene, description: String): SemanticsNode = nodes(scene).first {
        it.boundsInRoot.width <= RiffDesktop.iconTarget.value * 1.5f &&
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { line -> line.toString() == description }
    }
    /** The disabled flag sits on its own semantics node of the same layout node, so match by bounds. */
    private fun disabled(scene: ImageComposeScene, description: String): Boolean {
        val bounds = transport(scene, description).boundsInRoot
        return nodes(scene).any { it.boundsInRoot == bounds && SemanticsProperties.Disabled in it.config }
    }
    private fun disabledAt(scene: ImageComposeScene, bounds: Rect): Boolean =
        nodes(scene).any { it.boundsInRoot == bounds && SemanticsProperties.Disabled in it.config }

    private data class Player(val play: Rect, val previous: Rect, val next: Rect, val previousDisabled: Boolean, val nextDisabled: Boolean)

    /** Each queue position is rendered in a fresh scene, so no state carries over between the three cases. */
    private suspend fun render(ui: kotlinx.coroutines.CoroutineDispatcher, previous: SongItem?, next: SongItem?): Player {
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(true) { NowPlayingStage(state(previous, next), remember { mutableStateOf(0L) }, {}) }
        }
        try {
            repeat(10) { Snapshot.sendApplyNotifications(); scene.render(it * 16_666_667L).close(); delay(5) }
            val play = transport(scene, "Play").boundsInRoot
            val previous = transport(scene, "Previous track").boundsInRoot
            val next = transport(scene, "Next track").boundsInRoot
            return Player(play, previous, next, disabledAt(scene, previous), disabledAt(scene, next))
        } finally { scene.close() }
    }

    @Test fun thePlayButtonDoesNotMoveAtTheEndsOfTheQueue() = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val middle = render(ui, songs[1], songs[2])
        val first = render(ui, null, songs[2])
        val last = render(ui, songs[1], null)

        val clusterMiddle = (middle.previous.left + middle.next.right) / 2f
        assertTrue(abs(middle.play.center.x - clusterMiddle) < 1.5f, "the play button sits at the cluster's centre: ${middle.play.center.x} vs $clusterMiddle")

        assertEquals(middle.play, first.play, "the play button keeps its bounds on the first song")
        assertEquals(middle.play, last.play, "the play button keeps its bounds on the last song")

        assertFalse(middle.previousDisabled, "Previous can act in the middle of the queue")
        assertFalse(middle.nextDisabled, "Next can act in the middle of the queue")
        assertTrue(first.previousDisabled, "Previous stays in place and is disabled on the first song")
        assertFalse(first.nextDisabled, "Next can still act on the first song")
        assertFalse(last.previousDisabled, "Previous can still act on the last song")
        assertTrue(last.nextDisabled, "Next stays in place and is disabled on the last song")
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun aDisabledTransportButtonDoesNotAct() = withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(true) { NowPlayingStage(state(null, songs[2]), remember { mutableStateOf(0L) }, { commands += it }) }
        }
        var frame = 0L
        suspend fun settle() { repeat(10) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667).close(); delay(5) } }
        try {
            settle()
            assertTrue(commands.isEmpty())
            val at = transport(scene, "Previous track").boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
            settle()
            assertTrue(commands.isEmpty(), "a disabled Previous dispatches nothing: $commands")
        } finally { scene.close() }
    }

    @Test fun aDisabledIconButtonReportsItselfDisabled() = withOffscreenUi { ui ->
        val clicks = mutableListOf<Int>()
        val scene = ImageComposeScene(300, 200, Density(1f), ui) {
            RiffTheme(true) { RiffIconButton(RiffIcons.Play, "Go", enabled = false) { clicks += 1 } }
        }
        var frame = 0L
        suspend fun settle() { repeat(8) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667).close(); yield() } }
        try {
            settle()
            assertTrue(disabled(scene, "Go"), "a disabled icon button is marked disabled")
            val at = transport(scene, "Go").boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
            settle()
            assertTrue(clicks.isEmpty(), "a disabled icon button does not click")
        } finally { scene.close() }
    }

    @Test fun theTitleBlockIsCentred() = withOffscreenUi { ui ->
        val track = songs[1].copy(title = "Short")
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(true) { NowPlayingStage(state(songs[1], songs[2], track), remember { mutableStateOf(0L) }, {}) }
        }
        var frame = 0L
        suspend fun settle() { repeat(10) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667).close(); delay(5) } }
        try {
            settle()
            fun alignment(text: String): TextAlign? {
                val node = nodes(scene).first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { line -> line.text == text } }
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                return layouts.single().layoutInput.style.textAlign
            }
            assertEquals(TextAlign.Center, alignment("Short"), "the title is centred")
            assertEquals(TextAlign.Center, alignment(track.artist), "the artist is centred")
        } finally { scene.close() }
    }

    @Test fun everyLyricToolIsAnIconWithItsValue() = withOffscreenUi { ui ->
        val song = songs.first().copy(scope = "local")
        val lines = listOf(LyricLine(0, 12_000, "तुम ही हो", parts = listOf(LyricPart(0, 12_000, 0, 9)), knownEnd = true, romanized = "tum hi ho"))
        val loaded = LyricsLoadState.Loaded(LyricsDocument("Fixture word source", "", lines), 200, documentId = "fixture")
        val scene = ImageComposeScene(900, 850, Density(1f), ui) {
            RiffTheme(true) { LyricsPanel(song, loaded, loaded, { 0L }, {}, { _, _ -> }, {}) }
        }
        try {
            repeat(10) { Snapshot.sendApplyNotifications(); scene.render(it * 16_666_667L).close(); yield() }
            val descriptions = nodes(scene).flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.map { it.toString() }
            assertTrue("Lyrics timing: +0.2 s" in descriptions, "the timing tool carries its value: $descriptions")
            assertTrue(descriptions.any { it.startsWith("Romanisation:") }, "the romanisation tool names its mode: $descriptions")
            assertTrue("Select lines" in descriptions, "the line-selection tool is there: $descriptions")
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith("Timing ·") }
            }, "no timing pill is left")
        } finally { scene.close() }
    }
}
