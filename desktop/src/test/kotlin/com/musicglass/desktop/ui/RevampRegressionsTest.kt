@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.*
import kotlinx.coroutines.yield
import org.junit.Rule
import kotlin.test.*

/** What the revamp of 25 December 2026 broke and the owner had put back the same day. */
class RevampRegressionsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private val songs = FixtureTracks.all.take(3)

    private class Rig(val scene: ImageComposeScene, val sent: MutableList<DesktopCommand>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 30) = repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun texts(label: String) = nodes().filter { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } }
        fun described(label: String) = nodes().firstOrNull { label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        fun press(node: SemanticsNode?) {
            var at = node
            while (at != null && at.config.getOrNull(SemanticsActions.OnClick) == null) at = at.parent
            assertNotNull(at, "something to press").config[SemanticsActions.OnClick].action!!.invoke()
        }
        fun rightClick(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center, buttons = PointerButtons(isSecondaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun draw(host: DesktopHost?, page: @Composable (HostCommandSink) -> Unit, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        val sent = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides null,
                    LocalPlayerBarArtwork provides remember { mutableStateOf<Rect?>(null) },
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) { Box(Modifier.fillMaxSize()) { page { sent += it } } }
            }
        }
        try { Rig(scene, sent).let { it.settle(); block(it) } } finally { scene.close() }
    }

    // Owner, 25 December 2026: "The picture always opens Settings again". It had led to the account page while signed out,
    // and nothing else on the page led to Settings.
    private fun pictureOpensSettings(name: String, page: @Composable (AccountState, HostCommandSink) -> Unit) {
        val states = listOf(AccountState.SignedOut, AccountState.Restoring, AccountState.Expired(), AccountState.SignedIn(AccountProfile("Listener")))
        states.forEach { account ->
            draw(null, { page(account, it) }) { r ->
                r.sent.clear()
                r.press(r.described("Account and settings") ?: error("no round picture on $name, $account"))
                assertEquals(listOf<DesktopCommand>(DesktopCommand.SetRoute(WorkspaceRoute.Settings)), r.sent.toList(), "$name, $account")
            }
        }
    }

    @Test fun thePictureOnHome() = pictureOpensSettings("Home") { account, send ->
        HomeStage(HomeScreenState(PageState.Empty, emptyList(), null, emptyList(), false, emptyList(), account = account), send, null) }
    @Test fun thePictureOnCharts() = pictureOpensSettings("Charts") { account, send -> ChartsStage(ChartsScreenState(ChartsData(), account), send) }
    @Test fun thePictureOnHistory() = pictureOpensSettings("History") { account, send -> HistoryStage(null, Scopes.GUEST, account, null, null, null, send) }
    @Test fun thePictureOnLibrary() = pictureOpensSettings("Library") { account, send ->
        LibraryStage(LibraryScreenState(DesktopCatalog(), emptyList(), null, null, accountState = account), send, {}) }
    @Test fun thePictureOnPodcasts() = pictureOpensSettings("Podcasts") { account, send -> PodcastsStage(PageState.Ready(emptyList()), send, account = account) }
    @Test fun thePictureOnRadio() = pictureOpensSettings("Radio") { account, send -> RadioStage(PageState.Ready(emptyList()), "Featured", send, account = account) }
    @Test fun thePictureOnThisPc() = pictureOpensSettings("This PC, empty") { account, send -> ThisPcStage(ThisPcScreenState(DesktopCatalog(), accountState = account), send, {}) }
    @Test fun thePictureOnThisPcWithSongs() = pictureOpensSettings("This PC") { account, send ->
        ThisPcStage(ThisPcScreenState(DesktopCatalog(all = songs), listOf(WatchedFolderInfo("f1", "D:\\Music", 3, 1_000_000L, WatchedFolderState.Watching)), accountState = account), send, {}) }
    @Test fun thePictureOnSearch() = listOf("", "dua").forEach { words -> pictureOpensSettings("Search \"$words\"") { account, send ->
        SearchStage(SearchScreenState(words, DesktopCatalog(), SearchSuggestions(), emptyList(), null, null, emptyList(), account = account), send, recents = null) } }

    @Test fun aPagesOwnActionStandsWhereTheGeneralOneStood() {
        val done = mutableListOf<String>()
        fun action(id: String, by: String) = MenuAction(id, id, RiffIcons.Play) { done += "$by $id" }
        val shown = withPageActions(listOf("play", "download", "share").map { action(it, "general") }, listOf("play", "remove-download", "folder").map { action(it, "own") })
        assertEquals(listOf("play", "share", "remove-download", "folder"), shown.map { it.id })
        shown.first().run()
        assertEquals(listOf("own play"), done)
    }

    @Test fun downloadsOffersRemoveDownloadOnce() = draw(hosts.create(), { send ->
        DownloadsStage(rows = songs.map { DesktopDownloadItem(DownloadJob("local", it.id, DownloadState.Complete, 1_000_000L, -1L), it) }, pending = null,
            folder = "/tmp/downloads", dispatch = send, modifier = Modifier.fillMaxSize())
    }) { r ->
        r.press(r.tagged("downloads_row_more:0")); r.settle()
        assertEquals(1, r.texts("Remove download").size, "in ${r.scene.renderedText()}")
        assertEquals(0, r.texts("Download").size, "a song that is here is not offered for download")
        assertEquals(1, r.texts("Show in folder").size)
    }

    // The menu's Play started the song anew, which replaces the queue (PlayTrack, owner 27 November 2026).
    @Test fun playInTheQueuesMenuKeepsTheQueue() {
        val host = hosts.create()
        val next = host.state.value.queueEntries[1]
        draw(host, { send ->
            RiffFullPlayer(state = FullPlayerState(songs[0], true, false, .6f, false, RepeatMode.Off, false, true, null, "This PC", null),
                position = remember { mutableStateOf(0L) }, progress = 1f, onClose = {}, dispatch = send, onSeek = {}, onTogglePlay = {}, onNext = {}, onPrevious = {},
                onToggleShuffle = {}, onToggleRepeat = {}, onVolume = {}, onLike = {}, onLyrics = {}, onQueue = {}, onMiniPlayer = {}, panel = PlayerPanel.Queue, onPanel = {})
        }) { r ->
            r.rightClick(r.texts(next.song.title).lastOrNull() ?: error("no ${next.song.title} in ${r.scene.renderedText()}")); r.settle()
            assertEquals(1, r.texts("Remove from queue").size, "the menu is open: ${r.scene.renderedText()}")
            r.sent.clear()
            r.press(r.texts("Play").single())
            assertEquals(next.queueId, assertIs<DesktopCommand.PlayQueueEntry>(r.sent.single()).entryId)
        }
        assertEquals(FixtureTracks.all.size, host.state.value.queueEntries.size)
    }
}
