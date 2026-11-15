package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.focusable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable internal fun RiffShortcutHelp(onDismiss:()->Unit) {
    val focus=remember {FocusRequester()}
    Popup(alignment=Alignment.Center,onDismissRequest=onDismiss,properties=PopupProperties(focusable=true)) {
        Column(Modifier.width(RiffDesktop.shortcutHelpWidth).heightIn(max=RiffDesktop.shortcutHelpMaxHeight).riffGlass(GlassRole.Menu,RiffRadius.card).padding(RiffSpace.section)
            .focusRequester(focus).focusable().onPreviewKeyEvent {event->
                if(event.type==KeyEventType.KeyDown&&(event.key==Key.Escape||event.key==Key.F1)){onDismiss();true}else false
            }) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                RiffText("Keyboard shortcuts",style=RiffText.sectionHeading,modifier=Modifier.weight(1f))
                RiffIconButton(RiffIcons.Close,"Close shortcuts",onClick=onDismiss)
            }
            Spacer(Modifier.height(RiffSpace.rowGap))
            RiffLazyColumn(verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)) {
                val rows=ShortcutRegistry.helpRows()
                items(rows.size){index->val (label,keys)=rows[index]
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.section)) {
                        RiffText(label,style=RiffText.body,modifier=Modifier.weight(1f))
                        RiffText(keys,style=RiffText.subtitle,color=RiffColors.muted)
                    }
                }
            }
        }
        LaunchedEffect(Unit){focus.requestFocus()}
    }
}
