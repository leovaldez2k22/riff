@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
import java.io.File

/**
 * Owner, 28 December 2026: Riff clicked and played through for a whole night. The real host, sound worker and requests run
 * behind the real pages, drawn off screen and driven by hand: each `<name>.in` file put into the exchange folder is run line
 * by line and answered in `<name>.out`. By hand only, always on a copy of the data folder (`-Driff.data.dir`), never the
 * person's own. Lines: click/rclick/hover/double <text>[#n], at x y, scroll x y dy, drag x y x y, key [ctrl+]name, type
 * text, wait ms, until|gone ms text, playing ms, volume 0..1, shot name [scale], texts, targets, state, frames, size w h, back, home [route], quit.
 */
internal object LiveDrive {
    private var width = 1440; private var height = 900
    private var frames = mutableListOf<Double>()

    @Composable private fun Window(host: DesktopHost, onKeys: ((KeyEvent) -> Boolean) -> Unit) {
        val hostState = remember(host) { host.state.distinctUntilChanged { a, b -> a === b || a.copy(encore = b.encore) == b } }.collectAsState(host.snapshot)
        val snapshot by remember { frameState(hostState) }
        val position = rememberPlaybackPosition(host.clock)
        val catalog by host.catalog.collectAsState()
        val topBarTone = remember { TopBarTone() }; val typing = remember { TypingState() }; val find = remember { LyricsFindRequests() }
        val counts = remember { PlayCounts(dataSaver = { host.snapshot.dataSaver }) }
        val warmUp = remember { PageWarmUp() }
        val searchFocus = remember { FocusRequester() }; var searchGeneration by remember { mutableIntStateOf(0) }
        var shortcuts by remember { mutableStateOf(false) }; var commands by remember { mutableStateOf(false) }
        SideEffect { onKeys { event ->
            val shortcut = ShortcutRegistry.match(event, typing.active)
            if (shortcut == null) false
            else if (shortcut.id == "escape" && shortcuts) { shortcuts = false; true }
            else if (shortcut.id == "escape" && commands) { commands = false; true }
            else if (shortcut.id == "search" && !commands && !shortcuts && find.ask()) true
            else ShortcutRegistry.execute(shortcut.id, host.snapshot, host.clock.value.positionAt(System.nanoTime()), host::dispatch,
                onSearch = { host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search)); searchGeneration++ },
                onCommands = { commands = true }, onHelp = { shortcuts = true })
        } }
        LaunchedEffect(host) {
            host.state.first { it.initialized }
            host.dispatch(DesktopCommand.LoadHome())
            host.state.first { it.homeFeed !is com.musicglass.data.PageState.Loading && it.homeFeed != com.musicglass.data.PageState.Empty }
            host.dispatch(DesktopCommand.LoadPublicFeed(true, host.snapshot.podcastGenre))
            host.dispatch(DesktopCommand.LoadPublicFeed(false, host.snapshot.radioCategory))
            host.dispatch(DesktopCommand.LoadExplore)
        }
        CompositionLocalProvider(LocalArtworkRepository provides host.artworkRepository) {
            val artwork by rememberArtworkColour(snapshot.currentTrack)
            val accent = resolvedDesktopAccent(accent = snapshot.accent, accentTint = snapshot.accentTint, accentMode = snapshot.accentMode,
                customAccentColor = snapshot.customAccentColor, artworkColor = snapshot.currentTrack.takeIf { it.id.isNotBlank() }?.let { artwork })
            CompositionLocalProvider(LocalDesktopHost provides host, LocalTypingState provides typing, LocalLyricsFind provides find,
                LocalPlayCounts provides counts, LocalPageWarmUp provides warmUp, LocalDesktopCatalog provides catalog, LocalAccent provides accent,
                LocalTopBarTone provides topBarTone, LocalGlassStyle provides desktopGlassStyle(snapshot.glassQuality)) {
                RiffTheme(snapshot.reducedMotion) {
                    CompositionLocalProvider(LocalSurfaceTint provides rememberSurfaceTint(artwork)) {
                        LeavingPartsHost {
                            RiffShellSurface({ snapshot.currentTrack }, snapshot.glassQuality,
                                rememberLivingGlow(snapshot.currentTrack, snapshot.homeMood?.title, rememberPausedFor(snapshot.playWhenReady), snapshot.glassQuality),
                                ShellBackground.of(snapshot.shellBackground)) {
                                Box(Modifier.fillMaxSize()) {
                                    val over = rememberRiffBackdrop()
                                    val constraints = WorkspaceLayoutCalculator.calculate(windowWidth = width.dp, windowHeight = height.dp,
                                        desiredInspectorTab = snapshot.inspectorTab, userSidebarWidth = snapshot.sidebarWidthDp.dp, userInspectorWidth = snapshot.inspectorWidthDp.dp)
                                    val workspace: @Composable () -> Unit = remember(host, constraints) { {
                                        Column(Modifier.fillMaxSize()) { DesktopWorkspace(host, hostState, position, constraints, searchFocus, searchGeneration) }
                                    } }
                                    RiffPlayerHost(snapshot, position, host::dispatch, overlayBackdrop = over, content = workspace)
                                    val active = if (snapshot.windowMode == WindowMode.Main && snapshot.playerOpen) over else LocalRiffBackdrop.current
                                    CompositionLocalProvider(LocalRiffBackdrop provides active, LocalPageBackdrop provides active) {
                                        if (snapshot.windowMode == WindowMode.Main) TitleBar(TitleBarState(mini = false, maximized = false), { action -> when (action) {
                                            CaptionAction.Back -> host.dispatch(DesktopCommand.NavigateBack)
                                            CaptionAction.Forward -> host.dispatch(DesktopCommand.NavigateForward)
                                            CaptionAction.Refresh -> host.dispatch(DesktopCommand.RefreshPage)
                                            CaptionAction.Home -> host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home))
                                            CaptionAction.RestoreMain -> host.dispatch(DesktopCommand.ShowMain)
                                            else -> Unit
                                        } })
                                        RiffShortcutHelp(expanded = shortcuts) { shortcuts = false }
                                        if (commands) CommandBox(host.snapshot, host::quickSongs, host::quickOnline, host::dispatch) { commands = false }
                                        val undo = noticeUndo(snapshot, host::dispatch)
                                        RiffNotice(snapshot.notificationMessage, serial = snapshot.noticeSerial, undoLabel = if (undo != null) "Undo" else null, onUndo = undo,
                                            onDismiss = { host.dispatch(DesktopCommand.DismissNotification()) },
                                            modifier = if (snapshot.playerOpen) Modifier.align(Alignment.TopCenter).padding(top = RiffNoticeTokens.overPlayerTop)
                                            else Modifier.align(Alignment.BottomCenter).padding(bottom = noticeClearance(snapshot.replayTarget()?.positionMs, true) + RiffDesktop.rowInset))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Everything a person could press now: the topmost pop-up alone while one is open, and the player without the page under it. */
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        val layers = scene.semanticsOwners.map { walk(it.unmergedRootSemanticsNode) }.filter { layer -> layer.any { it.config.contains(SemanticsActions.OnClick) } }
        val top = layers.lastOrNull() ?: return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        val player = top.indexOfFirst { own(it) == "Close the player" }
        return if (player < 0) top else top.drop(player)
    }
    private fun own(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.takeIf(String::isNotBlank)
        ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf(String::isNotBlank)
    private fun label(node: SemanticsNode): String = own(node) ?: node.children.mapNotNull { label(it).takeIf(String::isNotBlank) }.joinToString(" ").take(80)
    private fun seen(b: Rect) = b.width > 1 && b.height > 1 && b.center.x in 0f..width.toFloat() && b.center.y in 0f..height.toFloat()
    private fun place(b: Rect) = "${b.left.toInt()},${b.top.toInt()} ${b.width.toInt()}x${b.height.toInt()}"

    @JvmStatic fun main(args: Array<String>) {
        val exchange = File(args[0]).apply { mkdirs() }
        val data = File(checkNotNull(System.getProperty("riff.data.dir")) { "Give a copy of the data folder" })
        check(!data.canonicalPath.contains("AppData${File.separator}Local${File.separator}Riff")) { "Never the person's own data" }
        // A missing file counts as on, and the phones on the network would be found.
        check(Regex("\"enabled\"\\s*:\\s*false").containsMatchIn(File(data, "wifi-sync/wifi-sync.json").takeIf(File::isFile)?.readText().orEmpty())) { "Phone sync must be off in the copy" }
        val host = DesktopHost(replayPeaks = ReplayPeaks())
        withOffscreenUi { ui ->
            var keys: (KeyEvent) -> Boolean = { false }
            fun make() = ImageComposeScene(width, height, Density(1f), ui) { Window(host) { keys = it } }
            var scene = make()
            var pointer = Offset(5f, 5f)
            suspend fun frame() {
                Snapshot.sendApplyNotifications()
                val start = System.nanoTime()
                if (scene.hasInvalidations()) { scene.render(System.nanoTime()).close(); frames += (System.nanoTime() - start) / 1e6 }
                yield(); delay(3)
            }
            suspend fun run(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) frame() }
            fun texts() = nodes(scene).filter { seen(it.boundsInRoot) }.mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } }
            fun find(text: String): Offset {
                val wanted = text.substringBeforeLast('#', text); val nth = text.substringAfterLast('#', "1").toIntOrNull() ?: 1
                val all = nodes(scene).filter { it.config.contains(SemanticsActions.OnClick) || it.config.contains(SemanticsActions.SetText) }.filter { seen(it.boundsInRoot) }
                val hits = all.filter { label(it).equals(wanted, true) }.ifEmpty { all.filter { label(it).contains(wanted, true) } }
                return (hits.getOrNull(nth - 1) ?: nodes(scene).filter { own(it)?.contains(wanted, true) == true && seen(it.boundsInRoot) }.getOrNull(nth - 1)
                    ?: error("nothing called '$wanted' is on screen")).boundsInRoot.center
            }
            suspend fun move(to: Offset) { pointer = to; scene.sendPointerEvent(PointerEventType.Move, to); run(60) }
            suspend fun press(at: Offset, right: Boolean = false, times: Int = 1) {
                move(at)
                repeat(times) {
                    scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = !right, isSecondaryPressed = right), button = if (right) PointerButton.Secondary else PointerButton.Primary)
                    run(40)
                    scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = if (right) PointerButton.Secondary else PointerButton.Primary)
                    run(60)
                }
            }
            val named = mapOf("enter" to Key.Enter, "escape" to Key.Escape, "space" to Key.Spacebar, "tab" to Key.Tab, "backspace" to Key.Backspace, "left" to Key.DirectionLeft,
                "right" to Key.DirectionRight, "up" to Key.DirectionUp, "down" to Key.DirectionDown, "delete" to Key.Delete, "home" to Key.MoveHome, "end" to Key.MoveEnd,
                "pagedown" to Key.PageDown, "pageup" to Key.PageUp, "f1" to Key.F1, "f5" to Key.F5, "f11" to Key.F11, "comma" to Key.Comma, "slash" to Key.Slash)
            suspend fun key(text: String) {
                val parts = text.lowercase().split('+'); val name = parts.last()
                val key = named[name] ?: Key(java.awt.event.KeyEvent.getExtendedKeyCodeForChar(name.first().code))
                for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) {
                    val event = KeyEvent(key, type, codePoint = if (name.length == 1) name.first().code else 0, isCtrlPressed = "ctrl" in parts, isShiftPressed = "shift" in parts, isAltPressed = "alt" in parts)
                    if (!scene.sendKeyEvent(event)) keys(event)
                    run(30)
                }
            }
            suspend fun line(text: String): String {
                val verb = text.substringBefore(' '); val rest = text.substringAfter(' ', "").trim(); val n = rest.split(' ').mapNotNull { it.toFloatOrNull() }
                val started = System.nanoTime()
                return when (verb) {
                    "click" -> { val at = find(rest); press(at); "clicked $at" }
                    "double" -> { press(find(rest), times = 2); "ok" }
                    "rclick" -> { press(find(rest), right = true); "ok" }
                    "hover" -> { move(find(rest)); "ok" }
                    "at" -> { press(Offset(n[0], n[1])); "ok" }
                    "rat" -> { press(Offset(n[0], n[1]), right = true); "ok" }
                    "move" -> { move(Offset(n[0], n[1])); "ok" }
                    "scroll" -> { move(Offset(n[0], n[1])); val steps = kotlin.math.abs(n[2]).toInt().coerceAtLeast(1)
                        repeat(steps) { scene.sendPointerEvent(PointerEventType.Scroll, pointer, scrollDelta = Offset(0f, if (n[2] > 0) 1f else -1f)); run(30) }; run(300); "ok" }
                    "drag" -> { val a = Offset(n[0], n[1]); val b = Offset(n[2], n[3]); move(a)
                        scene.sendPointerEvent(PointerEventType.Press, a, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                        for (i in 1..12) { scene.sendPointerEvent(PointerEventType.Move, a + (b - a) * (i / 12f), buttons = PointerButtons(isPrimaryPressed = true)); run(16) }
                        scene.sendPointerEvent(PointerEventType.Release, b, buttons = PointerButtons(), button = PointerButton.Primary); pointer = b; run(60); "ok" }
                    "key" -> { key(rest); "ok" }
                    "type" -> { val field = nodes(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true && it.config.contains(SemanticsActions.SetText) } ?: error("no field has the focus")
                        for (i in 1..rest.length) { field.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString(rest.take(i))); run(45) }; "ok" }
                    "wait" -> { run(n[0].toLong()); "ok" }
                    "until", "gone" -> { val limit = n[0].toLong(); val wanted = Regex(rest.substringAfter(' '), RegexOption.IGNORE_CASE); var ok = false
                        while (!ok && System.nanoTime() - started < limit * 1_000_000) { run(40); ok = texts().any { wanted.containsMatchIn(it) } == (verb == "until") }
                        "${if (ok) "after" else "NOT within"} ${(System.nanoTime() - started) / 1_000_000} ms" }
                    "playing" -> { val limit = n[0].toLong(); val from = host.clock.value; var ok = false
                        while (!ok && System.nanoTime() - started < limit * 1_000_000) { run(20); val c = host.clock.value; ok = c.playing && (c.entryId != from.entryId || c.epoch != from.epoch || !from.playing) && c.positionAt(System.nanoTime()) > 0 }
                        "${if (ok) "sound after" else "NO SOUND within"} ${(System.nanoTime() - started) / 1_000_000} ms: ${host.snapshot.currentTrack.title}" }
                    "shot" -> { Snapshot.sendApplyNotifications(); val file = File(exchange, rest.substringBefore(' ') + ".png")
                        scene.render(System.nanoTime()).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }; file.name }
                    "back" -> { host.dispatch(DesktopCommand.NavigateBack); run(700); "ok" }
                    "home" -> { if (host.snapshot.playerOpen) host.dispatch(DesktopCommand.CloseFocusedPlayer); host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.valueOf(rest.ifEmpty { "Home" }))); run(900); "ok" }
                    "texts" -> nodes(scene).filter { seen(it.boundsInRoot) }.mapNotNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf(String::isNotBlank)?.let { "${place(node.boundsInRoot)} | ${it.replace('\n', ' ').take(140)}" } }.joinToString("\n")
                    "targets" -> nodes(scene).filter { it.config.contains(SemanticsActions.OnClick) && seen(it.boundsInRoot) }.joinToString("\n") { "${place(it.boundsInRoot)} | ${label(it).replace('\n', ' ')}" }
                    "state" -> { val s = host.snapshot; val c = host.clock.value
                        "route=${s.currentRoute} track='${s.currentTrack.title}' by '${s.currentTrack.artist}' id=${s.currentTrack.id} want=${s.playWhenReady} playing=${c.playing} at=${c.positionAt(System.nanoTime()) / 1000}s of ${s.currentTrack.durationMs / 1000}s queue=${s.queueEntries.size} notice='${s.notificationMessage}' player=${s.playerOpen} mode=${s.windowMode} account=${s.accountState}" }
                    "frames" -> { val sorted = frames.sorted(); val out = if (sorted.isEmpty()) "none" else "n=${sorted.size} median=%.0f p95=%.0f worst=%.0f over100=%d".format(sorted[sorted.size / 2], sorted[(sorted.size * 95 / 100).coerceAtMost(sorted.size - 1)], sorted.last(), sorted.count { it > 100 }); frames = mutableListOf(); out }
                    "volume" -> { host.dispatch(DesktopCommand.SetVolume(n[0])); "ok" }
                    "size" -> { width = n[0].toInt(); height = n[1].toInt(); scene.close(); scene = make(); run(1500); "ok" }
                    else -> error("unknown: $verb")
                }
            }
            println("LIVE_DRIVE ready"); var quit = false
            while (!quit) {
                val next = exchange.listFiles { f -> f.extension == "in" }?.minByOrNull { it.lastModified() }
                if (next == null) { run(50); continue }
                val out = StringBuilder()
                for (text in next.readLines().map(String::trim).filter(String::isNotEmpty)) {
                    if (text == "quit") { quit = true; break }
                    out.append("> ").append(text).append('\n').append(runCatching { line(text) }.getOrElse { "FAILED ${it.javaClass.simpleName}: ${it.message}" }).append('\n')
                }
                next.delete()
                File(exchange, next.nameWithoutExtension + ".part").also { it.writeText(out.toString()); it.renameTo(File(exchange, next.nameWithoutExtension + ".out")) }
            }
            scene.close()
        }
        host.close()
        kotlin.system.exitProcess(0)
    }
}
