package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Riff for Windows says when a newer version is on GitHub (owner, 26 December 2026). No request leaves these tests. */
class WindowsReleaseCheckTest {
    @get:Rule val folder = TemporaryFolder()
    private val pages = "https://github.com/leovaldez2k22/riff/releases/tag/"
    private var day = 1_000L
    private var asked = 0
    private var answer: () -> String = { published }

    private fun release(tag: String, vararg assets: String, draft: Boolean = false, prerelease: Boolean = false, page: String = pages + tag) =
        """{"tag_name":"$tag","html_url":"$page","draft":$draft,"prerelease":$prerelease,"body":"notes",
           "assets":[${assets.joinToString { """{"name":"$it","size":1}""" }}]}"""
    private fun list(vararg releases: String) = releases.joinToString(",", "[", "]")
    /** The shape GitHub had on 26 December 2026. */
    private val published = list(
        release("v0.50.1-windows", "Riff-0.50.1.msi", "SHA256SUMS.txt"),
        release("v0.50.1", "Riff-0.50.0.msi", "riff-0.50.1.apk", "riff-plus-0.50.1.apk"),
        release("v0.50.0", "Riff-0.50.0.msi", "riff-0.50.0.apk"),
        release("v0.30.0", "riff-0.30.0.apk"))

    private fun checker(installed: String = "0.50.0", app: Boolean = true, held: Boolean = false, directory: File = folder.root) =
        WindowsUpdateChecker(directory, UpdateVersion.parse(installed), app, { day }, { held }) { asked++; answer() }

    @Test fun theVersionIsTheInstallersNotTheTags() {
        val newest = newestWindowsRelease(published)!!
        assertEquals("0.50.1", newest.version.toString()); assertEquals(pages + "v0.50.1-windows", newest.page)
        // A later phone release that carries the older installer is not a newer Windows version.
        assertEquals("0.50.0", newestWindowsRelease(list(release("v0.60.0", "riff-0.60.0.apk", "Riff-0.50.0.msi")))!!.version.toString())
        assertEquals("0.100.0", newestWindowsRelease(list(release("a", "Riff-0.99.0.msi"), release("b", "Riff-0.100.0.msi")))!!.version.toString())
    }

    @Test fun onlyRealReleasesOfRiffCount() {
        assertNull(newestWindowsRelease(list(
            release("v1", "Riff-9.0.0.msi", draft = true), release("v2", "Riff-9.0.0.msi", prerelease = true),
            release("v3", "Riff-9.0.0.msi", page = "https://example.com/leovaldez2k22/riff/releases/tag/v3"),
            release("v4", "Riff-9.0.0.msi", page = "https://github.com/someone/riff/releases/tag/v4"),
            release("v5", "riff-9.0.0.apk", "Riff-9.0.0.msi.sha256"), "null", "7")))
        assertNull(newestWindowsRelease("[]"))
        assertFailsWith<IOException> { newestWindowsRelease("""{"message":"busy"}""") }
        assertFailsWith<IOException> { newestWindowsRelease("<html>") }
    }

    @Test fun theFirstStartOfADayAsksOnceAndTheAnswerIsKept() = runBlocking {
        val first = checker()
        first.checkIfDue(); first.checkIfDue()
        assertEquals(1, asked)
        assertEquals("0.50.1", first.available?.version); assertEquals(pages + "v0.50.1-windows", first.available?.page)
        val again = checker()
        assertEquals("0.50.1", again.available?.version, "known at the next start without asking")
        again.checkIfDue(); assertEquals(1, asked)
        day++
        again.checkIfDue(); assertEquals(2, asked)
        assertNull(checker(installed = "0.50.1").available, "nothing is offered once it is installed")
    }

    @Test fun aStartWithoutAConnectionAsksAgainButARefusalWaits() = runBlocking {
        val updates = checker()
        answer = { throw UpdateTransportException(UpdateTransportError.NETWORK) }
        updates.checkIfDue(); updates.checkIfDue(); assertEquals(2, asked)
        answer = { throw UpdateTransportException(UpdateTransportError.HTTP_STATUS, "HTTP 403") }
        updates.checkIfDue(); updates.checkIfDue(); assertEquals(3, asked)
        assertNull(updates.available); assertFalse(updates.checking)
    }

    @Test fun switchedOffHeldOrRunFromTheSourceItNeverAsksByItself() = runBlocking {
        checker(held = true).checkIfDue(); checker(app = false).checkIfDue()
        val off = checker(); off.changeEnabled(false); off.checkIfDue()
        assertEquals(0, asked)
        assertFalse(checker().enabled, "the choice is kept")
        checker().checkIfDue(); assertEquals(0, asked)
        assertEquals("0.50.1", assertIs<DesktopUpdateNotice.Newer>(checker().checkNow()).version, "Check now still asks")
    }

    @Test fun checkNowSaysWhatItFound() = runBlocking {
        assertEquals(DesktopUpdateNotice.Current, checker(installed = "0.50.1").checkNow())
        assertEquals(DesktopUpdateNotice.Current, checker(installed = "0.60.0").checkNow())
        assertEquals(DesktopUpdateNotice.LocalBuild, checker(installed = "0.50.1", app = false).checkNow())
        answer = { "[" }
        assertEquals(DesktopUpdateNotice.Unavailable, checker().checkNow())
        assertEquals(4, asked)
    }

    @Test fun aDamagedFileOrAForeignPageIsIgnored() {
        File(folder.root, "update-check.json").writeText("""{"version":"9.0.0","page":"https://example.com/x"}""")
        assertNull(checker().available)
        File(folder.root, "update-check.json").writeText("not json")
        assertTrue(checker().enabled); assertNull(checker().available)
    }

    @Test fun thePopUpMayOpenOnTheStartPageAndOnHome() {
        val pages = UpdatePromptPages()
        assertTrue(pages.mayShowOn(WorkspaceRoute.Library), "Riff came back to Library"); assertTrue(pages.mayShowOn(WorkspaceRoute.Library))
        assertFalse(pages.mayShowOn(WorkspaceRoute.Search)); assertFalse(pages.mayShowOn(WorkspaceRoute.Library), "in use by now")
        assertTrue(pages.mayShowOn(WorkspaceRoute.Home))
    }

    @Test fun onlyRiffsOwnReleasePagesAreOpened() = runBlocking {
        assertFalse(openReleasePage("https://example.com/")); assertFalse(openReleasePage("file:///C:/Windows/notepad.exe"))
        assertFalse(openReleasePage(pages + "../../../other"))
    }
}
