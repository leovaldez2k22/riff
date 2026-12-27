package com.musicglass.desktop

import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PLAN.md Task 11.1: the release identity, and the preview's data moving to the release channel's folder. */
class ReleaseIdentityTest {
    private fun temp(body: (File) -> Unit) {
        val dir = Files.createTempDirectory("riff-identity").toFile()
        try { body(dir) } finally { dir.deleteRecursively() }
    }

    @Test fun theDataLivesInTheChannelsFolderUnderLocalAppData() {
        assertEquals(File("C:/Users/x/AppData/Local", "Riff/stable"), DesktopPaths.defaultRoot("C:/Users/x/AppData/Local", "C:/Users/x"))
        assertEquals(File("C:/Users/x", ".riff/stable"), DesktopPaths.defaultRoot(null, "C:/Users/x"))
        assertEquals(File("C:/L", "Riff/desktop-preview"), DesktopPaths.legacyRoot("C:/L", "C:/H"))
    }

    @Test fun thePreviewsDataMovesWholeAndNothingBesideItIsTouched() = temp { local ->
        val legacy = DesktopPaths.legacyRoot(local.path, "unused")
        File(legacy, "nested").mkdirs()
        File(legacy, "session.sqlite").writeText("queue")
        File(legacy, "nested/ünïcödé.json").writeText("pins")
        val neighbour = File(local, "Riff/notes.txt").apply { writeText("keep me") }
        val target = DesktopPaths.defaultRoot(local.path, "unused")
        assertEquals(DataMigration.Moved, migrateDesktopData(legacy, target))
        assertEquals("queue", File(target, "session.sqlite").readText())
        assertEquals("pins", File(target, "nested/ünïcödé.json").readText())
        assertFalse(legacy.exists(), "moved, not copied")
        assertEquals("keep me", neighbour.readText(), "nothing beside it is touched")
        assertEquals(DataMigration.NotNeeded, migrateDesktopData(legacy, target), "the second start has nothing to do")
    }

    @Test fun existingReleaseDataIsNeverOverwritten() = temp { local ->
        val legacy = File(local, "old").apply { mkdirs(); File(this, "a").writeText("old") }
        val target = File(local, "new").apply { mkdirs(); File(this, "a").writeText("new") }
        assertEquals(DataMigration.NotNeeded, migrateDesktopData(legacy, target))
        assertEquals("new", File(target, "a").readText()); assertEquals("old", File(legacy, "a").readText())
    }

    @Test fun anEmptyReleaseFolderStillReceivesThePreviewsData() = temp { local ->
        val legacy = File(local, "old").apply { mkdirs(); File(this, "a").writeText("old") }
        val target = File(local, "new").apply { mkdirs() }
        assertEquals(DataMigration.Moved, migrateDesktopData(legacy, target))
        assertEquals("old", File(target, "a").readText())
    }

    @Test fun noPreviewDataMeansNoMove() = temp { local ->
        assertEquals(DataMigration.NotNeeded, migrateDesktopData(File(local, "missing"), File(local, "new")))
        assertFalse(File(local, "new").exists())
    }

    @Test fun theInstallerHasARealIconAndTheBuildCarriesTheReleaseVersion() {
        val ico = sequenceOf(File("packaging/riff.ico"), File("desktop/packaging/riff.ico")).first { it.isFile }
        val bytes = ico.readBytes()
        assertTrue(bytes.size > 1000 && bytes[0] == 0.toByte() && bytes[2] == 1.toByte(), "an ICO header")
        val count = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8)
        assertTrue(count >= 5, "several sizes, from 16 to 256 px ($count)")
        assertEquals("0.51.0", DesktopBuildIdentity.version()?.toString(), "the version of the next Windows release")
        assertEquals("Riff", DesktopBuildIdentity.displayName)
    }
}
