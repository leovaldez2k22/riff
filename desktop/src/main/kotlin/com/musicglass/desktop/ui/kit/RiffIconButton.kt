package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected

@Composable internal fun RiffIconButton(icon:ImageVector,label:String,shortcut:String?=null,selected:Boolean=false,modifier:Modifier=Modifier,onClick:()->Unit) {
    RiffTooltip(label,shortcut) {
        Box(modifier.sizeIn(minWidth=RiffDesktop.iconTarget,minHeight=RiffDesktop.iconTarget).riffClickable(role=Role.Button,label=label,onClick=onClick).semantics {this.selected=selected},contentAlignment=Alignment.Center) {
            RiffIcon(icon,label,tint=if(selected)RiffColors.pink else RiffColors.muted)
        }
    }
}
