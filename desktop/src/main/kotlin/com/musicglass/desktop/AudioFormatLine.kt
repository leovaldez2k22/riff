package com.musicglass.desktop

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** The player's format line for [entryId]: the phone's stats line (app/src/plus PlayerStatsLine.kt). */
internal data class AudioFormatLine(val entryId: String, val text: String)

/** Opus, AAC, … from FFmpeg's codec name, as the phone names them. */
internal fun audioCodecName(codec: String?): String? = when {
    codec.isNullOrBlank() || codec == "unknown" || codec == "none" -> null
    codec.contains("opus") -> "Opus"
    codec.contains("aac") || codec.contains("mp4a") -> "AAC"
    codec.contains("vorbis") -> "Vorbis"
    codec == "mp3" || codec.startsWith("mp3") -> "MP3"
    codec.contains("flac") -> "FLAC"
    codec.contains("alac") -> "ALAC"
    codec.startsWith("pcm") -> "PCM"
    else -> codec.uppercase()
}

/** "Opus · 48.0 kHz · 160 kbps · Stereo" from the engine's diagnostics, or null until the main deck knows its codec. */
internal fun audioFormatLine(facts: JsonObject): AudioFormatLine? {
    fun text(key: String) = facts[key]?.jsonPrimitive?.contentOrNull
    fun number(key: String) = facts[key]?.jsonPrimitive?.intOrNull ?: 0
    val entry = text("formatEntryId") ?: return null
    val codec = audioCodecName(text("formatCodec")) ?: return null
    val parts = mutableListOf(codec)
    number("formatSampleRate").takeIf { it > 0 }?.let { parts += "%.1f kHz".format(java.util.Locale.ROOT, it / 1000f) }
    number("formatKbps").takeIf { it > 0 }?.let { parts += "$it kbps" }
    when (val channels = number("formatChannels")) { 1 -> parts += "Mono"; 2 -> parts += "Stereo"; 0 -> Unit; else -> parts += "$channels ch" }
    return AudioFormatLine(entry, parts.joinToString(" · "))
}
