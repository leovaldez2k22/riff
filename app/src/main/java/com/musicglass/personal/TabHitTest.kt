package com.musicglass.personal

/** Converts a physical touch coordinate to the logical tab order in either layout direction. */
internal object TabHitTest {
    fun indexAt(x: Float, width: Float, searchWidth: Float, gap: Float,
        rightToLeft: Boolean, tabs: Int = 4): Int {
        val mainWidth = (width - searchWidth - gap).coerceAtLeast(0f)
        if (mainWidth <= 0f) return tabs
        val logicalX = if (rightToLeft) width - x else x
        if (logicalX >= mainWidth + gap / 2f) return tabs
        return ((logicalX.coerceIn(0f, mainWidth - .001f) / mainWidth) * tabs)
            .toInt().coerceIn(0, tabs - 1)
    }
}
