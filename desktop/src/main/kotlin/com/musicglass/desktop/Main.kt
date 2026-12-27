@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.musicglass.desktop

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.compose.foundation.window.WindowDraggableArea
import java.awt.Dimension
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val SMOKE_TEST_EXIT_GRACE_MS = 1_000L

fun main(rawArgs: Array<String>) {
    // BOOT-07: the JVM's own start, so every start-up marker can say how far into the process it happened.
    val startMs = java.lang.management.ManagementFactory.getRuntimeMXBean().startTime
    StartupTrace.mark("main")
    val args=WindowsLaunchArguments.recover(rawArgs)
    if (args.contentEquals(arrayOf("--desktop-build-identity"))) {
        val version = DesktopBuildIdentity.version()
        println("RIFF_DESKTOP_IDENTITY ${version ?: "CONFIGURATION_ERROR"} UPDATES_DISABLED CONFIGURATION_ERROR")
        kotlin.system.exitProcess(if (version == null) 2 else 0)
    }
    // D6: the installer's last step. No window, no data folder: it only writes the class archive (PackagedClassArchive.kt).
    if (args.contentEquals(arrayOf(PackagedClassArchive.PREPARE_ARGUMENT))) {
        val loaded = PackagedClassArchive.configured()?.let { archive ->
            PackagedClassArchive.prepare(archive, again = {
                System.getProperty("jpackage.app-path")?.let { ProcessBuilder(it, PackagedClassArchive.PREPARE_ARGUMENT).inheritIO().start().waitFor() }
            })
        }
        System.err.println("RIFF_CDS prepared classes=${loaded ?: 0}")
        kotlin.system.exitProcess(0)
    }
    // Start-up audit (11 December 2026): an application class archive made for other jars, or by a process that exited
    // early, is removed so the next whole session writes a good one (packaged builds only; PackagedClassArchive.kt).
    PackagedClassArchive.configured()?.let { archive ->
        val outcome = PackagedClassArchive.check(archive)
        if (outcome != PackagedClassArchive.Outcome.Kept) System.err.println("RIFF_CDS ${outcome.name.lowercase()} ${archive.name}")
    }
    ScreenReaderBridge.configure()
    RecompositionLog.installIfRequested()
    startGraphicsPrewarm()
    val dataArgument=args.indexOf("--data-dir")
    if(dataArgument>=0)System.setProperty("riff.data.dir",java.io.File(args.getOrElse(dataArgument+1){error("Missing data directory")}).canonicalPath)
    val launchValues=args.filterIndexed { index,value -> (dataArgument<0 || (index!=dataArgument && index!=dataArgument+1)) && !value.startsWith("--") }
    val startsQuietly=com.musicglass.desktop.os.WindowsStartup.ARGUMENT in args
    // Task 11.1: the preview's data folder moves to the release channel's before anything opens it.
    if(System.getProperty("riff.data.dir")==null) {
        val local=System.getenv("LOCALAPPDATA");val home=System.getProperty("user.home")
        val legacy=DesktopPaths.legacyRoot(local,home)
        if(migrateDesktopData(legacy,DesktopPaths.defaultRoot(local,home))==DataMigration.KeptLegacy)
            System.setProperty("riff.data.dir",legacy.canonicalPath)
    }
    // BOOT-02: one background read of the two files cold start needs, overlapping the instance wait and the UI
    // toolkit's own initialisation, so neither file is read again on the UI thread.
    val bootstrapLoad = java.util.concurrent.CompletableFuture.supplyAsync { readDesktopBootstrap().also { StartupTrace.mark("bootstrap") } }
    // BOOT-12: the recorder is installed before the instance wait, so a wait that fails leaves a crash record behind.
    DesktopCrashRecorder.install(DesktopProcessRole.App)
    // T8.5 (G1=A1): bind Windows Media Foundation video decoder for Animated Covers (T5.2) & Theater Watch (T7.3).
    // Owner, 11 December 2026 (start-up time): loading the decoder's native library took the main thread 0.3-1 s before
    // the window opened; nothing reads the decoder until a cover or a video is shown, so it binds on its own thread.
    Thread({ runCatching { installWindowsVideoDecoder() } }, "RiffVideoDecoderInstall").apply { isDaemon = true; start() }
    // Profile (13 December 2026): pre-warm Skia's DirectWrite system font collection (1.1 s on first Paragraph.layout)
    // and parse the LivingBackdrop SkSL shader off the UI thread while Compose initializes.
    Thread({
        runCatching { LivingMeshShaderFactory.effect() }
        runCatching { PlayerCoverEdgeFadeShaderFactory.effect() }
        runCatching { prewarmTurntableRuntime() }
        runCatching {
            val mgr = org.jetbrains.skia.FontMgr.default
            org.jetbrains.skia.paragraph.FontCollection().use { fc ->
                fc.setDefaultFontManager(mgr)
                org.jetbrains.skia.paragraph.ParagraphStyle().use { ps ->
                    org.jetbrains.skia.paragraph.ParagraphBuilder(ps, fc).use { pb ->
                        pb.addText("Riff \u2022 \u2728 0123")
                        pb.build().use { it.layout(400f) }
                    }
                }
            }
        }
    }, "RiffFontAndShaderWarmup").apply { isDaemon = true; start() }
    val instance=try {
        SingleInstance.acquire(DesktopPaths.root,launchValues)
    } catch(error:Throwable) {
        // BOOT-07: a primary that stopped answering used to kill this launch with no record and no message.
        reportStartupInstanceFailure(error)
        return
    } ?: return
    StartupTrace.mark("instance")
    // Lag audit (11 December 2026): the host (its databases, the audio engine, the account runtime) is built on its own
    // thread from here, while the UI toolkit starts, instead of on the UI thread inside the first composition. Only the
    // primary instance builds one.
    val hostLoad = java.util.concurrent.CompletableFuture.supplyAsync({
        DesktopHost(replayPeaks = ReplayPeaks(), preloadedSettings = bootstrapLoad.join().settings).apply { useWindowsDefaultOutput() }
            .also { StartupTrace.mark("host") }
    }, { task -> Thread(task, "RiffHostStart").apply { isDaemon = true; start() } })
    try {
        application {
            remember { StartupTrace.mark("app"); UiThreadPriority.raiseCurrent() }
            val bootstrap = remember { bootstrapLoad.join() }
            val preloadedSettingsLoad = bootstrap.settings
            val host = remember {
                try { hostLoad.join() } catch (failed: java.util.concurrent.CompletionException) { throw failed.cause ?: failed }
                    .also { StartupTrace.mark("host-joined") }
            }
            val launchPrompts = remember { DesktopLaunchPrompts(DesktopPaths.root) }
            var releaseCards by remember { mutableStateOf(emptyList<ReleaseNotes>()) }
            var showLinksTip by remember { mutableStateOf(false) }
            var launchPromptsLoaded by remember { mutableStateOf(false) }
            var linksTipTaken by remember { mutableStateOf(false) }
            var historyChoiceLater by remember { mutableStateOf(false) }
            // Owner, 26 December 2026: looks for a newer Riff on the first start of a day, as the phone does.
            val updateChecker = remember { mutableStateOf<WindowsUpdateChecker?>(null) }
            val updateAnswers = remember { UpdatePromptStore(DesktopPaths.root) }
            val updatePages = remember { UpdatePromptPages() }
            LaunchedEffect(launchPrompts) {
                releaseCards = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        launchPrompts.takeReleaseCards(DesktopBuildIdentity.version(), desktopReleaseNotes())
                    }.getOrDefault(emptyList())
                }
                launchPromptsLoaded = true
            }
            // Lag audit Fix 6 (27 November 2026): HostSnapshot.encore is only read by acceptance checks (EncoreStage
            // observes host.observeEncore directly), so 1-second listening-history flushes must not recompose the window.
            val hostState = remember(host) {
                host.state.distinctUntilChanged { a, b -> a === b || a.copy(encore = b.encore) == b }.onEach { RecompositionLog.noteSnapshot(it) }
            }.collectAsState(host.snapshot)
            // D2 (23 December 2026): the window shows none of the pages' own content, so feeds, searches, downloads and scans
            // no longer rerun it. What is pressed reads the state of that moment ([DesktopHost.snapshot]).
            val hostSnapshot by remember { frameState(hostState) }
            // PLAN.md Task 3.2: the shell never reads the position; the composables that show time take this State.
            val playbackPosition=rememberPlaybackPosition(host.clock)
            // PLAN.md Task 3.3: built off the UI thread by the host, not on each recomposition.
            val desktopCatalog by host.catalog.collectAsState()
            LaunchedEffect(hostSnapshot.running) { if(!hostSnapshot.running) exitApplication() }
            // 24 December 2026: animations follow Windows, and a screen reader started after Riff is told about once.
            LaunchedEffect(host) {
                var told = !ScreenReaderBridge.missing; var animated = true
                while (true) {
                    val (now, reader) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ScreenReaderBridge.windowsAnimates() to (!told && ScreenReaderBridge.screenReaderRunning()) }
                    if (now != animated) { animated = now; host.dispatch(DesktopCommand.SystemMotionChanged(!now)) }
                    if (reader) { told = true; host.dispatch(DesktopCommand.OsCapabilityNotice("A screen reader is running. Restart Riff so it can read the app")) }
                    kotlinx.coroutines.delay(30_000) // motion: loop, asking Windows again, not an animation
                }
            }
            val windowStateManager = remember { DesktopWindowStateManager() }
            // BOOT-02: both values were read once, before the window, by the background bootstrap.
            val restoredState = bootstrap.windowState
            val initialSettings = (bootstrap.settings as? SettingsLoad.Loaded)?.settings
            val initialStartupLook = remember(initialSettings) {
                if (initialSettings != null) {
                    desktopStartupLook(initialSettings.iconStyle, initialSettings.accent, initialSettings.accentMode, initialSettings.customAccentColor)
                } else {
                    desktopStartupLook(hostSnapshot.iconStyle, hostSnapshot.accent, hostSnapshot.accentMode, hostSnapshot.customAccentColor)
                }
            }
            val smokeMode = remember(args) { "--smoke-test" in args }
            var showStartupOverlay by remember {
                mutableStateOf(
                    !smokeMode &&
                        restoredState.lastMode == WindowMode.Main &&
                        !(initialSettings?.reducedMotion ?: false),
                )
            }
            // Owner, 11 December 2026: on a cold launch the shell composes after the window's first frame, beneath the
            // startup overlay, which plays its wave once the shell is ready (DesktopStartupOverlay); shellLaidOut is its
            // first layout.
            var shellReady by remember { mutableStateOf(!showStartupOverlay) }
            var shellLaidOut by remember { mutableStateOf(false) }
            // Owner, 11 December 2026: while the startup wave plays the workspace is drawn from the state it had when
            // the wave began, so Home's feed or the account library arriving mid-wave cannot stall it.
            var shellStill by remember { mutableStateOf<HostSnapshot?>(null) }
            // Lag audit (11 December 2026): the library list is held with it, and the shell is not drawn at all while the
            // opaque overlay covers it during the wave (it has been drawn once before the wave, so nothing is cold).
            var catalogStill by remember { mutableStateOf<DesktopCatalog?>(null) }
            var shellUndrawn by remember { mutableStateOf(false) }
            remember { updateStartupCovering(showStartupOverlay) }
            // BOOT-07: the cold-start end marker is printed once, after the overlay has finished and the shell is laid out.
            var startupOverlayFinished by remember { mutableStateOf(!showStartupOverlay) }
            val shellReadyMarkerPrinted = remember { java.util.concurrent.atomic.AtomicBoolean() }
            LaunchedEffect(shellLaidOut, startupOverlayFinished) {
                if (shellLaidOut && startupOverlayFinished && shellReadyMarkerPrinted.compareAndSet(false, true)) {
                    StartupTrace.mark("shell-ready")
                    println(formatShellReadyMarker(System.currentTimeMillis(), startMs))
                    StartupTrace.printOnce()
                }
            }
            var startupPreviewLook by remember { mutableStateOf<DesktopStartupLook?>(null) }

            var savedMainWindowSize by remember {
                mutableStateOf(DpSize(restoredState.mainWidth.dp, restoredState.mainHeight.dp))
            }

            val initialPosition = remember {
                if (restoredState.mainX != null && restoredState.mainY != null) {
                    WindowPosition(restoredState.mainX.dp, restoredState.mainY.dp)
                } else WindowPosition.PlatformDefault
            }

            var savedMainWindowPosition by remember { mutableStateOf(initialPosition) }
            var savedMainWindowPlacement by remember { mutableStateOf(if(restoredState.isMaximized)WindowPlacement.Maximized else WindowPlacement.Floating) }
            var appliedWindowMode by remember { mutableStateOf<WindowMode?>(null) }
            // A9 (23 December 2026): changing between the window and the mini player fades out, resizes while nothing is
            // shown, and fades in; the content keeps the old layout until the window has its new size.
            val modeFade = remember { androidx.compose.animation.core.Animatable(1f) }
            // Audit F4: the mini-player's last place and each mini mode's last size, kept apart from the main window's.
            var miniGeometry by remember { mutableStateOf(restoredState) }

            val windowState = rememberWindowState(
                placement = if (restoredState.isMaximized) WindowPlacement.Maximized else WindowPlacement.Floating,
                position = initialPosition,
                size = DpSize(restoredState.mainWidth.dp, restoredState.mainHeight.dp),
                isMinimized = startsQuietly,
            )

            // Where the window goes back to when a picture leaves full screen (see setWindowFullScreen).
            val fullReturn = remember { java.util.concurrent.atomic.AtomicReference<WindowReturn?>(null) }
            // Owner, 12 December 2026 ("the top right controls ... are all visible during fullscreen"): while a picture
            // fills the screen the window's own strip (minimise, maximise, close, back, refresh) is not drawn.
            var windowFull by remember { mutableStateOf(false) }
            val stationOpen = remember { mutableStateOf(false) }
            // L8: the window's size and place while it is not maximised; a maximised window used to save its full-screen size as
            // the normal one.
            var floatingSize by remember { mutableStateOf(DpSize(restoredState.mainWidth.dp, restoredState.mainHeight.dp)) }
            var floatingPosition by remember { mutableStateOf(initialPosition) }
            val saveWindowState: () -> Unit = {
                val back = fullReturn.get()
                val mainShown = hostSnapshot.windowMode == WindowMode.Main
                val filled = mainShown && (back?.placement ?: windowState.placement) != WindowPlacement.Floating
                val size = if (filled) floatingSize else back?.size ?: windowState.size
                val pos = if (filled) floatingPosition else back?.position ?: if(hostSnapshot.windowMode==WindowMode.Main)windowState.position else savedMainWindowPosition
                val x = if (pos is WindowPosition.Absolute) pos.x.value else null
                val y = if (pos is WindowPosition.Absolute) pos.y.value else null
                val isMax = (back?.placement ?: if(hostSnapshot.windowMode==WindowMode.Main)windowState.placement else savedMainWindowPlacement) == WindowPlacement.Maximized
                val mini = if (hostSnapshot.windowMode != WindowMode.Main) {
                    val at = windowState.position as? WindowPosition.Absolute
                    miniGeometry.withMini(hostSnapshot.windowMode, at?.x?.value, at?.y?.value, size.width.value, size.height.value)
                } else miniGeometry
                windowStateManager.saveState(
                    mini.copy(
                        mainWidth = if (hostSnapshot.windowMode == WindowMode.Main) size.width.value else savedMainWindowSize.width.value,
                        mainHeight = if (hostSnapshot.windowMode == WindowMode.Main) size.height.value else savedMainWindowSize.height.value,
                        mainX = x,
                        mainY = y,
                        isMaximized = isMax,
                        isAlwaysOnTop = hostSnapshot.isAlwaysOnTop,
                        lastMode = hostSnapshot.windowMode,
                        sidebarWidthDp = hostSnapshot.sidebarWidthDp,
                        inspectorWidthDp = hostSnapshot.inspectorWidthDp
                    )
                )
            }

            LaunchedEffect(windowState) {
                snapshotFlow { listOf(windowState.placement, windowState.size, windowState.position, windowState.isMinimized) }.collect {
                    if (hostSnapshot.windowMode == WindowMode.Main && windowState.placement == WindowPlacement.Floating &&
                        !windowState.isMinimized && fullReturn.get() == null) {
                        floatingSize = windowState.size
                        floatingPosition = windowState.position
                    }
                }
            }
            // L9: kept shortly after each change, so a crash or a Windows shutdown does not lose the window's place.
            LaunchedEffect(windowState) {
                snapshotFlow { listOf(windowState.placement, windowState.size, windowState.position, hostSnapshot.windowMode,
                    hostSnapshot.isAlwaysOnTop, hostSnapshot.sidebarWidthDp, hostSnapshot.inspectorWidthDp) }
                    .drop(1).collectLatest { kotlinx.coroutines.delay(1_500); saveWindowState() } // motion: loop, a pause before saving, not an animation
            }

            val quit: () -> Unit = {
                saveWindowState()
                host.dispatch(DesktopCommand.Quit)
            }

            LaunchedEffect(Unit) {
                host.dispatch(DesktopCommand.SetSidebarWidth(restoredState.sidebarWidthDp))
                host.dispatch(DesktopCommand.SetInspectorWidth(restoredState.inspectorWidthDp))
                host.dispatch(DesktopCommand.SetAlwaysOnTop(restoredState.isAlwaysOnTop))
                if (restoredState.lastMode != WindowMode.Main) {
                    host.dispatch(DesktopCommand.SetWindowMode(restoredState.lastMode))
                }
            }

            var windowVisible by remember { mutableStateOf(true) }
            val canShowLaunchPrompt = launchPromptMayShow(windowVisible && !windowState.isMinimized, hostSnapshot.initialized,
                hostSnapshot.windowMode, startupLogo = showStartupOverlay)
            LaunchedEffect(launchPromptsLoaded, canShowLaunchPrompt, releaseCards.isEmpty()) {
                if (launchPromptsLoaded && canShowLaunchPrompt && releaseCards.isEmpty() && !linksTipTaken && !hostSnapshot.historyChoicePending) {
                    linksTipTaken = true
                    showLinksTip = runCatching { launchPrompts.takeLinksTip() }.getOrDefault(false)
                }
            }
            var trayMenuPoint by remember { mutableStateOf<java.awt.Point?>(null) }
            var restoreGeneration by remember { mutableIntStateOf(0) }
            val currentQuit by rememberUpdatedState(quit)
            val osCoordinator = remember {
                DesktopOSCoordinator(host::dispatch, host.state, host.clock, artwork=host.artworkRepository,
                    onRestoreRequested={ java.awt.EventQueue.invokeLater { windowVisible=true;restoreGeneration++;windowState.isMinimized=false;host.dispatch(DesktopCommand.ShowMain) } },
                    onQuitRequested={ java.awt.EventQueue.invokeLater { currentQuit() } },
                    onTrayMenuRequested={x,y->java.awt.EventQueue.invokeLater{trayMenuPoint=java.awt.Point(x,y)}},
                    deferOsHooks=true)
            }
            DisposableEffect(Unit) { onDispose { osCoordinator.close() } }
            // After the start-up logo, so neither the read nor the question slows the start. The hourly look sends nothing
            // unless a new day has begun or the last try had no connection.
            LaunchedEffect(host) {
                val checker = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    WindowsUpdateChecker(DesktopPaths.root, DesktopBuildIdentity.version(), com.musicglass.desktop.os.installedRiff() != null,
                        held = { host.snapshot.dataSaver && !WindowsNetworkCost.current().unmetered })
                }
                updateChecker.value = checker
                host.state.first { it.initialized }
                snapshotFlow { startupOverlayFinished }.first { it }
                while (true) {
                    checker.checkIfDue()
                    kotlinx.coroutines.delay(3_600_000) // motion: loop, waiting to look again, not an animation
                }
            }
            // Feature 45: written once the start is over; only the installed app has a program to point at.
            LaunchedEffect(host) {
                host.state.first { it.initialized }
                kotlinx.coroutines.delay(8_000) // motion: loop
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.musicglass.desktop.os.installedRiff()?.let { exe ->
                        com.musicglass.desktop.os.WindowsJumpList.show(exe)
                        if (host.snapshot.startWithWindows) com.musicglass.desktop.os.WindowsStartup.keep(exe)
                    }
                }
            }
            LaunchedEffect(host) {
                host.state.first { it.initialized }
                StartupTrace.mark("initialized")
                fun acceptLaunch(values:List<String>) {
                    values.forEach { value -> val task=com.musicglass.desktop.os.JumpTask.of(value);if(task!=null)host.dispatch(task.command) else if(parseYouTubeLink(value)!=null)host.dispatch(DesktopCommand.OpenYouTubeLink(value)) else host.dispatch(desktopDroppedFile(java.io.File(value))) }
                }
                acceptLaunch(launchValues)
                instance.incoming.collect { values ->
                    acceptLaunch(values)
                    if(values.isEmpty()||values.any{com.musicglass.desktop.os.JumpTask.of(it)?.opensWindow!=false}){windowVisible=true;restoreGeneration++;windowState.isMinimized=false;host.dispatch(DesktopCommand.ShowMain)}
                }
            }

            trayMenuPoint?.let{point->
                RiffTrayWindow(host,hostSnapshot,point,{trayMenuPoint=null},
                    onOpen={trayMenuPoint=null;windowVisible=true;restoreGeneration++;windowState.isMinimized=false;host.dispatch(DesktopCommand.ShowMain)},
                    onMini={trayMenuPoint=null;windowVisible=true;restoreGeneration++;windowState.isMinimized=false;host.dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact))},
                    onQuit={trayMenuPoint=null;currentQuit()})
            }

            val requestClose:()->Unit={
                if(shouldHideOnClose(hostSnapshot.closeToTray,osCoordinator.tray)){saveWindowState();windowVisible=false}else quit()
            }
            val windowKeyHandler=remember{java.util.concurrent.atomic.AtomicReference<(KeyEvent)->Boolean>({false})}
            val iconDesign = IconDesign.of(hostSnapshot.iconStyle)
            val iconPreset = resolvedDesktopIconPreset(hostSnapshot.accent, hostSnapshot.accentMode, hostSnapshot.customAccentColor)
            // BOOT-04: a 32 px painter is enough for the first frame (the window's titlebar and taskbar); the
            // multi-resolution 256 px set follows on a background thread once the window exists.
            val windowIcon = remember(iconDesign, iconPreset) { AppIcon.painter(iconDesign, iconPreset, 32) }
            Window(
                onCloseRequest = requestClose,
                visible = windowVisible,
                // Asked before anything else in the window, pop-ups included, so one Escape closes one thing.
                onPreviewKeyEvent = {it.type==KeyEventType.KeyDown&&it.key==Key.Escape&&EscapeLayers.closeTop()},
                onKeyEvent = {windowKeyHandler.get().invoke(it)},
                state = windowState,
                title = DesktopBuildIdentity.displayName,
                icon = windowIcon,
                alwaysOnTop = hostSnapshot.isAlwaysOnTop,
                undecorated = true
            ) {
                val isWindowsOs = remember { System.getProperty("os.name").startsWith("Windows") }
                // ComposeWindow's built-in UndecoratedWindowResizer paints 8dp resize cursor strips around all edges
                // even when maximized, bypassing WindowsChrome's WM_NCHITTEST. Zero it out on Windows (where
                // WindowsChrome owns native floating resize) and whenever maximized on any OS.
                SideEffect {
                    window.undecoratedResizerThickness = undecoratedResizerThicknessFor(
                        isWindows = isWindowsOs,
                        maximized = windowState.placement == WindowPlacement.Maximized,
                    )
                }
                val windowIconHandles = remember { WindowsWindowIconHandles() }
                DisposableEffect(window) { onDispose { windowIconHandles.close() } }
                LaunchedEffect(iconDesign, iconPreset) {
                    val images = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        AppIcon.windowImages(iconDesign, iconPreset)
                    }
                    // Owner, 11 December 2026: Windows scales each of these on the UI thread (0.1-0.2 s), so the larger
                    // set waits until the startup animation is over.
                    snapshotFlow { startupOverlayFinished }.first { it }
                    withFrameNanos { }
                    window.iconImages = images
                    if (isWindowsOs) {
                        val loadedHandles = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching {
                                val icoFile = WindowsShortcutIconSync.syncIcon(iconDesign, iconPreset)
                                windowIconHandles.loadFromDisk(icoFile)
                            }.getOrNull()
                        }
                        if (loadedHandles != null) {
                            windowIconHandles.applyLoaded(window, loadedHandles)
                        }
                    }
                }
                // BOOT-04: the tray (a JAXP parse, a 32 px raster and TrayIcon) and the global shortcuts are set up
                // once the first frame is on screen, never in the composition that prepares it.
                // ST1: on a cold launch they wait until the startup animation has finished, not to stall its frames.
                LaunchedEffect(Unit) { withFrameNanos { }; StartupTrace.mark("window-frame"); UiThreadPriority.raiseRenderThreads(); snapshotFlow { startupOverlayFinished }.first { it }; withFrameNanos { }; osCoordinator.startDeferredOsHooks() }
                // Start-up timeline: trigger Home's feed load as soon as the host initializes (while the startup wave
                // plays), then immediately kick off non-blocking IO prefetches for Podcasts, Radio, Library & Explore
                // so secondary sidebar tabs prebuild with real content before the first click.
                LaunchedEffect(host) {
                    val ready = host.state.first { it.initialized }
                    if (ready.currentRoute == WorkspaceRoute.Home && ready.homeFeed == com.musicglass.data.PageState.Empty) {
                        host.dispatch(DesktopCommand.LoadHome())
                    }
                    val settled = host.state.first { it.homeFeed !is com.musicglass.data.PageState.Loading && it.homeFeed != com.musicglass.data.PageState.Empty }
                    StartupTrace.mark("home-feed")
                    if (settled.running) {
                        if (settled.podcastFeed == com.musicglass.data.PageState.Empty) {
                            host.dispatch(DesktopCommand.LoadPublicFeed(true, settled.podcastGenre))
                        }
                        if (settled.radioFeed == com.musicglass.data.PageState.Empty) {
                            host.dispatch(DesktopCommand.LoadPublicFeed(false, settled.radioCategory))
                        }
                        if ((settled.accountState is AccountState.SignedIn || settled.accountState is AccountState.Expired) && settled.accountLibrary.pages.isEmpty()) {
                            host.dispatch(DesktopCommand.LoadAccountLibrary)
                        }
                        if (settled.exploreMoods.isEmpty() && settled.exploreNewReleases.isEmpty()) {
                            host.dispatch(DesktopCommand.LoadExplore)
                        }
                    }
                }
                LaunchedEffect(restoreGeneration) {
                    if(restoreGeneration>0) {withFrameNanos { };window.toFront();window.requestFocus()}
                }
                LaunchedEffect(hostSnapshot.windowMode) {
                    val mode=hostSnapshot.windowMode
                    val leaving=appliedWindowMode
                    val modeMotion=MotionPolicy(hostSnapshot.reducedMotion,1f)
                    if(leaving!=null&&leaving!=mode&&!modeMotion.reduced)fadeMode(modeFade,0f,GlassMotion.leaving(GlassMotion.pressMs,modeMotion))
                    if(leaving!=null&&leaving!=WindowMode.Main&&leaving!=mode){
                        val at=windowState.position as? WindowPosition.Absolute
                        miniGeometry=miniGeometry.withMini(leaving,at?.x?.value,at?.y?.value,windowState.size.width.value,windowState.size.height.value)
                    }
                    if(appliedWindowMode==WindowMode.Main && mode!=WindowMode.Main){
                        // A maximised window goes back to maximised, so what is kept is its size and place when it is not:
                        // kept at full-screen size it came back floating, a few pixels off the screen.
                        val filled=windowState.placement!=WindowPlacement.Floating
                        savedMainWindowSize=if(filled)floatingSize else windowState.size
                        savedMainWindowPosition=if(filled)floatingPosition else windowState.position
                        savedMainWindowPlacement=windowState.placement
                    }
                    val minimum=when(mode){
                        WindowMode.Main->Dimension(800,600)
                        WindowMode.MiniCompact->Dimension(360,160)
                        WindowMode.MiniExpanded->Dimension(360,460)
                    }
                    if(mode==WindowMode.Main){
                        windowState.size=savedMainWindowSize
                        if(leaving!=null&&leaving!=WindowMode.Main){
                            // Growing the AWT minimum first exposes an intermediate minimum-size frame.
                            // Resize the floating peer directly to the saved bounds before raising its minimum.
                            window.setSize(savedMainWindowSize.width.value.roundToInt().coerceAtLeast(minimum.width),
                                savedMainWindowSize.height.value.roundToInt().coerceAtLeast(minimum.height))
                        }
                        window.minimumSize=minimum
                        windowState.position=savedMainWindowPosition
                        // The floating bounds arrive first; set together with them, Windows kept the window floating.
                        if(savedMainWindowPlacement!=WindowPlacement.Floating){withFrameNanos { };withFrameNanos { }}
                        windowState.placement=savedMainWindowPlacement
                    }else{
                        // Clear the old main minimum before requesting the smaller floating frame.
                        window.minimumSize=minimum
                        windowState.placement=WindowPlacement.Floating
                        withFrameNanos { }
                        val (miniWidth,miniHeight)=miniSizeFor(miniGeometry,mode)!!
                        // Coming from the main window, the mini-player returns to where it was last left, kept on screen.
                        // Audit W15 (22 November 2026): its size is kept on screen too; it used to keep only the position.
                        val miniX=miniGeometry.miniX;val miniY=miniGeometry.miniY
                        // Before 28 December 2026 it first opened at 0, 0 and that was saved: a place nobody chose.
                        val placed=miniX!=null&&miniY!=null&&!(miniX==0f&&miniY==0f)
                        if((leaving==WindowMode.Main||leaving==null)&&placed&&miniX!=null&&miniY!=null){
                            val place=windowStateManager.clampToScreenWorkArea(miniX.toInt(),miniY.toInt(),miniWidth.toInt(),miniHeight.toInt())
                            windowState.size=DpSize(place.width.dp,place.height.dp)
                            windowState.position=WindowPosition(place.x.dp,place.y.dp)
                        }else{
                            // Never moved yet: the lower right corner of its screen, not on top of whatever is at the upper left.
                            windowState.size=DpSize(miniWidth.dp,miniHeight.dp)
                            window.graphicsConfiguration?.let{screen->
                                val all=screen.bounds;val edge=java.awt.Toolkit.getDefaultToolkit().getScreenInsets(screen)
                                val (x,y)=miniStartPlace(all,edge,miniWidth.toInt(),miniHeight.toInt())
                                windowState.position=WindowPosition(x.dp,y.dp)
                            }
                        }
                    }
                    appliedWindowMode=mode
                    if(modeFade.value<1f)fadeMode(modeFade,1f,GlassMotion.timed(GlassMotion.selectionMs,modeMotion))
                }

                DisposableEffect(window, host) {
                    val listener = object : java.awt.event.WindowAdapter() {
                        override fun windowGainedFocus(event: java.awt.event.WindowEvent) {
                            host.checkMusicSessionOnReturn()
                            host.refreshHomeOnReturn()
                        }
                    }
                    window.addWindowFocusListener(listener)
                    onDispose { window.removeWindowFocusListener(listener) }
                }

                // Native Win32 custom chrome integration
                val captionBounds = remember { java.util.concurrent.atomic.AtomicReference(java.awt.Rectangle()) }
                val maximizeBounds = remember { java.util.concurrent.atomic.AtomicReference(java.awt.Rectangle()) }
                val controlsBounds = remember { java.util.concurrent.atomic.AtomicReference(java.awt.Rectangle()) }
                var nativeChrome by remember { mutableStateOf<WindowsChrome?>(null) }

                val taskbarButtons = remember { java.util.concurrent.atomic.AtomicReference<com.musicglass.desktop.os.WindowsTaskbarButtons?>(null) }
                LaunchedEffect(host, nativeChrome) {
                    if (nativeChrome != null) host.state.map { com.musicglass.desktop.os.taskbarState(it) }.distinctUntilChanged().collect { taskbarButtons.get()?.show(it) }
                }
                DisposableEffect(window) {
                    // Cover areas the native window exposes before Compose paints its next resized frame.
                    window.background = java.awt.Color.BLACK
                    window.contentPane.background = java.awt.Color.BLACK
                    var disposed = false
                    var chrome: WindowsChrome? = null
                    val taskbar = taskbarButtons
                    javax.swing.SwingUtilities.invokeLater {
                        if (!disposed && window.isDisplayable && System.getProperty("os.name").startsWith("Windows")) {
                            chrome = WindowsChrome(window,osCoordinator::onAppCommand,onMaximizeClick={
                                windowState.placement = if (windowState.placement == WindowPlacement.Maximized) WindowPlacement.Floating else WindowPlacement.Maximized
                            },onMessage={message,wide->taskbar.get()?.handle(message,wide)==true}).also {
                                // Feature 32: under Riff's small picture on the taskbar.
                                taskbar.set(com.musicglass.desktop.os.WindowsTaskbarButtons(com.sun.jna.Native.getWindowPointer(window)) { button -> when (button) {
                                    com.musicglass.desktop.os.TaskbarButton.Previous -> host.dispatch(DesktopCommand.PreviousTrack)
                                    com.musicglass.desktop.os.TaskbarButton.Play -> host.dispatch(DesktopCommand.TogglePlayPause)
                                    com.musicglass.desktop.os.TaskbarButton.Next -> host.dispatch(DesktopCommand.NextTrack)
                                    com.musicglass.desktop.os.TaskbarButton.Like -> ShortcutRegistry.execute("save", host.state.value, 0L, host::dispatch)
                                } })
                                it.maximizeBounds = maximizeBounds.get()
                                it.captionBounds = captionBounds.get()
                                it.controlsBounds = controlsBounds.get()
                                it.isMaximizedHint = windowState.placement == WindowPlacement.Maximized
                            }
                            nativeChrome = chrome
                            StartupTrace.mark("chrome")
                            osCoordinator.bind(com.sun.jna.Pointer.nativeValue(com.sun.jna.Native.getWindowPointer(window)))
                        }
                    }
                    onDispose { disposed = true; chrome?.close(); taskbar.getAndSet(null)?.close(); nativeChrome = null }
                }
                // A picture's full screen: the window fills the screen, and returns to where it was.
                // Owner's bug round, 10 December 2026 (MI1): WindowPlacement.Fullscreen is AWT's exclusive full screen
                // on Windows, which minimises the window whenever it loses focus and fills the screen again when it gets
                // focus back, so Riff flipped between minimised and covering the taskbar. Full screen is now an ordinary
                // borderless window the size of its monitor.
                val setWindowFullScreen: (Boolean) -> Unit = remember(windowState) { { on ->
                    windowFull = on
                    if (on) {
                        if (fullReturn.get() == null) {
                            fullReturn.set(WindowReturn(windowState.placement, windowState.position, windowState.size))
                            val (at, size) = screenFill(window.graphicsConfiguration.bounds)
                            windowState.placement = WindowPlacement.Floating
                            windowState.position = at
                            windowState.size = size
                        }
                    } else fullReturn.getAndSet(null)?.let { back ->
                        windowState.position = back.position
                        windowState.size = back.size
                        windowState.placement = back.placement
                    }
                } }
                LaunchedEffect(nativeChrome, windowState.placement) {
                    nativeChrome?.isMaximizedHint = windowState.placement == WindowPlacement.Maximized
                }

                // Audit F2: leaving the main window drops the title bar's native regions; the title bar reports them
                // again when it returns.
                LaunchedEffect(hostSnapshot.windowMode, nativeChrome) {
                    val (caption, maximize) = chromeRegionsFor(hostSnapshot.windowMode, captionBounds.get(), maximizeBounds.get())
                    val controls = if (hostSnapshot.windowMode == WindowMode.Main) controlsBounds.get() else java.awt.Rectangle()
                    captionBounds.set(caption); maximizeBounds.set(maximize); controlsBounds.set(controls)
                    nativeChrome?.captionBounds = caption; nativeChrome?.maximizeBounds = maximize; nativeChrome?.controlsBounds = controls
                }

                // Automated Smoke Test Diagnostic
                LaunchedEffect(Unit) {
                    if ("--smoke-test" in args) {
                        val chrome = if (System.getProperty("os.name").startsWith("Windows")) {
                            kotlinx.coroutines.withTimeout(10_000) { snapshotFlow { nativeChrome }.filterNotNull().first() }
                        } else null
                        withFrameNanos { }
                        if (chrome != null) {
                            check(chrome.verifyInstalled()) { "Native frame hook/style did not survive AWT initialization" }
                        }
                        println(formatFirstComposeFrameMarker(System.currentTimeMillis(), startMs,
                            window.graphicsConfiguration.defaultTransform.scaleX.toFloat(),
                            Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()))
                        StartupTrace.printOnce()
                        kotlinx.coroutines.delay(SMOKE_TEST_EXIT_GRACE_MS)
                        quit()
                    }
                }

                LaunchedEffect(nativeChrome) { withFrameNanos { }; nativeChrome?.refreshChildren() }
                LaunchedEffect(nativeChrome, hostSnapshot.windowMode) {
                    nativeChrome?.setRounded(hostSnapshot.windowMode == WindowMode.Main)
                }

                // Playback clock is authoritatively driven by DesktopAudioBridge and DesktopDualDeckMixer,
                // completely decoupled from the Compose UI frame loop.

                val searchFocusRequester = remember { FocusRequester() }
                var searchFocusGeneration by remember { mutableIntStateOf(0) }
                val typing=remember {TypingState()}
                val lyricsFind=remember {LyricsFindRequests()}
                val topBarTone=remember {TopBarTone()}
                var showShortcuts by remember {mutableStateOf(false)}
                var showCommands by remember {mutableStateOf(false)}
                val updateScope=rememberCoroutineScope()
                var lastAudibleVolume by remember {mutableFloatStateOf(.8f)}
                SideEffect {windowKeyHandler.set {event->
                    val shortcut=ShortcutRegistry.match(event,typing.active)
                    if(shortcut==null)false else if(shortcut.id=="help"&&showShortcuts){showShortcuts=false;true}
                    else if(shortcut.id=="escape"&&showShortcuts){showShortcuts=false;true}
                    else if((shortcut.id=="escape"||shortcut.id=="commands")&&showCommands){showCommands=false;true}
                    else if(shortcut.id=="search"&&!showCommands&&!showShortcuts&&lyricsFind.ask())true
                    else if(shortcut.id=="mute") {
                        val activeVolume = host.snapshot.remotePhoneOutput()?.now?.volume?.takeIf { it >= 0f } ?: host.snapshot.volume
                        if(activeVolume>0f){lastAudibleVolume=activeVolume;host.dispatch(DesktopCommand.SetVolume(0f))}
                        else host.dispatch(DesktopCommand.SetVolume(lastAudibleVolume))
                        true
                    }else ShortcutRegistry.execute(shortcut.id,host.snapshot,host.clock.value.positionAt(System.nanoTime()),host::dispatch,
                        onSearch={host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search));searchFocusGeneration++},
                        onCommands={if(host.snapshot.windowMode==WindowMode.Main)showCommands=true else {host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search));searchFocusGeneration++}},
                        onQuit=quit,onHelp={showShortcuts=true},onOpen={java.awt.EventQueue.invokeLater {
                            val picker=java.awt.FileDialog(window,"Import audio",java.awt.FileDialog.LOAD)
                            try {picker.isMultipleMode=true;picker.isVisible=true;picker.files.forEach {host.dispatch(desktopDroppedFile(it))}}finally {picker.dispose()}
                        }})
                }}



                DisposableEffect(window) {
                    val dropTarget = object : java.awt.dnd.DropTarget() {
                        @Synchronized
                        override fun drop(evt: java.awt.dnd.DropTargetDropEvent) {
                            try {
                                evt.acceptDrop(java.awt.dnd.DnDConstants.ACTION_COPY)
                                val transferable = evt.transferable
                                if (transferable.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor)) {
                                    @Suppress("UNCHECKED_CAST")
                                    val files = transferable.getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor) as? List<java.io.File>
                                    files?.forEach { file ->
                                        host.dispatch(desktopDroppedFile(file,host.snapshot.blend.phase!=BlendPhase.Idle))
                                    }
                                }
                                if (!transferable.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor)) {
                                    // 24 December 2026 (problem 50): a dragged YouTube link opened Blend with an error.
                                    val link=droppedLink(transferable)
                                    val image=if(link==null)blendTransferImage(transferable)else null
                                    host.dispatch(if(link!=null)DesktopCommand.OpenYouTubeLink(link)else DesktopCommand.Blend(if(image==null)BlendAction.ImageProblem else BlendAction.Read(image)))
                                }
                                evt.dropComplete(true)
                            } catch (_: Exception) {
                                evt.dropComplete(false)
                            }
                        }
                    }
                    window.dropTarget = dropTarget
                    onDispose {
                        window.dropTarget = null
                    }
                }

                // D1 (23 December 2026): the workspace asks only whether the window is narrow and how wide its column may be, so a
                // new layout is handed down when one of those changes and not for every step of a resize.
                val constraints by remember {
                    derivedStateOf(object : SnapshotMutationPolicy<WorkspaceConstraints> {
                        override fun equivalent(a: WorkspaceConstraints, b: WorkspaceConstraints) =
                            WorkspaceLayoutCalculator.narrowWindow(a.windowWidth) == WorkspaceLayoutCalculator.narrowWindow(b.windowWidth) &&
                                a.mainContentMaxWidth == b.mainContentMaxWidth
                    }) {
                        WorkspaceLayoutCalculator.calculate(
                            windowWidth = windowState.size.width,
                            windowHeight = windowState.size.height,
                            desiredInspectorTab = hostSnapshot.inspectorTab,
                            userSidebarWidth = hostSnapshot.sidebarWidthDp.dp,
                            userInspectorWidth = hostSnapshot.inspectorWidthDp.dp
                        )
                    }
                }


                // Owner, 10 December 2026: play counts on every song row, from one lookup for the whole window.
    val playCounts = remember { PlayCounts(dataSaver = { host.snapshot.dataSaver }) }
    DisposableEffect(playCounts) { onDispose { playCounts.close() } }
    val pageWarmUp = remember { PageWarmUp() }
    // Profile (13 December 2026): off-screen software ImageComposeScene warmup burned 27 s holding JarFile and
    // Compose's global Snapshot lock while compiling zero Direct3D12 shaders. Feeds are now prefetched directly in
    // Main's startup hook above, RiffPlayerGhost warms real Direct3D12 shaders behind the opaque shell wall, and
    // AppCDS (riff-app.jsa) handles fast classloading in the MSI without UI-thread lock contention.
                val lyricsRefreshRate by remember{derivedStateOf{windowState.position;window.graphicsConfiguration?.device?.displayMode?.refreshRate?.toFloat()?.takeIf{it>0}?:60f}}
                val windowActive = windowVisible && !windowState.isMinimized
                // Cap Skia's D3D12 GPU resource cache while active and purge unlocked GPU textures when minimized/hidden
                // to tray, restoring immediately on return; Intel cards are not purged (see skiaGpuCacheBytes).
                LaunchedEffect(shellLaidOut, windowActive) {
                    if (!shellLaidOut) return@LaunchedEffect
                    if (windowActive) {
                        applySkiaGpuCacheLimit(window, skiaGpuCacheBytes(true, skiaRenderInfo(window)))
                    } else {
                        kotlinx.coroutines.delay(RiffMotionTokens.minimizeGpuTrimDelayMs)
                        applySkiaGpuCacheLimit(window, skiaGpuCacheBytes(false, skiaRenderInfo(window)), flush = true)
                    }
                }
                CompositionLocalProvider(LocalArtworkRepository provides host.artworkRepository) {
                val resolvedTrackArtworkColor by rememberArtworkColour(hostSnapshot.currentTrack)
                val liveAccent = resolvedDesktopAccent(
                    accent = hostSnapshot.accent,
                    accentTint = hostSnapshot.accentTint,
                    accentMode = hostSnapshot.accentMode,
                    customAccentColor = hostSnapshot.customAccentColor,
                    artworkColor = hostSnapshot.currentTrack.takeIf { it.id.isNotBlank() }?.let { resolvedTrackArtworkColor },
                )
                CompositionLocalProvider(
                    LocalLyricsVisible provides windowActive,
                    LocalWindowVisible provides windowActive,
                    LocalUiRefreshRate provides lyricsRefreshRate,
                    LocalTypingState provides typing,
                    LocalLyricsFind provides lyricsFind,
                    LocalDesktopHost provides host,
                    LocalDesktopWindow provides window,
                    LocalWindowFullScreen provides setWindowFullScreen,
                    LocalStationOpen provides stationOpen,
                    LocalPlayCounts provides playCounts,
                    LocalPageWarmUp provides pageWarmUp,
                    LocalUpdateChecker provides updateChecker,
                    LocalDesktopCatalog provides (catalogStill ?: desktopCatalog),
                    LocalGlassStyle provides desktopGlassStyle(hostSnapshot.glassQuality),
                    LocalAccent provides liveAccent,
                    LocalTopBarTone provides topBarTone,
                    // Lag audit (11 December 2026): one callback for the window's life, reading the state when it is
                    // pressed. A new lambda for every state change replaced this static local each time, which
                    // recomposed the whole window on every change, mid-wave included.
                    LocalStartupPreview provides remember(host) { {
                        val live = host.snapshot
                        startupPreviewLook = desktopStartupLook(live.iconStyle, live.accent, live.accentMode, live.customAccentColor)
                        showStartupOverlay = true
                    } },
                ) {
                    RiffTheme(hostSnapshot.reducedMotion || windowState.isMinimized) {
                    val overhang by remember { derivedStateOf(structuralEqualityPolicy()) {
                        windowState.size; windowState.position
                        maximizedOverhang(window, windowState.placement == WindowPlacement.Maximized)
                    } }
                    CompositionLocalProvider(LocalSurfaceTint provides rememberSurfaceTint(resolvedTrackArtworkColor)) {
                    Box(Modifier.fillMaxSize().background(RiffStartup.backdrop)) {
                    // Owner, 11 December 2026 (start-up wave and time): on a cold launch the startup overlay is first the
                    // window's only content, so the window shows sooner and the wave plays on an idle UI thread; the shell
                    // composes beneath the finished logo (shellReady) and is drawn before the dissolve.
                    if (shellReady) {
                    val shellState = (shellStill ?: hostSnapshot).inMode(appliedWindowMode)
                    // State split step 1: the workspace is given the state itself and reads its own slices of it.
                    val shellHostState = remember { derivedStateOf(referentialEqualityPolicy()) { (shellStill ?: hostState.value).inMode(appliedWindowMode) } }
                    // Owner's Wi-Fi window drag: one callback for the window's life (a new lambda every recomposition
                    // replaced this static local and recomposed everything beneath it; lag audit, 11 December 2026).
                    val dragArea: @Composable (Modifier) -> Unit = remember { { m -> WindowDraggableArea(m) { Box(Modifier.fillMaxSize()) } } }
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = modeFade.value }.drawWithContent { if (!shellUndrawn) drawContent() }) {
                    LeavingPartsHost {
                    RiffShellSurface({shellState.currentTrack},shellState.glassQuality,
                        rememberLivingGlow(shellState.currentTrack,shellState.homeMood?.title,
                            rememberPausedFor(shellState.playWhenReady),shellState.glassQuality),
                        ShellBackground.of(shellState.shellBackground),
                        under = {
                            RiffPlayerGhost(shellState, playbackPosition, host::dispatch, Modifier.padding(overhang))
                            RiffPageShaderPrimer(shellState, Modifier.padding(overhang))
                            PageWarmUpDraw(pageWarmUp, Modifier.padding(overhang))
                        }) {
                    Box(Modifier.fillMaxSize().padding(overhang).onGloballyPositioned { if (!shellLaidOut) StartupTrace.mark("shell-composed"); shellLaidOut = true }) {
                        val fullPlayerBackdrop = rememberRiffBackdrop()
                        // Tie titlebar/backdrop mode directly to playerOpen so Main never recomposes or swaps
                        // LocalRiffBackdrop mid-flight during the Full Player open/close animation.
                        val playerOverlayActive = shellState.windowMode == WindowMode.Main && shellState.playerOpen
                        // R4.5: the workspace fills the window from its top edge; the bar and its gradient float over it.
                        // R4.8: the full player is an overlay inside this host, below the gradient and the caption buttons.
                        CompositionLocalProvider(LocalWindowDragArea provides dragArea) {
                        // State split (11 December 2026): the workspace is one lambda for as long as its inputs last. Written
                        // inline here, in a scope that reads the whole snapshot, it was a new lambda on every state change,
                        // and the workspace with every kept page beneath it was rebuilt each time (about 20 times a second
                        // while the library synced after start).
                        val workspace: @Composable () -> Unit = remember(host, shellHostState, playbackPosition, constraints, searchFocusRequester) { {
                            Column(Modifier.fillMaxSize()) {
                                // PLAN.md Task 3.4: the workspace is its own composable, so offscreen tests can compose it without a window.
                                DesktopWorkspace(host, shellHostState, playbackPosition, constraints, searchFocusRequester, searchFocusGeneration)
                            }
                        } }
                        RiffPlayerHost(shellState, playbackPosition, host::dispatch, overlayBackdrop = fullPlayerBackdrop, content = workspace)
                        }
                        val activeBackdrop = if (playerOverlayActive) {
                            fullPlayerBackdrop
                        } else {
                            LocalRiffBackdrop.current
                        }
                        CompositionLocalProvider(
                            LocalRiffBackdrop provides activeBackdrop,
                            LocalPageBackdrop provides activeBackdrop,
                        ) {
                        // Redesign v2 (G2): transparent 32 dp strip with window controls only (main window).
                        if (shellState.windowMode == WindowMode.Main && windowFull) {
                            // Nothing of the strip answers the mouse while it is not drawn.
                            DisposableEffect(Unit) {
                                listOf(captionBounds, maximizeBounds, controlsBounds).forEach { it.set(java.awt.Rectangle()) }
                                nativeChrome?.let { it.captionBounds = java.awt.Rectangle(); it.maximizeBounds = java.awt.Rectangle(); it.controlsBounds = java.awt.Rectangle() }
                                onDispose { }
                            }
                        }
                        if (shellState.windowMode == WindowMode.Main && !windowFull) {
                        TitleBar(
                            TitleBarState(
                                mini = false,
                                maximized = windowState.placement == WindowPlacement.Maximized,
                            ),
                            onCaption = { action -> when (action) {
                                CaptionAction.RestoreMain -> host.dispatch(DesktopCommand.ShowMain)
                                CaptionAction.Minimize -> windowState.isMinimized = true
                                CaptionAction.Maximize -> windowState.placement = if (windowState.placement == WindowPlacement.Maximized) WindowPlacement.Floating else WindowPlacement.Maximized
                                CaptionAction.Close -> requestClose()
                                CaptionAction.Back -> host.dispatch(DesktopCommand.NavigateBack)
                                CaptionAction.Forward -> host.dispatch(DesktopCommand.NavigateForward)
                                CaptionAction.Refresh -> host.dispatch(DesktopCommand.RefreshPage)
                                CaptionAction.Home -> host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home))
                            } },
                            onCaptionBounds = { rect -> captionBounds.set(rect); nativeChrome?.captionBounds = rect },
                            onMaximizeBounds = { rect -> maximizeBounds.set(rect); nativeChrome?.maximizeBounds = rect },
                            onControlsBounds = { rect -> controlsBounds.set(rect); nativeChrome?.controlsBounds = rect },
                            dragArea = { modifier, content -> WindowDraggableArea(modifier, content) },
                        )
                        }
                        RiffShortcutHelp(expanded = showShortcuts) { showShortcuts = false }
                        if (showCommands) CommandBox(host.snapshot, host::quickSongs, host::quickOnline, host::dispatch) { showCommands = false }
                        if (canShowLaunchPrompt && (releaseCards.isNotEmpty() || showLinksTip)) {
                            LaunchPrompt(releaseCards) {
                                if (releaseCards.isNotEmpty()) {
                                    releaseCards = emptyList()
                                } else {
                                    runCatching { launchPrompts.dismissLinksTip() }
                                    showLinksTip = false
                                }
                            }
                        } else if (canShowLaunchPrompt && launchPromptsLoaded && hostSnapshot.historyChoicePending && !historyChoiceLater) {
                            HistoryChoicePrompt({ days -> host.dispatch(DesktopCommand.SetHistoryPrivacy(hostSnapshot.historyPrivacy.copy(retentionDays = days))) }) { historyChoiceLater = true }
                        }
                        UpdatePromptHost(
                            notice = updateChecker.value?.available,
                            homeInFront = canShowLaunchPrompt && launchPromptsLoaded && updatePages.mayShowOn(hostSnapshot.currentRoute),
                            obstruction = when {
                                releaseCards.isNotEmpty() || showLinksTip || (hostSnapshot.historyChoicePending && !historyChoiceLater) -> HomeObstruction.LaunchPrompt
                                hostSnapshot.playerOpen || windowFull -> HomeObstruction.Player
                                showShortcuts || showCommands || RiffPopupRegistry.open -> HomeObstruction.Menu
                                else -> HomeObstruction.None
                            },
                            store = updateAnswers,
                            onUpdate = { release -> updateScope.launch {
                                if (!openReleasePage(release.page)) host.dispatch(DesktopCommand.OsCapabilityNotice("Windows couldn't open the download page"))
                            } },
                            installed = updateChecker.value?.installed?.toString(),
                            enabled = updateChecker.value?.enabled == true,
                        )
                        // R4.21: one glass notice pill above the player bar, with Undo when one is available.
                        val undo = noticeUndo(hostSnapshot, host::dispatch)
                        RiffNotice(hostSnapshot.notificationMessage, serial = hostSnapshot.noticeSerial,
                            undoLabel = if (undo != null) "Undo" else null,
                            onUndo = undo,
                            onDismiss = { host.dispatch(DesktopCommand.DismissNotification()) },
                            // Found in the 10 December bug hunt: over a player that fills the window (the radio room, the
                            // episode player) the pill covered its controls; there it stands at the top instead.
                            modifier = if ((hostSnapshot.playerOpen || shellState.playerOpen || stationOpen.value) && shellState.windowMode == WindowMode.Main)
                                Modifier.align(Alignment.TopCenter).padding(top = RiffNoticeTokens.overPlayerTop)
                            else Modifier.align(Alignment.BottomCenter).padding(
                                bottom = noticeClearance(hostSnapshot.replayTarget()?.positionMs, shellState.windowMode == WindowMode.Main) + RiffDesktop.rowInset))
                        }
                    }
                    }
                    }
                    }
                    }
                    DesktopStartupOverlay(
                        visible = showStartupOverlay && hostSnapshot.windowMode == WindowMode.Main,
                        look = startupPreviewLook ?: initialStartupLook,
                        waitForShell = !shellReady,
                        shellLaidOut = shellLaidOut,
                        onPrepareShell = { shellReady = true },
                        // Home counts as ready once it shows a feed (the saved copy included) or has given up loading one.
                        shellSettled = remember { derivedStateOf {
                            val feed = hostState.value.homeFeed
                            hostState.value.currentRoute != WorkspaceRoute.Home ||
                                (feed !is com.musicglass.data.PageState.Loading && feed != com.musicglass.data.PageState.Empty)
                        } }.value,
                        // Owner, 11 December 2026: the workspace now loads while the wave plays, so it is not held still; it
                        // is left undrawn beneath the opaque overlay while the wave plays. Owner, 12 December 2026: it is
                        // drawn once the wave is over, still beneath the logo, so the fade does not carry its first draw.
                        onWaveStart = { StartupTrace.mark("wave"); shellUndrawn = true },
                        onRevealShell = {
                            StartupTrace.mark("shell-drawn")
                            println("RIFF_UI_PRIORITY ui=${Thread.currentThread().priority} render=${UiThreadPriority.raiseRenderThreads()}")
                            shellUndrawn = false
                        },
                        prepareBeneath = { pageWarmUp.prepareBeneathLogo(); StartupTrace.mark("pages-prepared") },
                        onDissolveStart = { StartupTrace.mark("dissolve"); shellUndrawn = false },
                        onFinished = {
                            StartupTrace.mark("overlay-done")
                            shellStill = null
                            catalogStill = null
                            shellUndrawn = false
                            updateStartupCovering(false)
                            shellReady = true
                            startupOverlayFinished = true
                            showStartupOverlay = false
                            startupPreviewLook = null
                        },
                        modifier = Modifier.padding(overhang),
                        windowReady = !isWindowsOs || nativeChrome != null,
                    )
                    }
                    }
                    }
                }
                }
            }
        }
    } finally {
        instance.close()
    }
}

/**
 * Owner's pass, 27 November 2026: maximized, the frameless window keeps Windows' hidden resize border, so it reaches
 * past the work area on every side (7 units at 125 %) and the bottom of the full player's panels sat under the taskbar.
 * The background still fills the window; the content keeps to the work area. AWT units are Compose dp.
 */
/** Where the main window stood before a picture filled the screen. */
internal data class WindowReturn(val placement: WindowPlacement, val position: WindowPosition, val size: DpSize)

/** A borderless full screen: the monitor's whole bounds, in the window's own (dp) units. */
internal fun screenFill(screen: java.awt.Rectangle): Pair<WindowPosition, DpSize> =
    WindowPosition(screen.x.dp, screen.y.dp) to DpSize(screen.width.dp, screen.height.dp)

internal fun maximizedOverhang(window: java.awt.Frame, maximized: Boolean): androidx.compose.foundation.layout.PaddingValues {
    if (!maximized) return androidx.compose.foundation.layout.PaddingValues()
    val config = window.graphicsConfiguration ?: return androidx.compose.foundation.layout.PaddingValues()
    val screen = config.bounds
    val insets = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(config)
    val work = java.awt.Rectangle(screen.x + insets.left, screen.y + insets.top,
        screen.width - insets.left - insets.right, screen.height - insets.top - insets.bottom)
    return overhangPadding(window.bounds, work)
}

/** How far [window] reaches past [work] on each side, never negative. */
internal fun overhangPadding(window: java.awt.Rectangle, work: java.awt.Rectangle): androidx.compose.foundation.layout.PaddingValues {
    fun side(value: Int) = androidx.compose.ui.unit.Dp(value.coerceIn(0, 32).toFloat())
    return androidx.compose.foundation.layout.PaddingValues(
        start = side(work.x - window.x), top = side(work.y - window.y),
        end = side(window.x + window.width - (work.x + work.width)), bottom = side(window.y + window.height - (work.y + work.height)))
}

/** BOOT-02: the two small files cold start needs, read once before the window exists. */
internal data class DesktopBootstrap(val windowState: WindowGeometryRecord, val settings: SettingsLoad)

/**
 * BOOT-02: window placement and settings, each read once on the one background thread cold start starts before
 * `application {}`. The host takes [DesktopBootstrap.settings] instead of reading `settings.json` again, so the file is
 * read once. A read that fails leaves the defaults: a damaged or unreadable file must not stop the window opening.
 */
internal fun readDesktopBootstrap(
    windowState: () -> WindowGeometryRecord = { DesktopWindowStateManager().loadState() },
    settings: () -> SettingsLoad = { SettingsStore(DesktopPaths.root).load() },
): DesktopBootstrap = DesktopBootstrap(
    windowState = runCatching(windowState).getOrElse { WindowGeometryRecord() },
    settings = runCatching(settings).getOrElse { SettingsLoad.Missing },
)

/** BOOT-07: the smoke run's first-frame line, kept in one place so its exact shape is unit-tested. */
internal fun formatFirstComposeFrameMarker(nowMs: Long, startMs: Long, uiScale: Float, heapBytes: Long): String =
    "RIFF_FIRST_COMPOSE_FRAME wallTimeMs=$nowMs uiScale=$uiScale heapBytes=$heapBytes elapsedMs=${(nowMs - startMs).coerceAtLeast(0)}"

/** BOOT-07: the cold-start end line: the startup overlay has finished and the shell has been laid out. */
internal fun formatShellReadyMarker(nowMs: Long, startMs: Long): String =
    "RIFF_STARTUP_SHELL_READY elapsedMs=${(nowMs - startMs).coerceAtLeast(0)}"

/** BOOT-07: what the Windows recovery dialog says when the instance wait failed. */
internal const val STARTUP_INSTANCE_FAILURE_MESSAGE =
    "Riff is already running but is not responding. Close the other Riff window, or end Riff.exe in Task Manager, then open Riff again."

/**
 * BOOT-12: the instance wait failed (usually a primary that stopped answering). The crash recorder is installed before
 * this runs, so the reduced record survives; on Windows a dialog says what to do instead of the process dying quietly.
 */
internal fun reportStartupInstanceFailure(
    error: Throwable,
    store: DesktopCrashStore? = DesktopCrashStore.default(),
    showMessage: ((String) -> Unit)? = windowsStartupMessageBox(),
) {
    System.err.println("Riff startup: ${error.message ?: error.javaClass.simpleName}")
    if (store != null) runCatching {
        store.add(reduceDesktopCrash(error, DesktopProcessRole.App, System.currentTimeMillis(), DesktopBuildIdentity.version()?.toString()))
    }
    runCatching { showMessage?.invoke(STARTUP_INSTANCE_FAILURE_MESSAGE) }
}

/** BOOT-07: the Windows recovery dialog, or null where no window can be shown (headless, or another OS). */
internal fun windowsStartupMessageBox(): ((String) -> Unit)? {
    if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return null
    if (java.awt.GraphicsEnvironment.isHeadless()) return null
    return { text ->
        runCatching {
            com.sun.jna.Native.load("user32", StartupMessageBox::class.java)
                .MessageBoxW(null, com.sun.jna.WString(text), com.sun.jna.WString(DesktopBuildIdentity.displayName), MB_OK_ICON_ERROR_SET_FOREGROUND)
        }
        Unit
    }
}

/** BOOT-07: MessageBoxW alone, loaded only when a dialog can be shown. */
internal interface StartupMessageBox : com.sun.jna.win32.StdCallLibrary {
    fun MessageBoxW(owner: com.sun.jna.Pointer?, text: com.sun.jna.WString, caption: com.sun.jna.WString, type: Int): Int
}

/** MB_OK (0) | MB_ICONERROR (0x10) | MB_SETFOREGROUND (0x10000). */
private const val MB_OK_ICON_ERROR_SET_FOREGROUND = 0x00010010

/** A9: a hidden or minimised window draws no frames, so its size must not wait for a fade that cannot run. */
private suspend fun fadeMode(fade: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, to: Float,
    spec: androidx.compose.animation.core.FiniteAnimationSpec<Float>) {
    if (kotlinx.coroutines.withTimeoutOrNull(600) { fade.animateTo(to, spec) } == null) fade.snapTo(to)
}
