package com.musicglass.desktop

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import java.io.File
import org.junit.Test
import kotlin.test.*

/** Recovery R3.2: Settings is rows with kit controls, never text toggles. */
class SettingsRowsTest {
    private class Rig(val scene:ImageComposeScene,val state:MutableState<DesktopSettings>,val sent:MutableList<DesktopCommand>) {
        var frame=0L
        suspend fun frames(){repeat(6){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000).close();yield()}}
        fun nodes():List<SemanticsNode>{
            fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
        }
        fun text(value:String)=nodes().first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{line->line.text==value}}
        fun click(value:String){
            val node=text(value);val at=node.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press,at,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,at,buttons=PointerButtons())
        }
        fun setProgress(label:String,value:Float){
            val node=nodes().first{it.config.getOrNull(SemanticsProperties.ContentDescription)?.any{line->line.toString()==label}==true}
            node.config[SemanticsActions.SetProgress].action!!.invoke(value)
        }
        fun switchCount()=nodes().count{it.config.getOrNull(SemanticsProperties.Role)==Role.Switch}
    }
    private fun withRig(section:SettingsSection,initial:DesktopSettings=DesktopSettings(),block:suspend (Rig)->Unit)=withOffscreenUi {ui->
        val state=mutableStateOf(initial);val sent=mutableListOf<DesktopCommand>()
        val scene=ImageComposeScene(1100,1400,Density(1f),ui){RiffTheme(true){
            RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){
                SettingsStage(state.value,{sent+=it},initialSection=section)
            }
        }}
        val rig=Rig(scene,state,sent)
        try{block(rig)}finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun appearanceRowsAreSingleSwitchesAndDispatch()=withRig(SettingsSection.Appearance){r->
        r.frames()
        assertEquals(5,r.switchCount(),"Frosted glass, use accent, visualizer, reduced motion, mood filters; blur lives in Lyrics")
        r.click("Reduced motion");r.frames()
        assertTrue(DesktopCommand.SetReducedMotion(true) in r.sent)
        r.click("Frosted glass");r.frames()
        assertTrue(DesktopCommand.SetFrostedGlass(false) in r.sent)
    }

    /** Overnight walk, 22 November 2026: About named the platform but never the version. */
    @Test fun aboutShowsTheVersion()=withRig(SettingsSection.About){r->
        r.frames()
        val version=checkNotNull(DesktopBuildIdentity.version()){"the build's version resource"}
        val text=r.scene.renderedText()
        // Overnight wireframe, 22 November 2026: the name and version lead the Riff card, the platform under them.
        assertTrue("${DesktopBuildIdentity.displayName} $version" in text&&"Windows 11 x64" in text,"the version and the platform: $text")
    }

    /** Owner, 19 November 2026: the phone's rules, so no cache-size slider; the page says what happens instead. */
    @Test fun streamingExplainsWholeSongLoadingAndTheFreeSpaceRule()=withRig(SettingsSection.Playback){r->
        r.frames()
        val text=r.scene.renderedText().joinToString(" ")
        assertFalse("Stream cache" in text,"no cache-size slider: $text")
        assertTrue("load whole in the background" in text,"whole-song loading is explained: $text")
        assertTrue("leaves 2 GB free" in text,"the free-space rule is explained: $text")
    }

    @Test fun glassIntensityAtTheEndDispatchesOneHundredAndFiftyPercent()=withRig(SettingsSection.Appearance){r->
        r.frames()
        r.setProgress("Glass intensity",1.5f);r.frames()
        assertEquals(DesktopCommand.SetGlassIntensity(1.5f),r.sent.last())
    }

    @Test fun frostIntensityShowsOnlyWhileFrostedGlassIsOn() {
        withRig(SettingsSection.Appearance,DesktopSettings(frostedGlass=true)){r->
            r.frames();assertTrue(r.scene.renderedText().contains("Frost intensity"))
        }
        withRig(SettingsSection.Appearance,DesktopSettings(frostedGlass=false)){r->
            r.frames();assertFalse(r.scene.renderedText().contains("Frost intensity"))
        }
    }

    @Test fun theStageHasNoTextTogglesAndNoDataAction() {
        val source=File("src/main/kotlin/com/musicglass/desktop/ui/screens/SettingsStage.kt").readText()
        assertFalse(source.contains(": On\""));assertFalse(source.contains(": Off\""));assertFalse(source.contains("DataAction"))
    }
}
