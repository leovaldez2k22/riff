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
}
