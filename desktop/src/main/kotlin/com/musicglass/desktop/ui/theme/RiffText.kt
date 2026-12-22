@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.focusable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

internal typealias RiffTextStyle=TextStyle

/**
 * Owner, 20 November 2026 & Round 5 sharpening: Compose draws text with grey subpixel-positioned smoothing on Windows,
 * which smears unhinted variable fonts (Satoshi / Inter) across fractional pixels. Full hinting + forced autohinting +
 * integer glyph positioning + ClearType LCD subpixel smoothing snaps stems sharply onto the physical pixel grid.
 */
internal val RiffClearType=androidx.compose.ui.text.PlatformTextStyle(null,androidx.compose.ui.text.PlatformParagraphStyle(
    androidx.compose.ui.text.FontRasterizationSettings(
        androidx.compose.ui.text.FontSmoothing.SubpixelAntiAlias,
        androidx.compose.ui.text.FontHinting.Full,
        false,
        true,
    )))

/**
 * Android ScreenParts.ScreenTitle (audited 23 November 2026): page titles and section titles are headings for screen
 * readers, so NVDA's H key moves between them. Desktop has no single title composable; these are the styles its titles use.
 */
private val headingStyles by lazy(LazyThreadSafetyMode.PUBLICATION){setOf(RiffText.largeTitle,RiffText.sectionHeading,RiffPage.title,RiffPage.artistName,RiffPage.collectionTitle,RiffSearch.sectionHeading,RiffHome.shelfHeading)}
private val pageTitleStyles by lazy(LazyThreadSafetyMode.PUBLICATION){setOf(RiffText.largeTitle,RiffPage.title,RiffPage.artistName,RiffPage.collectionTitle)}
private fun Modifier.headingFor(style:RiffTextStyle)=if(style in headingStyles)this.then(Modifier.semantics{heading()})else this

/** Task 13.13 (D36a): claims page-title focus once per route change (generation > 0), never on initial launch or refresh. */
internal class PageTitleFocusClaim(val generation: Int) {
    var claimed: Boolean = false
}

internal val LocalPageTitleFocus = compositionLocalOf { PageTitleFocusClaim(0) }

@Composable internal fun Modifier.pageTitleFocus(enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val claim = LocalPageTitleFocus.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(claim.generation) {
        if (claim.generation > 0 && !claim.claimed) {
            claim.claimed = true
            withFrameNanos {}
            runCatching { requester.requestFocus() }
        }
    }
    return this.focusRequester(requester).focusable()
}

/** The shared Android type scale; rows truncate explicitly instead of accidentally wrapping. */
@Composable internal fun RiffText(
    text:String,
    style:RiffTextStyle=RiffText.body,
    color:Color=RiffColors.white,
    modifier:Modifier=Modifier,
    maxLines:Int=1,
    overflow:TextOverflow=TextOverflow.Ellipsis,
    textAlign:androidx.compose.ui.text.style.TextAlign?=null,
    onTextLayout:(TextLayoutResult)->Unit={},
    tracked:Boolean=true,
    isHeading:Boolean=false,
    isPageTitle:Boolean=false,
) {
    val resolvedStyle=(if(tracked)style.phoneTracked() else style).copy(color=color,textAlign=textAlign?:style.textAlign,platformStyle=RiffClearType)
    val sem=modifier.then(if(isHeading||isPageTitle)Modifier.semantics{heading()} else Modifier.headingFor(style))
        .pageTitleFocus(isPageTitle||style in pageTitleStyles)
    BasicText(text,modifier=sem,style=resolvedStyle,maxLines=maxLines,softWrap=maxLines>1,overflow=overflow,onTextLayout=onTextLayout)
}

/** Annotated text uses the same typography and truncation as plain text. */
@Composable internal fun RiffText(
    text:androidx.compose.ui.text.AnnotatedString,
    style:RiffTextStyle=RiffText.body,
    color:Color=RiffColors.white,
    modifier:Modifier=Modifier,
    maxLines:Int=1,
    overflow:TextOverflow=TextOverflow.Ellipsis,
    textAlign:androidx.compose.ui.text.style.TextAlign?=null,
    tracked:Boolean=true,
    isHeading:Boolean=false,
    isPageTitle:Boolean=false,
) {
    val resolvedStyle=(if(tracked)style.phoneTracked() else style).copy(color=color,textAlign=textAlign?:style.textAlign,platformStyle=RiffClearType)
    val sem=modifier.then(if(isHeading||isPageTitle)Modifier.semantics{heading()} else Modifier.headingFor(style))
        .pageTitleFocus(isPageTitle||style in pageTitleStyles)
    BasicText(text,modifier=sem,style=resolvedStyle,maxLines=maxLines,softWrap=maxLines>1,overflow=overflow)
}
