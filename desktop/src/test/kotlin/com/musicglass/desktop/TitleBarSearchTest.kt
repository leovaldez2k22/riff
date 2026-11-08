@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.*

class TitleBarSearchTest {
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
