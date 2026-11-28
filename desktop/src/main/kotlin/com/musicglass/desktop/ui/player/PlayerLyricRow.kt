package com.musicglass.desktop

/**
 * Owner, 20 November (bug 8): the player's one lyric line follows the phone's rules (app PlayerLyricLine.kt). What the
 * row shows at a moment: the line being sung; between lines, the last one sung (dimmed) until the next one starts, or
 * the first to come before any; the three dots through an instrumental stretch; the first line of untimed lyrics. No
 * row at all for no lyrics or an instrumental song; the desktop never writes "No lyrics" there.
 */
internal sealed interface PlayerLyricRow {
    /** [parts] are the line's word timings while it is being sung (owner, 22 November 2026: it lights word by word). */
    data class Line(val text: String, val past: Boolean, val parts: List<LyricPart> = emptyList()) : PlayerLyricRow
    data class Gap(val progress: Float) : PlayerLyricRow
}

/** A song's lyrics made ready once for the row; [rowAt] then allocates only the row it returns. */
internal class PlayerLyrics private constructor(val timed: Boolean, private val first: String, private val lines: List<LyricLine>) {
    companion object {
        fun of(document: LyricsDocument?): PlayerLyrics? {
            if (document == null || document.instrumental) return null
            val first = document.lines.firstOrNull { it.text.isNotBlank() } ?: return null
            return PlayerLyrics(document.timed, first.text, if (document.timed) withInstrumentalGaps(document.lines) else emptyList())
        }
    }

    fun rowAt(atMs: Long): PlayerLyricRow {
        if (!timed) return PlayerLyricRow.Line(first, past = false)
        lines.firstOrNull { it.gap && atMs >= it.startMs && atMs < it.endMs }?.let {
            return PlayerLyricRow.Gap(((atMs - it.startMs).toFloat() / (it.endMs - it.startMs).coerceAtLeast(1)).coerceIn(0f, 1f))
        }
        val active = activeLyricLine(lines, atMs)
        if (active >= 0 && !lines[active].gap && lines[active].text.isNotBlank()) return PlayerLyricRow.Line(lines[active].text, past = false, parts = lines[active].parts)
        val last = lines.lastOrNull { !it.gap && it.text.isNotBlank() && it.startMs in 0..atMs }
        return PlayerLyricRow.Line(last?.text ?: first, past = true)
    }
}
