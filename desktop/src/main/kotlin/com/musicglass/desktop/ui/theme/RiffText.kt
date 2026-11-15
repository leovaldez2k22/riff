package com.musicglass.desktop

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow

internal typealias RiffTextStyle=TextStyle

/** The shared Android type scale; rows truncate explicitly instead of accidentally wrapping. */
@Composable internal fun RiffText(
    text:String,
    style:RiffTextStyle=RiffText.body,
    color:Color=RiffColors.white,
    modifier:Modifier=Modifier,
    maxLines:Int=1,
    overflow:TextOverflow=TextOverflow.Ellipsis,
    textAlign:androidx.compose.ui.text.style.TextAlign?=null,
    onTextLayout:(TextLayoutResult)->Unit={}
) {
    BasicText(text,modifier=modifier,style=style.copy(color=color,textAlign=textAlign?:style.textAlign),maxLines=maxLines,softWrap=maxLines>1,overflow=overflow,onTextLayout=onTextLayout)
}

/** Annotated text uses the same typography and truncation as plain text. */
@Composable internal fun RiffText(
    text:androidx.compose.ui.text.AnnotatedString,
    style:RiffTextStyle=RiffText.body,
    color:Color=RiffColors.white,
    modifier:Modifier=Modifier,
    maxLines:Int=1,
    overflow:TextOverflow=TextOverflow.Ellipsis,
    textAlign:androidx.compose.ui.text.style.TextAlign?=null
) {
    BasicText(text,modifier=modifier,style=style.copy(color=color,textAlign=textAlign?:style.textAlign),maxLines=maxLines,softWrap=maxLines>1,overflow=overflow)
}
