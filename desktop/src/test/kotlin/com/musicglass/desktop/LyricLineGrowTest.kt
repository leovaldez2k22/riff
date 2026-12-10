package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals

/**
 * Owner's bug round, 10 December 2026 (FP1): the full player's sung line switched to a bigger style, re-wrapped and made
 * the lines below jump. A line now keeps its size and wrap whether or not it is sung; only a drawn scale grows it.
 */
class LyricLineGrowTest {
    private val text = "I work all night, I work all day, to pay the bills I have to pay, ain't it sad"

    private fun heightOf(active: Boolean): IntSize {
        var size = IntSize.Zero
        val scene = ImageComposeScene(900, 900, Density(1f)) {
            RiffTheme(true) {
                Column(Modifier.width(600.dp)) {
                    KaraokeText(text, emptyList(), active, { 0L }, LocalMotionPolicy.current, RiffRedesignPlayer.lyricLineStyle,
                        grow = RiffLyricsPage.activeGrow, modifier = Modifier.onSizeChanged { size = it })
                }
            }
        }
        try { repeat(30) { scene.render(it * 16_666_667L).close() } } finally { scene.close() }
        return size
    }

    @Test fun aSungLineTakesTheSameRoomAsAnUnsungOne() {
        val still = heightOf(active = false)
        val sung = heightOf(active = true)
        assertEquals(still, sung, "the sung line must not re-wrap or change height")
        assert(still.height > 0)
    }
}
