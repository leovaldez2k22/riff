package com.musicglass.desktop

import kotlin.test.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class SingleInstanceTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun boundedProtocolPreservesUnicodeAndRejectsInvalidInputs() {
        val file=folder.newFile("\u97f3\u697d.mp3")
        val values=listOf(file.absolutePath,"https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertEquals(values,SingleInstance.decode(SingleInstance.encode(values)))
        assertFailsWith<IllegalArgumentException>{SingleInstance.encode(listOf("--execute"))}
        assertFailsWith<IllegalArgumentException>{SingleInstance.encode(List(129){file.absolutePath})}
        assertNull(SingleInstance.decode(ByteArray(65537)))
        assertNull(SingleInstance.decode(byteArrayOf(0xc3.toByte(),0x28)))
        assertNull(SingleInstance.decode("{\"version\":2,\"args\":[]}".toByteArray()))
        assertNull(SingleInstance.decode("{\"version\":1,\"args\":[\"relative.mp3\"]}".toByteArray()))
        assertNull(SingleInstance.decode("{\"version\":1,\"args\":[],\"other\":true}".toByteArray()))
    }

    /**
     * DESK-OS-01: an argument the app cannot open reached `require(valid(...))` in `encode` and threw out of `main`
     * before any window existed, so double-clicking a non-audio file silently failed to start Riff. What can be opened
     * is forwarded; the rest is dropped and the app starts.
     */
    @Test fun anUnopenableLaunchArgumentIsDroppedInsteadOfStoppingStartUp() {
        val file = folder.newFile("song.mp3")
        val link = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        assertEquals(listOf(file.absolutePath, link), SingleInstance.forwardable(
            listOf(file.absolutePath, "relative/song.mp3", "--data-dir", "/does/not/exist.mp3", link)))
        assertEquals(emptyList(), SingleInstance.forwardable(listOf("notes.txt")))
        // What survives is encodable, which is what start-up needs.
        assertEquals(listOf(link), SingleInstance.decode(SingleInstance.encode(SingleInstance.forwardable(listOf("notes.txt", link)))))
    }
}
