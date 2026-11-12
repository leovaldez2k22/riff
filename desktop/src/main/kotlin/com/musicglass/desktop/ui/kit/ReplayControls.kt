package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role

internal fun dockHeightForReplay(peak:Long?)=if(peak==null)RiffDesktop.dockHeight else RiffDesktop.dockHeight+RiffDesktop.desktopRowHeight

@Composable internal fun ReplayPeakPill(peak:Long,onJump:()->Unit) {
    val at=formatDuration(peak)
    RiffTooltip("Jump to most replayed · $at","Ctrl+Alt+R") {
        Box(Modifier.testTag("replay_peak").clip(RoundedCornerShape(RiffRadius.pill)).background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash))
            .riffClickable(role=Role.Button,label="Jump to most replayed · $at",onClick=onJump)
            .heightIn(min=RiffDesktop.screenVerticalInset).padding(horizontal=RiffDesktop.cardInset,vertical=RiffDesktop.detailGap)) {
            RiffText("Most replayed · $at",style=RiffText.subtitle,color=RiffColors.pink)
        }
    }
}
