package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group

/**
 * 0.50.0 Phase 2.2 (T4.2): Riff's own two-tone icons for the player's bottom row and the output menu, ported from
 * `app/src/main/java/com/musicglass/personal/PlayerIcons.kt`. Round lines on a 32-unit grid with a soft fill of the same
 * colour, so one tint colours the whole icon. The paths are those of `docs/prototypes/0.46.0/player-icons.html`; a "~" in
 * front mirrors a path, for the second earphone.
 */
internal object PlayerIcons {
    val Lyrics: ImageVector by lazy {
        playerIcon("Lyrics", bodies = listOf("M9.5 4.5h13A5.5 5.5 0 0 1 28 10v7.5a5.5 5.5 0 0 1-5.5 5.5H16l-4.9 4.1c-0.8 0.7-2 0.1-2-0.9V23A5.5 5.5 0 0 1 4 17.5V10a5.5 5.5 0 0 1 5.5-5.5z"),
            solids = listOf("M14.6 9.6c-2.6 0.8-4.1 2.6-4.1 5 0 1.7 1 2.9 2.5 2.9 1.3 0 2.3-1 2.3-2.2s-0.9-2.1-2.1-2.2c0.2-0.8 0.8-1.5 1.9-2z", "M21.3 9.6c-2.6 0.8-4.1 2.6-4.1 5 0 1.7 1 2.9 2.5 2.9 1.3 0 2.3-1 2.3-2.2s-0.9-2.1-2.1-2.2c0.2-0.8 0.8-1.5 1.9-2z"))
    }
    val Queue: ImageVector by lazy {
        playerIcon("Queue", bodies = listOf("M7 4.5h5A3 3 0 0 1 15 7.5v5a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3v-5a3 3 0 0 1 3-3z", "M6.5 20.5h2.5a2.5 2.5 0 0 1 2.5 2.5v2A2.5 2.5 0 0 1 9 27.5H6.5A2.5 2.5 0 0 1 4 25v-2a2.5 2.5 0 0 1 2.5-2.5z"),
            lines = listOf("M19.5 8H28", "M19.5 12.5h5", "M16 24h12"))
    }
    val Phone: ImageVector by lazy {
        playerIcon("Phone", bodies = listOf("M13 3.5h6A3.5 3.5 0 0 1 22.5 7v18a3.5 3.5 0 0 1-3.5 3.5h-6A3.5 3.5 0 0 1 9.5 25V7A3.5 3.5 0 0 1 13 3.5z"),
            lines = listOf("M26.2 12.2c1.5 2.3 1.5 5.3 0 7.6", "M5.8 12.2c-1.5 2.3-1.5 5.3 0 7.6"),
            details = listOf("M14.7 7.5h2.6", "M14 24.5h4"))
    }
    val Speaker: ImageVector by lazy {
        playerIcon("Speaker", bodies = listOf("M12.5 3.5h7A4.5 4.5 0 0 1 24 8v16a4.5 4.5 0 0 1-4.5 4.5h-7A4.5 4.5 0 0 1 8 24V8a4.5 4.5 0 0 1 4.5-4.5z"),
            details = listOf("M16 14.5a4.7 4.7 0 1 1 0 9.4 4.7 4.7 0 0 1 0-9.4z"),
            solids = listOf("M16 7.2a1.7 1.7 0 1 1 0 3.4 1.7 1.7 0 0 1 0-3.4z", "M16 17.7a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3z"))
    }
    val Headphones: ImageVector by lazy {
        playerIcon("Headphones", bodies = listOf("M6.8 17.5h0.7a2.8 2.8 0 0 1 2.8 2.8v4.9a2.8 2.8 0 0 1-2.8 2.8h-0.7A2.8 2.8 0 0 1 4 25.2v-4.9a2.8 2.8 0 0 1 2.8-2.8z", "~M6.8 17.5h0.7a2.8 2.8 0 0 1 2.8 2.8v4.9a2.8 2.8 0 0 1-2.8 2.8h-0.7A2.8 2.8 0 0 1 4 25.2v-4.9a2.8 2.8 0 0 1 2.8-2.8z"),
            lines = listOf("M5.2 18v-2.7a10.8 10.8 0 0 1 21.6 0V18"),
            band = "M11.2 6.2a10.4 10.4 0 0 1 9.6 0")
    }
    val WirelessEarphones: ImageVector by lazy {
        playerIcon("WirelessEarphones", bodies = listOf("M14.2 9.3v16.8a2.1 2.1 0 0 1-4.2 0V15.7l-0.9 0.1A6 6 0 0 1 3 9.8c0-3.4 2.7-6 6-6a5.4 5.4 0 0 1 5.2 5.5z", "~M14.2 9.3v16.8a2.1 2.1 0 0 1-4.2 0V15.7l-0.9 0.1A6 6 0 0 1 3 9.8c0-3.4 2.7-6 6-6a5.4 5.4 0 0 1 5.2 5.5z"),
            details = listOf("M6.7 8.3v3", "~M6.7 8.3v3"))
    }
    val WiredEarphones: ImageVector by lazy {
        playerIcon("WiredEarphones", bodies = listOf("M15.2 9.8v7.7a2.1 2.1 0 0 1-4.2 0v-1.4l-1 0.1A6.3 6.3 0 0 1 3.5 9.9c0-3.6 2.8-6.4 6.2-6.4a5.6 5.6 0 0 1 5.5 6.3z", "M22.8 10.5h2.4a1.8 1.8 0 0 1 1.8 1.8v5.2a1.8 1.8 0 0 1-1.8 1.8h-2.4a1.8 1.8 0 0 1-1.8-1.8v-5.2a1.8 1.8 0 0 1 1.8-1.8z"),
            lines = listOf("M13.1 20.5v2.6a5.45 5.45 0 0 0 10.9 0v-3", "M24 9.5V4.6"),
            details = listOf("M7.3 8.5v3"))
    }
    val Laptop: ImageVector by lazy {
        playerIcon("Laptop", bodies = listOf("M8.5 6h15A2.5 2.5 0 0 1 26 8.5v10.7H6V8.5A2.5 2.5 0 0 1 8.5 6z"),
            lines = listOf("M3.5 24.5h25"))
    }
    val Tv: ImageVector by lazy {
        playerIcon("Tv", bodies = listOf("M7 5.5h18A3.5 3.5 0 0 1 28.5 9v10a3.5 3.5 0 0 1-3.5 3.5H7A3.5 3.5 0 0 1 3.5 19V9A3.5 3.5 0 0 1 7 5.5z"),
            lines = listOf("M11 27.5h10"))
    }
    val Cast: ImageVector by lazy {
        playerIcon("Cast", lines = listOf("M4 11V9.5A3.5 3.5 0 0 1 7.5 6h17A3.5 3.5 0 0 1 28 9.5v13a3.5 3.5 0 0 1-3.5 3.5H19", "M4 16.2A9.8 9.8 0 0 1 13.8 26", "M4 21a5 5 0 0 1 5 5"),
            solids = listOf("M4 24.3A1.7 1.7 0 0 1 5.7 26H4z"),
            fill = "M4 11V9.5A3.5 3.5 0 0 1 7.5 6h17A3.5 3.5 0 0 1 28 9.5v13a3.5 3.5 0 0 1-3.5 3.5H19A15 15 0 0 0 4 11z")
    }
}

private const val GRID = 32f
private const val LINE = 2.2f
private const val DETAIL_LINE = 2f
private const val BAND_LINE = 4.6f
private const val SOFT = .34f
private const val SOFT_SCREEN = .3f
private val ink = SolidColor(Color.Black)

/** [bodies] are shapes with a soft fill and an edge; [details] are thinner lines, [solids] are full, [band] is the headphones' thick top. */
private fun playerIcon(name: String, bodies: List<String> = emptyList(), lines: List<String> = emptyList(), details: List<String> = emptyList(),
    solids: List<String> = emptyList(), band: String? = null, fill: String? = null): ImageVector =
    ImageVector.Builder("Player.$name", RiffSpace.icon, RiffSpace.icon, GRID, GRID).apply {
        fun draw(path: String, add: ImageVector.Builder.(List<PathNode>) -> Unit) {
            val mirrored = path.startsWith("~")
            val nodes = PathParser().parsePathString(if (mirrored) path.substring(1) else path).toNodes()
            if (mirrored) { group(scaleX = -1f, pivotX = GRID / 2f) { add(nodes) } } else { add(nodes) }
        }
        fun stroke(path: String, width: Float) = draw(path) { addPath(it, stroke = ink, strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
        bodies.forEach { path -> draw(path) { addPath(it, fill = ink, fillAlpha = SOFT) } }
        fill?.let { path -> draw(path) { addPath(it, fill = ink, fillAlpha = SOFT_SCREEN) } }
        (bodies + lines).forEach { stroke(it, LINE) }
        details.forEach { stroke(it, DETAIL_LINE) }
        band?.let { stroke(it, BAND_LINE) }
        solids.forEach { path -> draw(path) { addPath(it, fill = ink) } }
    }.build()
