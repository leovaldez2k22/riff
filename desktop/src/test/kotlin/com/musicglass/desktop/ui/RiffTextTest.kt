package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class RiffTextTest {
    @get:Rule val temporary=TemporaryFolder()
    @Test fun longTitleStaysOneLineAndEllipsizesAtBothScales() {
        val previous=OffscreenGallery.output
        try {
            OffscreenGallery.output=java.io.File("../artifacts/desktop/phase5/text-probe")
            for(scale in listOf(1f,1.5f)) {
                var layout:TextLayoutResult?=null
                OffscreenGallery.renderScreen("long-title",IntSize(200,100),scale) {
                    Box(Modifier.width(120.dp)) {RiffText("a".repeat(300),style=RiffText.rowTitle,onTextLayout={layout=it})}
                }
                val result=assertNotNull(layout);assertEquals(1,result.lineCount);assertTrue(result.hasVisualOverflow && result.getLineEnd(0,visibleEnd=true)<300,"scale=$scale width=${result.size.width} overflow=${result.hasVisualOverflow} end=${result.getLineEnd(0,visibleEnd=true)}")
            }
        }finally {OffscreenGallery.output=previous}
    }
}
