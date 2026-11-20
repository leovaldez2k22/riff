package com.musicglass.desktop

import java.io.File
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * PLAN.md Task 11.2: the installer offers Riff under "Open with" for the audio files it plays and never makes itself the
 * default. Reads packaging/wix/main.wxs, the jpackage template the MSI is built from.
 */
class InstallerAssociationTest {
    private val wxs = File("packaging/wix/main.wxs").readText()
    private val keys = Regex("""<RegistryValue[^>]*Key="([^"]+)"""").findAll(wxs).map { it.groupValues[1] }.toList()

    @Test fun noExtensionsDefaultIsWritten() {
        val extensionKeys = keys.filter { it.startsWith("Software\\Classes\\.") }
        assertTrue(extensionKeys.isNotEmpty())
        extensionKeys.forEach { key ->
            assertTrue(key.endsWith("\\OpenWithProgids"), "$key would set the extension's default")
        }
        assertTrue("<ProgId" !in wxs && "<Extension " !in wxs, "WiX ProgId/Extension elements write the extension default")
        assertTrue(keys.all { it.startsWith("Software\\") }, "only the user's own Software keys")
        assertTrue(Regex("""Root="(?!HKCU)""").find(wxs.substringAfter("RiffOpenWith\">")) == null, "per-user rows only")
    }

    @Test fun onlyAudioFilesRiffPlaysAreOffered() {
        val offered = Regex("""Key="Software\\Classes\\\.([a-z0-9]+)\\OpenWithProgids"""").findAll(wxs).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("mp3", "flac", "m4a", "wav", "ogg", "opus", "aac", "mka"), offered)
        assertTrue(offered.all { it in LibraryScanner.SUPPORTED }, "the running instance accepts each one (SingleInstance)")
        val capabilities = Regex("""FileAssociations" Name="\.([a-z0-9]+)"""").findAll(wxs).map { it.groupValues[1] }.toSet()
        assertEquals(offered, capabilities, "Default apps lists the same types")
    }

    @Test fun jpackagesOwnPartsAreStillThere() {
        listOf("Shortcuts", "Files", "FileAssociations", "RiffOpenWith").forEach {
            assertTrue("<ComponentGroupRef Id=\"$it\"/>" in wxs, "the feature installs $it")
        }
        assertTrue("\"[INSTALLDIR]Riff.exe\" \"%1\"".replace("\"", "&quot;") in wxs, "Open runs Riff with the file")
    }
}
