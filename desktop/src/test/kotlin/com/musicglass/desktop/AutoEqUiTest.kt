package com.musicglass.desktop
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*
class AutoEqUiTest {
    @Test fun headphoneCardExistsOnlyOnManualTab()=withOffscreenUi {ui->
        for(mode in EqMode.entries){val scene=ImageComposeScene(1280,1000,Density(1f),ui){RiffTheme(true){CanonicalEqualizerControls(EqualizerConfig(mode=mode),null,{}, {}, {})}}
            try{repeat(6){Snapshot.sendApplyNotifications();scene.render(it*16000000L).close();delay(10)}
                assertEquals(mode==EqMode.Manual,scene.renderedText().contains("Headphone profile"))
            }finally{scene.close()}}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun searchCreditsTheMeasurerAndApplySendsThePreviewedFit()=withOffscreenUi {ui->
        var selected:AutoEqFit?=null
        val scene=ImageComposeScene(1280,1400,Density(1f),ui){RiffTheme(true){HeadphoneProfileCard(EqualizerConfig(),null,{selected=it},{},"sennheiser hd 600",{null})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000L).close();delay(10)}}
        fun nodes():List<SemanticsNode>{fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}}
        suspend fun click(n:SemanticsNode){scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());frames()}
        try{frames();repeat(100){if(nodes().none{it.config.getOrNull(SemanticsProperties.TestTag)=="headphone_profile_match"})frames()}
            click(nodes().first{it.config.getOrNull(SemanticsProperties.TestTag)=="headphone_profile_match"})
            assertTrue(scene.renderedText().any{it.contains("Measured by oratory1990")});assertTrue(scene.renderedText().any{it.contains("RMS error")})
            click(nodes().first{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Apply headphone profile")})
            assertEquals("Sennheiser HD 600 · oratory1990",selected?.name)
        }finally{scene.close()}
    }
}
