package com.musicglass.desktop

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Riff Desktop 0.50.0 Track 0/1 headless unit checks (BOOT-02, BOOT-04, BOOT-07, BOOT-12):
 * - the single-instance wait gives a typed error on an unresponsive primary and leaves a crash record, not a silent exit;
 * - the start-up markers carry the JVM-elapsed millisecond count;
 * - the cold bootstrap reads window state and settings once, and survives an unreadable file;
 * - the OS coordinator starts its tray and shortcuts only when deferred start-up asks.
 */
class WaveABootstrapTest {
    @get:Rule val temp = TemporaryFolder()

    private class CountingSession : WindowsMediaSession {
        override val requests = MutableSharedFlow<MediaRequest>(extraBufferCapacity = 8)
        override val capability = MutableStateFlow<MediaCapability>(MediaCapability.Unbound)
        var closed = false
        override fun bind(hwnd: Long) {}
        override fun publish(snapshot: WindowsMediaSnapshot) {}
        override fun setArtwork(file: File?, generation: Long) {}
        override fun close() { closed = true }
    }

    private class CountingTray : TrayAdapter {
        val inits = AtomicInteger()
        val icons = AtomicInteger()
        var listener: TrayListener? = null
        override fun initTray(title: String, listener: TrayListener) { inits.incrementAndGet(); this.listener = listener }
        override fun updateTooltip(tooltip: String) {}
        override fun updatePlaybackStatus(status: OSPlaybackStatus) {}
        override fun updateIcon(image: java.awt.Image) { icons.incrementAndGet() }
        override fun isSupported() = true
        override fun isReady() = inits.get() > 0
        override fun removeTray() {}
        override fun close() {}
    }

    private class SilentPower : PowerAdapter {
        override fun requestPlaybackExecution(enable: Boolean) = true
        override fun close() {}
    }

    private class SilentShortcuts : GlobalShortcutsAdapter {
        override fun registerShortcut(id: Int, name: String, modifiers: Int, keyCode: Int, action: () -> Unit) =
            ShortcutResult.Success(id, name)
        override fun unregisterShortcut(id: Int) {}
        override fun unregisterAll() {}
        override fun close() {}
    }

    // --- BOOT-07 / BOOT-12: the instance wait and its recovery path ---

    @Test
    fun anUnresponsivePrimaryTimesOutWithATypedErrorRatherThanABareFailure() {
        var now = 0L
        val error = assertFailsWith<SingleInstanceTimeout> {
            awaitPrimaryInstance(
                hash = "test-scope",
                message = byteArrayOf(1),
                acquire = { _, _ -> 1 },   // another instance owns the scope
                forward = { _, _, _ -> 0 }, // and never acknowledges the forwarded launch
                sleep = { now += it * 1_000_000L },
                clock = { now },
                timeoutNanos = 100_000_000L,
            )
        }
        assertTrue(error.message.orEmpty().contains("did not acknowledge"), "the timeout says what went wrong: ${error.message}")
    }

    @Test
    fun theInstanceWaitStillForwardsAndAcquires() {
        assertEquals(PrimaryInstance.Forwarded, awaitPrimaryInstance(
            "test-scope", byteArrayOf(1), { _, _ -> 1 }, { _, _, _ -> 1 },
            sleep = {}, clock = { 0L }, timeoutNanos = 1_000L))
        val acquired = awaitPrimaryInstance(
            "test-scope", byteArrayOf(1), { _, result -> result.value = 7L; 0 }, { _, _, _ -> error("no forward expected") },
            sleep = {}, clock = { 0L }, timeoutNanos = 1_000L)
        assertEquals(7L, (acquired as PrimaryInstance.Acquired).handle)
    }

    @Test
    fun aRejectedInstanceCallIsAnErrorNotATimeout() {
        val failure = assertFailsWith<IllegalStateException> {
            awaitPrimaryInstance(
                "test-scope", byteArrayOf(1), { _, _ -> -1 }, { _, _, _ -> 0 },
                sleep = {}, clock = { 0L }, timeoutNanos = 1_000L)
        }
        assertFalse(failure is SingleInstanceTimeout, "a rejected call is not a timeout")
        assertTrue(failure.message.orEmpty().contains("acquisition failed"))
    }

    @Test
    fun aFailedInstanceWaitLeavesOneCrashRecordAndShowsTheRecoveryMessage() {
        val store = DesktopCrashStore(temp.newFolder("crashes"))
        val shown = mutableListOf<String>()
        val error = SingleInstanceTimeout("The existing Riff process did not acknowledge the launch within 10000 ms")
        // The second launch exits by returning from main, so nothing here may throw.
        reportStartupInstanceFailure(error, store = store, showMessage = { shown += it })
        assertEquals(listOf(STARTUP_INSTANCE_FAILURE_MESSAGE), shown, "the Windows dialog carries the recovery text")
        val crash = store.crashes().single()
        assertEquals(DesktopProcessRole.App, crash.role)
        assertEquals(listOf("SingleInstanceTimeout"), crash.causes)
    }

    // --- BOOT-07: the start-up markers ---

    @Test
    fun startupMarkersCarryJvmElapsedMillis() {
        assertEquals(
            "RIFF_FIRST_COMPOSE_FRAME wallTimeMs=1700000500 uiScale=1.25 heapBytes=52428800 elapsedMs=250",
            formatFirstComposeFrameMarker(nowMs = 1_700_000_500L, startMs = 1_700_000_250L, uiScale = 1.25f, heapBytes = 52_428_800L),
        )
        assertEquals("RIFF_STARTUP_SHELL_READY elapsedMs=1250", formatShellReadyMarker(1_700_001_250L, 1_700_000_000L))
        assertEquals("RIFF_STARTUP_SHELL_READY elapsedMs=0", formatShellReadyMarker(10L, 20L),
            "a clock that read earlier than the JVM's start never reports a negative elapsed")
    }

    // --- BOOT-02: the one cold bootstrap read ---

    @Test
    fun coldBootstrapReadsWindowStateAndSettingsExactlyOnce() {
        val reads = intArrayOf(0, 0)
        val settings = SettingsLoad.Loaded(DesktopSettings(closeToTray = true))
        val record = WindowGeometryRecord(mainWidth = 1100f, mainHeight = 704f, sidebarWidthDp = 240f)
        val bootstrap = readDesktopBootstrap(
            windowState = { reads[0]++; record },
            settings = { reads[1]++; settings },
        )
        assertEquals(1, reads[0], "window state is read once")
        assertEquals(1, reads[1], "settings.json is read once")
        assertEquals(1100f, bootstrap.windowState.mainWidth)
        assertSame(settings, bootstrap.settings, "the exact settings value reaches the host, so it never re-reads the file")
    }

    @Test
    fun coldBootstrapReadsARealSettingsAndWindowFileOnceThroughTheStores() {
        val root = temp.newFolder("data")
        File(root, SettingsStore.FILE_NAME).writeText("""{"closeToTray":true}""", Charsets.UTF_8)
        File(root, "window-state.json").writeText("""{"mainWidth":1090,"mainHeight":690}""", Charsets.UTF_8)
        var windowReads = 0
        var settingsReads = 0
        val bootstrap = readDesktopBootstrap(
            windowState = { windowReads++; DesktopWindowStateManager(File(root, "window-state.json"), { emptyList() }).loadState() },
            settings = { settingsReads++; SettingsStore(root).load() },
        )
        assertEquals(1, windowReads, "window state is read once")
        assertEquals(1, settingsReads, "settings.json is read once")
        val loaded = bootstrap.settings as SettingsLoad.Loaded
        assertTrue(loaded.settings.closeToTray)
        assertEquals(1090f, bootstrap.windowState.mainWidth)
        assertEquals(690f, bootstrap.windowState.mainHeight)
    }

    @Test
    fun coldBootstrapSurvivesUnreadableFiles() {
        val bootstrap = readDesktopBootstrap(
            windowState = { throw java.io.IOException("window state is locked") },
            settings = { throw java.io.IOException("settings are locked") },
        )
        assertEquals(WindowGeometryRecord().mainWidth, bootstrap.windowState.mainWidth)
        assertEquals(SettingsLoad.Missing, bootstrap.settings)
    }

    // --- BOOT-04: deferred tray and shortcut start-up ---

    @Test
    fun deferredOsCoordinatorStartsItsTrayOnlyWhenTheFirstFrameAsks() = runBlocking {
        val tray = CountingTray()
        val coordinator = DesktopOSCoordinator(
            {}, MutableStateFlow(HostSnapshot()), MutableStateFlow(PlaybackClock()),
            CountingSession(), tray, SilentPower(), SilentShortcuts(),
            dispatcher = Dispatchers.Unconfined, deferOsHooks = true,
        )
        try {
            delay(25)
            assertEquals(0, tray.inits.get(), "construction must not create the tray or parse the launcher vector")
            assertEquals(0, tray.icons.get(), "construction must not rasterize the tray icon either")
            assertNull(tray.listener)
            coordinator.startDeferredOsHooks()
            assertEquals(1, tray.inits.get())
            assertEquals(1, tray.icons.get(), "the deferred start sends the current icon once")
            assertNotNull(tray.listener, "the deferred tray still gets the real listener")
            coordinator.startDeferredOsHooks()
            assertEquals(1, tray.inits.get(), "starting twice creates one tray")
        } finally {
            coordinator.close()
        }
    }

    @Test
    fun eagerOsCoordinatorKeepsItsTrayOnConstructionForExistingCallers() = runBlocking {
        val tray = CountingTray()
        val coordinator = DesktopOSCoordinator(
            {}, MutableStateFlow(HostSnapshot()), MutableStateFlow(PlaybackClock()),
            CountingSession(), tray, SilentPower(), SilentShortcuts(),
            dispatcher = Dispatchers.Unconfined,
        )
        try {
            assertEquals(1, tray.inits.get())
        } finally {
            coordinator.close()
        }
    }
}
