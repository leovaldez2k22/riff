package com.musicglass.desktop

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** A tinted section of content, with the face above the shared glass layer. */
@Composable internal fun RiffSectionCard(title:String?=null,modifier:Modifier=Modifier,
    tint:Color=LocalAccent.current,content:@Composable ColumnScope.()->Unit) {
    val shape=RoundedCornerShape(RiffRadius.card)
    Column(modifier.fillMaxWidth().riffGlass(RiffGlassRole.Card,shape)
        .background(tint.copy(alpha=RiffRevamp.cardTint),shape).padding(RiffSpace.block),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        title?.let{RiffText(it,style=RiffText.rowTitle)}
        content()
    }
}

/** Two related tiles side by side on a desktop, stacked on a narrow window. */
@Composable internal fun RiffBentoPair(left:@Composable (Modifier)->Unit,right:@Composable (Modifier)->Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if(maxWidth>=RiffRevamp.bentoBreak)Row(Modifier.fillMaxWidth(),
            horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            left(Modifier.weight(1f));right(Modifier.weight(1f))
        } else Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            left(Modifier.fillMaxWidth());right(Modifier.fillMaxWidth())
        }
    }
}

/** The actual drop handlers remain on the desktop host, so this target and the existing native drop route agree. */
@Composable internal fun RiffDropZone(title:String,line:String,modifier:Modifier=Modifier,content:@Composable ()->Unit) {
    val shape=RoundedCornerShape(RiffRadius.card)
    Column(modifier.fillMaxWidth().heightIn(min=RiffRevamp.dropHeight).riffGlass(RiffGlassRole.Field,shape)
        .border(RiffRevamp.dropStroke,RiffColors.white.copy(alpha=RiffOpacity.rim),shape)
        .padding(RiffSpace.section),horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.spacedBy(RiffSpace.item,Alignment.CenterVertically)) {
        RiffIcon(RiffIcons.Open,tint=RiffColors.muted,modifier=Modifier.size(RiffDesktop.iconTarget))
        RiffText(title,style=RiffText.rowTitle,maxLines=2)
        RiffText(line,color=RiffColors.muted,style=RiffText.subtitle,maxLines=3)
        content()
    }
}
