package com.musicglass.desktop

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Start-up and first-visit audit, 11 December 2026: the pieces that need no window. */
class StartupSpeedPiecesTest {
    @get:Rule val temporary = TemporaryFolder()
    @get:Rule internal val hosts = DesktopHostTestFixture()

    private fun appDir(): File = temporary.newFolder("app").apply {
        File(this, "a.jar").writeText("one"); File(this, "b.jar").writeText("two")
    }

    @Test fun anArchiveIsLeftToBeWrittenWhenThereIsNone() {
        val app = appDir(); val archive = File(app, "riff-app.jsa")
        assertEquals(PackagedClassArchive.Outcome.WillBeWritten, PackagedClassArchive.check(archive, app, minBytes = 4))
        assertEquals(PackagedClassArchive.fingerprint(app), File(app, "riff-app.jsa.key").readText())
    }

    @Test fun aWholeArchiveForTheseJarsIsKept() {
        val app = appDir(); val archive = File(app, "riff-app.jsa")
        PackagedClassArchive.check(archive, app, minBytes = 4)
        archive.writeBytes(ByteArray(16)); archive.setReadOnly()
        assertEquals(PackagedClassArchive.Outcome.Kept, PackagedClassArchive.check(archive, app, minBytes = 4))
        assertTrue(archive.isFile)
    }

    @Test fun anArchiveMadeForOtherJarsIsRemovedSoTheNextSessionWritesANewOne() {
        val app = appDir(); val archive = File(app, "riff-app.jsa")
        PackagedClassArchive.check(archive, app, minBytes = 4)
        archive.writeBytes(ByteArray(16)); archive.setReadOnly()
        File(app, "b.jar").writeText("an update's new jar")
        assertEquals(PackagedClassArchive.Outcome.Removed, PackagedClassArchive.check(archive, app, minBytes = 4))
        assertFalse(archive.exists(), "the JVM never replaces an out-of-date archive itself")
        assertEquals(PackagedClassArchive.fingerprint(app), File(app, "riff-app.jsa.key").readText())
    }

    @Test fun anEarlyExitsSmallArchiveIsRemoved() {
        val app = appDir(); val archive = File(app, "riff-app.jsa")
        PackagedClassArchive.check(archive, app, minBytes = 1024)
        archive.writeBytes(ByteArray(16))
        assertEquals(PackagedClassArchive.Outcome.Removed, PackagedClassArchive.check(archive, app, minBytes = 1024))
        assertFalse(archive.exists())
    }

    @Test fun anArchiveWithNoRecordOfItsJarsIsRemoved() {
        val app = appDir(); val archive = File(app, "riff-app.jsa")
        archive.writeBytes(ByteArray(16))
        assertEquals(PackagedClassArchive.Outcome.Removed, PackagedClassArchive.check(archive, app, minBytes = 4))
    }

    @Test fun onlyThePackagedLauncherNamesAnArchive() {
        assertNull(System.getProperty("riff.cds.archive"))
        assertNull(PackagedClassArchive.configured())
    }

    @Test fun startUpPhasesAreMarkedOnceInTimeOrder() {
        StartupTrace.clearForTest()
        StartupTrace.mark("main"); Thread.sleep(2); StartupTrace.mark("app"); val first = StartupTrace.at("main")
        StartupTrace.mark("main")
        assertEquals(first, StartupTrace.at("main"), "a phase keeps its first time")
        assertTrue(StartupTrace.summary().matches(Regex("main=\\d+ app=\\d+")), StartupTrace.summary())
        assertTrue(StartupTrace.printOnce()); assertFalse(StartupTrace.printOnce())
        StartupTrace.clearForTest()
    }

    @Test fun commandsFromTheOffScreenWarmUpAreDroppedAndOthersAreNot() {
        val host = hosts.create()
        val before = host.snapshot.currentRoute
        val warming = Thread {
            ScreenWarmupGate.enter()
            host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings))
        }.apply { start(); join() }
        assertFalse(warming.isAlive)
        assertEquals(before, host.snapshot.currentRoute, "a warmed page must never move the app")
        // The flag follows the warm-up's coroutines to other threads.
        kotlinx.coroutines.runBlocking(ScreenWarmupGate.element()) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Encore)) }
        }
        assertEquals(before, host.snapshot.currentRoute)
        host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings))
        assertEquals(WorkspaceRoute.Settings, host.snapshot.currentRoute, "the window's own commands still arrive")
        assertFalse(ScreenWarmupGate.active)
    }

    @Test fun everyWarmedPageIsOneTheWorkspaceDrawsWithoutArguments() {
        assertTrue(WARM_PAGE_ROUTES.none { it in KEPT_ROUTES }, "kept pages are built in the window")
        assertEquals(WARM_PAGE_ROUTES.distinct(), WARM_PAGE_ROUTES)
        assertTrue(WARM_PAGE_ROUTES.none { it in setOf(WorkspaceRoute.AlbumDetail, WorkspaceRoute.ArtistDetail, WorkspaceRoute.PlaylistDetail,
            WorkspaceRoute.VideoPlayer, WorkspaceRoute.SignIn, WorkspaceRoute.SeeAll, WorkspaceRoute.Browse) })
    }

    @Test fun theWarmUpDrawsEveryPageOffScreenWithoutChangingTheApp() {
        val host = hosts.create()
        val before = host.snapshot
        val constraints = WorkspaceLayoutCalculator.calculate(androidx.compose.ui.unit.Dp(1280f), androidx.compose.ui.unit.Dp(800f), before.inspectorTab)
        var ms = -1L
        Thread {
            ScreenWarmupGate.enter()
            ms = warmPages(host, androidx.compose.runtime.mutableLongStateOf(0L), constraints, 1280, 800, androidx.compose.ui.unit.Density(1f))
        }.apply { start(); join(120_000) }
        assertTrue(ms >= 0)
        assertEquals(before.currentRoute, host.snapshot.currentRoute)
        assertEquals(before.navigationEntry, host.snapshot.navigationEntry)
    }

}
