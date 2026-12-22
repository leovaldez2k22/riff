package com.musicglass.desktop

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/**
 * N4/M9 (22 December 2026): the text of a file another program saved. Notepad's "Unicode" and UTF-8 files say what they
 * are at the start; anything else is UTF-8 if it reads as UTF-8, and otherwise this PC's older Windows format, which is
 * what Excel's plain "CSV" and many .lrc files use. Reading those as UTF-8 lost every accented letter.
 */
internal fun decodeTextFile(bytes: ByteArray, windows: Charset = WINDOWS_TEXT): String {
    fun starts(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
    return when {
        starts(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        starts(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        starts(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, windows)
        }
    }
}

/** The PC's own legacy code page (Windows-1252 in the West, Shift JIS in Japan); 1252 where Windows is set to UTF-8. */
private val WINDOWS_TEXT: Charset = runCatching { Charset.forName(System.getProperty("native.encoding")) }.getOrNull()
    ?.takeIf { it != Charsets.UTF_8 && it != Charsets.US_ASCII } ?: Charset.forName("windows-1252")

/** [file], or the first free "name (2)" beside it, so an export never takes the place of a file already there (N5, N6). */
internal fun freeFile(file: File): File {
    if (!file.exists()) return file
    val extension = file.extension.let { if (it.isEmpty()) "" else ".$it" }
    return generateSequence(2) { it + 1 }.map { File(file.absoluteFile.parentFile, "${file.nameWithoutExtension} ($it)$extension") }.first { !it.exists() }
}
