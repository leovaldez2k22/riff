package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected

/**
 * Recovery R3.8: [enabled] keeps a control in place when it cannot act, so the transport cluster never moves at the ends
 * of the queue. A disabled button is muted, does not click and reports itself disabled, but still shows its tooltip.
 */
@Composable internal fun RiffIconButton(icon:ImageVector,label:String,shortcut:String?=null,selected:Boolean=false,modifier:Modifier=Modifier,enabled:Boolean=true,fadeDisabled:Boolean=true,onClick:()->Unit) {
    RiffTooltip(label,shortcut) {
        Box(modifier.sizeIn(minWidth=RiffDesktop.iconTarget,minHeight=RiffDesktop.iconTarget)
            .riffClickable(enabled=enabled,role=Role.Button,label=label,hover=HoverKind.Icon,onClick=onClick)
            .semantics {this.selected=selected;if(!enabled)disabled()},contentAlignment=Alignment.Center) {
            RiffIcon(icon,label,tint=when{!enabled&&fadeDisabled->RiffColors.muted.copy(alpha=RiffOpacity.quiet);selected->LocalAccent.current;else->RiffColors.muted})
        }
    }
}
