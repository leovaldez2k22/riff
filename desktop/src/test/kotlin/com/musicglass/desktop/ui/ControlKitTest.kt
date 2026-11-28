@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

/** Recovery R3.1: the control kit's behaviour, through the same offscreen scene the other UI tests use. */
class ControlKitTest {
    private class Rig(val scene:ImageComposeScene) {
        var frame=0L
        suspend fun frames(){repeat(10){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();delay(10)}}
        fun nodes():List<SemanticsNode>{
            fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
        }
        fun tag(value:String)=nodes().first{it.config.getOrNull(SemanticsProperties.TestTag)==value}
        fun text(value:String)=nodes().first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{line->line.text==value}}
        fun click(node:SemanticsNode){
            val at=node.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press,at,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,at,buttons=PointerButtons())
        }
        fun key(value:Key){
            scene.sendKeyEvent(KeyEvent(value,KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(value,KeyEventType.KeyUp))
        }
    }
    private fun withRig(content:@Composable ()->Unit, block:suspend (Rig)->Unit)=withOffscreenUi {ui->
        val scene=ImageComposeScene(560,480,Density(1f),ui){RiffTheme(true){
            CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){Column{content()}}
        }}
        try{block(Rig(scene))}finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun aButtonClicksOnceAndADisabledOneDoesNot() {
        val clicks=java.util.concurrent.atomic.AtomicInteger()
        withRig({
            Column {
                RiffButton("Go",{clicks.incrementAndGet()},Modifier.testTag("go"))
                RiffButton("Off",{clicks.incrementAndGet()},Modifier.testTag("off"),enabled=false)
            }
        }){r->
            r.frames()
            r.click(r.tag("go"));r.frames()
            assertEquals(1,clicks.get(),"one click calls once")
            r.click(r.tag("off"));r.frames()
            assertEquals(1,clicks.get(),"a disabled button does not click")
            assertNotNull(r.tag("off").config.getOrNull(SemanticsProperties.Disabled))
        }
    }

    @Test fun aChipSaysWhetherItIsSelected()=withRig({
        RiffChip("Chosen",true,{},Modifier.testTag("chip"))
    }){r->
        r.frames()
        assertEquals(true,r.tag("chip").config.getOrNull(SemanticsProperties.Selected))
        assertEquals(Role.Checkbox,r.tag("chip").config.getOrNull(SemanticsProperties.Role))
    }

    @Test fun theChipGroupHasOneRadioAndTheRightArrowMovesIt() {
        var moved=-1
        withRig({
            var selected by mutableStateOf(0)
            val focus=remember{FocusRequester()}
            RiffChipGroup(listOf("One","Two","Three"),selected,{moved=it;selected=it},Modifier.testTag("group").focusRequester(focus))
            LaunchedEffect(Unit){focus.requestFocus()}
        }){r->
            r.frames()
            assertEquals(1,r.nodes().count{it.config.getOrNull(SemanticsProperties.Role)==Role.RadioButton&&it.config.getOrNull(SemanticsProperties.Selected)==true})
            r.key(Key.Tab);r.frames()
            r.key(Key.DirectionRight);r.frames()
            assertEquals(1,moved,"the next chip was chosen")
            assertEquals(1,r.nodes().count{it.config.getOrNull(SemanticsProperties.Selected)==true&&it.config.getOrNull(SemanticsProperties.Role)==Role.RadioButton},"exactly one stays selected")
        }
    }

    @Test fun theSwitchRowIsTheOnlySwitchAndToggles() {
        val on=mutableStateOf(false)
        withRig({
            RiffSwitchRow("Wifi",on.value,{on.value=it},Modifier.testTag("row"),description="Sync over wifi")
        }){r->
            r.frames()
            assertEquals(1,r.nodes().count{it.config.getOrNull(SemanticsProperties.Role)==Role.Switch},"the drawn switch has no semantics of its own")
            assertEquals(ToggleableState.Off,r.tag("row").config.getOrNull(SemanticsProperties.ToggleableState))
            r.click(r.text("Wifi"));r.frames()
            assertTrue(on.value,"a click toggles the row")
            assertEquals(ToggleableState.On,r.tag("row").config.getOrNull(SemanticsProperties.ToggleableState))
        }
    }

    @Test fun theSliderStepsEndsAndClamps() {
        val value=mutableStateOf(30f)
        withRig({
            RiffSlider("Volume",value.value,0f..100f,{value.value=it},Modifier.testTag("slider"))
        }){r->
            r.frames()
            val info=assertNotNull(r.tag("slider").config.getOrNull(SemanticsProperties.ProgressBarRangeInfo))
            assertEquals(30f,info.current);assertEquals(0f,info.range.start);assertEquals(100f,info.range.endInclusive)
            r.key(Key.Tab);r.frames()
            r.key(Key.DirectionRight);r.frames()
            assertEquals(31f,value.value,"Right steps by the default step")
            r.key(Key.MoveEnd);r.frames()
            assertEquals(100f,value.value,"End goes to the maximum")
            r.key(Key.DirectionRight);r.frames()
            assertEquals(100f,value.value,"an out-of-range step is clamped")
        }
    }

    /** As on the phone (Q18-033): a screen reader says the value the slider shows, not a bare percentage. */
    @Test fun theSliderSaysItsValue() {
        withRig({
            RiffSlider("Glass intensity",1.5f,0f..1.5f,{},Modifier.testTag("slider"),valueText={"${(it*100).toInt()} %"})
        }){r->
            r.frames()
            val node=r.tag("slider")
            assertEquals("150 %",node.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(listOf("Glass intensity"),node.config.getOrNull(SemanticsProperties.ContentDescription))
        }
    }

    @Test fun equalizerAxesSpeakDecibelsAndSides() {
        assertEquals("plus 3.5 decibels",spokenGain(3.5f))
        assertEquals("minus 12 decibels",spokenGain(-12f))
        assertEquals("0 decibels",spokenGain(.04f))
        assertEquals("Centre",spokenBalance(0f))
        assertEquals("Left 40 percent",spokenBalance(-.4f))
        assertEquals("Right 100 percent",spokenBalance(1f))
    }

    @Test fun theSegmentedRowReportsTheChosenIndex()=withRig({
        var chosen by mutableStateOf(0)
        RiffSegmentedRow("Quality",listOf("Low","High","Lossless"),chosen,{chosen=it},"kit_seg")
    }){r->
        r.frames()
        r.click(r.tag("kit_seg_1"));r.frames()
        assertEquals(1,r.nodes().count{it.config.getOrNull(SemanticsProperties.Selected)==true},"the second segment is chosen")
    }
}
