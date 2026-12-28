package com.musicglass.personal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes

/**
 * Riff's two-tone icon family for the bottom navigation bar and wide-screen rail (0.50.0 rc4, owner approved Direction A).
 * Shares the 32-unit grid, 2.2 round strokes and 34 % soft fill of [PlayerIcons], so one tint colours the whole icon
 * across resting white tabs and Kyant's magnified pink lens.
 */
internal object NavIcons {
    val Home: ImageVector by lazy {
        navIcon("Home",
            bodies = listOf("M6 14.8c0-1 0.4-1.9 1.1-2.5l7.3-6.7a2.4 2.4 0 0 1 3.2 0l7.3 6.7c0.7 0.6 1.1 1.5 1.1 2.5v8.7A3.5 3.5 0 0 1 22.5 27h-13A3.5 3.5 0 0 1 6 23.5z"),
            solids = listOf("M13.5 26.8v-5.6a2.5 2.5 0 0 1 5 0v5.6z"))
    }
    val Podcasts: ImageVector by lazy {
        navIcon("Podcasts",
            bodies = listOf("M16 4.2a4.5 4.5 0 0 1 4.5 4.5v5a4.5 4.5 0 0 1-9 0v-5A4.5 4.5 0 0 1 16 4.2z"),
            lines = listOf("M7.8 13.8a8.2 8.2 0 0 0 16.4 0", "M16 22v5.2", "M11.4 27.2h9.2"),
            details = listOf("M14.2 9.5h3.6", "M14.2 13h3.6"))
    }
    val Radio: ImageVector by lazy {
        navIcon("Radio",
            bodies = listOf("M8.2 11.2h15.6a4 4 0 0 1 4 4v7a4 4 0 0 1-4 4H8.2a4 4 0 0 1-4-4v-7a4 4 0 0 1 4-4z"),
            lines = listOf("M9.2 11.2L21.6 4.8"),
            details = listOf("M8.5 16.5h5.5", "M8.5 20.9h5.5"),
            solids = listOf("M21.4 15.7a3 3 0 1 1 0 6 3 3 0 0 1 0-6z"))
    }
    val Library: ImageVector by lazy {
        navIcon("Library",
            secondaryFills = listOf("M21.2 9.2a6.8 6.8 0 0 1 0 13.6z"),
            bodies = listOf("M7.7 6.8h10a3.5 3.5 0 0 1 3.5 3.5v11.4a3.5 3.5 0 0 1-3.5 3.5h-10a3.5 3.5 0 0 1-3.5-3.5V10.3a3.5 3.5 0 0 1 3.5-3.5z"),
            lines = listOf("M21.2 9.2a6.8 6.8 0 0 1 0 13.6"),
            details = listOf("M21.2 13.3a2.7 2.7 0 0 1 0 5.4", "M13.4 19.2V11.8l3.2-1"),
            solids = listOf("M11.5 17.1a2.1 2.1 0 1 1 0 4.2 2.1 2.1 0 0 1 0-4.2z"))
    }
    val Search: ImageVector by lazy {
        navIcon("Search",
            bodies = listOf("M14.2 5.4a8.8 8.8 0 1 1 0 17.6 8.8 8.8 0 0 1 0-17.6z"),
            lines = listOf("M20.6 20.6l6.2 6.2"),
            details = listOf("M9.6 12.6a4.9 4.9 0 0 1 3-3"))
    }

    fun forTab(name: String): ImageVector = when (name) {
        "Home" -> Home
        "Podcasts" -> Podcasts
        "Radio" -> Radio
        "Library" -> Library
        else -> Search
    }
}

private const val NAV_GRID = 32f
private const val NAV_LINE = 2.2f
private const val NAV_DETAIL_LINE = 2f
private const val NAV_SOFT = .34f
private const val NAV_SECONDARY_SOFT = .22f
private val navInk = SolidColor(Color.Black)

internal fun navIcon(
    name: String,
    bodies: List<String> = emptyList(),
    secondaryFills: List<String> = emptyList(),
    lines: List<String> = emptyList(),
    details: List<String> = emptyList(),
    solids: List<String> = emptyList(),
): ImageVector = ImageVector.Builder("Nav.$name", RiffSpace.icon, RiffSpace.icon, NAV_GRID, NAV_GRID).apply {
    fun stroke(path: String, width: Float) = addPath(
        addPathNodes(path),
        stroke = navInk,
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
    secondaryFills.forEach { addPath(addPathNodes(it), fill = navInk, fillAlpha = NAV_SECONDARY_SOFT) }
    bodies.forEach { addPath(addPathNodes(it), fill = navInk, fillAlpha = NAV_SOFT) }
    (bodies + lines).forEach { stroke(it, NAV_LINE) }
    details.forEach { stroke(it, NAV_DETAIL_LINE) }
    solids.forEach { addPath(addPathNodes(it), fill = navInk) }
}.build()
