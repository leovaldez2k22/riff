package com.musicglass.desktop

import java.io.File
import java.nio.charset.Charset
import kotlin.test.*

/** Desktop list N4, M9 (22 December 2026): lyric and playlist files saved by other Windows apps, and exports that never replace a file. */
class TextFilesTest {
    private val words = "Déjà vu — Beyoncé"
    private val windows = Charset.forName("windows-1252")

    @Test fun everyCommonWindowsEncodingReadsTheSame() {
        assertEquals(words, decodeTextFile(words.toByteArray(), windows))
        assertEquals(words, decodeTextFile(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + words.toByteArray(), windows))
        assertEquals(words, decodeTextFile(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + words.toByteArray(Charsets.UTF_16LE), windows))
        assertEquals(words, decodeTextFile(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + words.toByteArray(Charsets.UTF_16BE), windows))
        assertEquals(words, decodeTextFile(words.toByteArray(windows), windows))
        assertEquals("", decodeTextFile(ByteArray(0), windows))
    }

    @Test fun aNameAlreadyTakenGetsANumber() {
        val directory = kotlin.io.path.createTempDirectory("riff-free-name").toFile()
        try {
            val file = File(directory, "Encore.csv")
            assertEquals("Encore.csv", freeFile(file).name)
            file.writeText("kept"); assertEquals("Encore (2).csv", freeFile(file).name)
            File(directory, "Encore (2).csv").writeText("kept too"); assertEquals("Encore (3).csv", freeFile(file).name)
            File(directory, "Clip").writeText("x"); assertEquals("Clip (2)", freeFile(File(directory, "Clip")).name)
            assertEquals("kept", file.readText())
        } finally { directory.deleteRecursively() }
    }
}
