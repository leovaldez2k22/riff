@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

internal typealias RiffTextStyle=TextStyle

/**
 * Owner, 20 November 2026 ("why does the app feel like it's low resolution"): Compose draws text with grey smoothing on
 * Windows, while Windows' own apps use ClearType's colour-subpixel smoothing, so on a 1080p screen at 125 % Riff's words
 * looked soft beside them. Every label asks for subpixel smoothing; Skia falls back to grey by itself wherever the text
 * sits in a see-through layer (a fade, a pop-up), so nothing draws colour fringes over glass.
 */
internal val RiffClearType=androidx.compose.ui.text.PlatformTextStyle(null,androidx.compose.ui.text.PlatformParagraphStyle(
    androidx.compose.ui.text.FontRasterizationSettings(androidx.compose.ui.text.FontSmoothing.SubpixelAntiAlias,
        androidx.compose.ui.text.FontHinting.Normal,true,false)))

/**
 * Android ScreenParts.ScreenTitle (audited 23 November 2026): page titles and section titles are headings for screen
 * readers, so NVDA's H key moves between them. Desktop has no single title composable; these are the styles its titles use.
 */
private val headingStyles get()=setOf(RiffText.largeTitle,RiffText.sectionHeading,RiffPage.title,RiffPage.artistName,RiffPage.collectionTitle,RiffSearch.sectionHeading,RiffHome.shelfHeading)
private fun Modifier.headingFor(style:RiffTextStyle)=if(style in headingStyles)this.then(Modifier.semantics{heading()})else this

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
    BasicText(text,modifier=modifier.headingFor(style),style=style.phoneTracked().copy(color=color,textAlign=textAlign?:style.textAlign,platformStyle=RiffClearType),maxLines=maxLines,softWrap=maxLines>1,overflow=overflow,onTextLayout=onTextLayout)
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
    BasicText(text,modifier=modifier.headingFor(style),style=style.phoneTracked().copy(color=color,textAlign=textAlign?:style.textAlign,platformStyle=RiffClearType),maxLines=maxLines,softWrap=maxLines>1,overflow=overflow)
}
