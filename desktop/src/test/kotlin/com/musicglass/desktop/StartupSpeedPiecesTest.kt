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
}
