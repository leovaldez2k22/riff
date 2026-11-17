package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/** R4.21 (G51): the notice is one glass pill above the player bar, with a pink Undo where possible. */
@Composable internal fun UndoNotices(playlist:Boolean,download:Boolean,dispatch:HostCommandSink,dj:Boolean=false) {
    val action = when {
        dj -> "Undo DJ order" to { dispatch(DesktopCommand.Dj(DjAction.Undo)) }
        playlist -> "Undo playlist edit" to { dispatch(DesktopCommand.UndoPlaylistEdit) }
        download -> "Undo download removal" to { dispatch(DesktopCommand.UndoDownloadRemoval) }
        else -> null
    } ?: return
    Popup(alignment = Alignment.BottomCenter, properties = PopupProperties(focusable = false)) {
        Row(Modifier.padding(bottom = RiffDesktop.dockHeight + RiffDesktop.panelRadius)
            .height(RiffDesktop.iconTarget)
            .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Chrome, RoundedCornerShape(RiffRadius.pill))
            .padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(action.first.removePrefix("Undo "), style = RiffText.body, maxLines = 1)
            RiffText("Undo", style = RiffText.body, color = RiffColors.pink,
                modifier = Modifier.riffClickable(role = androidx.compose.ui.semantics.Role.Button,
                    label = action.first) { action.second() })
        }
    }
}
