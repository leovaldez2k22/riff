@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.*

class TitleBarSearchTest {
    private fun nodes(scene:ImageComposeScene):List<SemanticsNode>{
        fun walk(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap{walk(it.rootSemanticsNode)}
    }
    private fun described(scene:ImageComposeScene,description:String):SemanticsNode=nodes(scene).first{
        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any{line->line.toString()==description}
    }
    private fun has(scene:ImageComposeScene,description:String)=nodes(scene).any{
        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any{line->line.toString()==description}
    }
    private fun disabled(scene:ImageComposeScene,description:String):Boolean{
        val bounds=described(scene,description).boundsInRoot
        return nodes(scene).any{it.boundsInRoot==bounds&&SemanticsProperties.Disabled in it.config}
    }
    private fun click(scene:ImageComposeScene,description:String){
        val at=described(scene,description).boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Press,at,buttons=PointerButtons(isPrimaryPressed=true))
        scene.sendPointerEvent(PointerEventType.Release,at,buttons=PointerButtons())
    }

    /** Recovery R3.10 (finding F6): Back and Forward are visible history controls, disabled when there is nowhere to go. */
    @Test fun backAndForwardAreDisabledUntilThereIsHistoryAndThenSendTheirAction()=withOffscreenUi{ui->
        val sent=mutableListOf<CaptionAction>()
        var caption:java.awt.Rectangle?=null
        fun scene(state:TitleBarState)=ImageComposeScene(1100,300,Density(1f),ui){
            RiffTheme(true){TitleBar(state,{sent+=it},onCaptionBounds={caption=it})}
        }
        fun frames(scene:ImageComposeScene){repeat(6){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close()}}

        val fresh=scene(TitleBarState("Home",false,false))
        try{
            frames(fresh)
            assertTrue(has(fresh,"Back")&&has(fresh,"Forward"),"both history buttons are drawn")
            assertTrue(disabled(fresh,"Back")&&disabled(fresh,"Forward"),"both are disabled with no history")
            click(fresh,"Back");frames(fresh);assertTrue(sent.isEmpty(),"a disabled Back sends nothing: $sent")
            val forwardRight=described(fresh,"Forward").boundsInRoot.right
            val dragLeft=caption?.x?.toFloat()?:-1f
            assertTrue(dragLeft>=forwardRight,"the drag area starts after Forward: $dragLeft vs $forwardRight")
        }finally{fresh.close()}

        val backOnly=scene(TitleBarState("Search",false,false,canGoBack=true))
        try{
            frames(backOnly)
            assertFalse(disabled(backOnly,"Back"),"Back can act with history")
            assertTrue(disabled(backOnly,"Forward"),"Forward still cannot")
            click(backOnly,"Back");frames(backOnly)
            assertEquals(listOf(CaptionAction.Back),sent,"Back sends CaptionAction.Back")
        }finally{backOnly.close()}

        sent.clear()
        val forwardOnly=scene(TitleBarState("Home",false,false,canGoForward=true))
        try{
            frames(forwardOnly)
            click(forwardOnly,"Forward");frames(forwardOnly)
            assertEquals(listOf(CaptionAction.Forward),sent,"Forward sends CaptionAction.Forward")
        }finally{forwardOnly.close()}

        val mini=scene(TitleBarState("Mini player",true,false,canGoBack=true,canGoForward=true))
        try{
            frames(mini)
            assertFalse(has(mini,"Back")||has(mini,"Forward"),"mini mode has no history buttons")
        }finally{mini.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun arrowsAndEnterActivateSuggestionsInTitleFieldWithoutSubmittingStaleText() {
        val queries=mutableListOf<String>();val cards=mutableListOf<ProviderHomeCard>();var submits=0
        val card=ProviderHomeCard("Result","Artist",null,videoId="abcdefghijk")
        val focus=FocusRequester()
        val scene=ImageComposeScene(1100,300,Density(1f),Dispatchers.Unconfined) {
            RiffTheme(true){TitleBar(TitleBarState("Search",false,false,"typed"),{},onSubmit={submits++},searchFocus=focus,onSearchQuery={queries+=it},suggestions=SearchSuggestions(listOf("suggested"),listOf(card)),onSuggestion={cards+=it})}
            LaunchedEffect(Unit){focus.requestFocus()}
        }
        fun frames(){repeat(5){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close()}}
        fun key(value:Key){scene.sendKeyEvent(KeyEvent(key=value,type=KeyEventType.KeyDown))}
        try {
            frames();key(Key.DirectionDown);frames();key(Key.Enter)
            assertEquals(listOf("suggested"),queries);assertEquals(0,submits)
            key(Key.DirectionDown);frames();key(Key.Enter)
            assertEquals(listOf(card),cards);assertEquals(0,submits)
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
