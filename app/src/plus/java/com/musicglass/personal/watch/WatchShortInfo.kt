package com.musicglass.personal.watch

import android.graphics.Bitmap
import android.graphics.Color as Rgb
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import com.musicglass.personal.R
import com.musicglass.personal.dominantArtworkRgb
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The page of a Short, from a tap on its title: the title, its numbers, its words on a card in the colour of its picture, and
 * what YouTube notes of it. The Short plays on above, just as high as this leaves free ([onHigh]): measured on YouTube's own
 * app (owner, 28 December). Everything moves under the handle and the cross, which stay.
 */
@Composable internal fun ShortInfoSheet(details: WatchDetails, shown: Boolean, model: WatchModel, onHigh: (Float) -> Unit, onClose: () -> Unit) {
    val video = details.video; val context = LocalContext.current; fun open(url: String) = openWritten(context, url, model.choices.on(WatchSwitch.Straight))
    WatchRise(shown, "watch_short_info", onClose, Modifier.fillMaxSize(), onHigh, bare = true) { pulls ->
        val scroll = rememberScrollState(); val moved by remember(scroll) { derivedStateOf { scroll.value > 0 } }; val tint = shade(shortTint(video))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxSize().drawWithContent { drawContent(); if (scroll.value > 0) { val fades = WatchLook.shortFade.toPx(); drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), 0f, fades), Offset.Zero, Size(size.width, fades), alpha = (scroll.value / fades).coerceAtMost(1f)) } }
                .verticalScroll(scroll).padding(horizontal = WatchLook.inset).padding(bottom = WatchLook.under).testTag("watch_short_info_text")) {
                Text(taggedTitle(shownTitle(video.id, video.title)), color = WatchLook.chosen, style = WatchLook.shortTitle, modifier = Modifier.fillMaxWidth().then(pulls).padding(top = WatchLook.inset, end = WatchLook.touch).semantics { heading() })
                Row(Modifier.fillMaxWidth().padding(top = WatchLook.textTop), Arrangement.SpaceAround) {
                    fun words(line: String) = line.trim().split(' ', limit = 2)
                    ratedCounts(details, null, model.mine.rating(details)).likes.takeIf { it.isNotBlank() }?.let { ShortFact(it, string(R.string.watch_likes)) }
                    video.views.takeIf { it.isNotBlank() }?.let { val said = words(it); ShortFact(said[0], said.getOrElse(1) { "" }) }
                    details.date.ifBlank { video.age }.takeIf { it.isNotBlank() }?.let { day -> val cut = day.lastIndexOf(", "); if (cut > 0) ShortFact(day.take(cut), day.drop(cut + 2)) else ShortFact(day, "") }
                }
                if (details.description.isNotBlank()) Box(Modifier.padding(top = WatchLook.textTop).fillMaxWidth().clip(RoundedCornerShape(WatchLook.badgeCorner)).background(tint).padding(WatchLook.badgeEdge)) {
                    ShortWords(remember(details) { written(details.description, details.links, {}, ::open) }) }
                details.notes.forEachIndexed { at, note -> Box(Modifier.testTag("watch_short_note:$at")) { NoteCard(note, ::open) } }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = WatchLook.badgePadV, end = WatchLook.badgePadV).size(WatchLook.touch).clickableRound(string(R.string.close), "watch_short_info_close", onClose), contentAlignment = Alignment.Center) {
                Box(Modifier.size(WatchLook.chip).clip(CircleShape).background(shade(if (moved) WatchLook.raised else Color.Transparent)), contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = WatchLook.chosen) } }
        }
    }
}

@Composable private fun ShortFact(much: String, what: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(much, color = WatchLook.chosen, style = WatchLook.page); if (what.isNotEmpty()) Text(what, color = WatchLook.dim, style = WatchLook.small) }

/** The first lines of [text], the last of them ending in "…more" as in YouTube's app; a tap on that opens the rest where it stands. */
@Composable private fun ShortWords(text: AnnotatedString) { var whole by remember(text) { mutableStateOf(false) }; var cut by remember(text) { mutableStateOf<Int?>(null) }
    val more = string(R.string.watch_more_dots); val bold = SpanStyle(WatchLook.chosen, fontWeight = FontWeight.Bold); val measurer = rememberTextMeasurer(); val wide = remember(more, measurer) { measurer.measure(AnnotatedString(more, bold), WatchLook.shortWords).size.width }
    val at = cut; val said = remember(text, whole, at) { if (whole || at == null) text else buildAnnotatedString { append(text.subSequence(0, at)); withLink(LinkAnnotation.Clickable("more", TextLinkStyles(bold)) { uiHaptic(); whole = true }) { append(more) } } }
    SelectionContainer { Text(said, color = WatchLook.chosen, style = WatchLook.shortWords, maxLines = if (whole) Int.MAX_VALUE else SHORT_LINES, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!whole && at == null && it.hasVisualOverflow) cut = it.cutFor(wide) }, modifier = Modifier.fillMaxWidth().testTag("watch_short_info_body")) } }
/** How much of a text that is too long is kept, so that [wide] more pixels fit behind it on the last line that shows. */
private fun TextLayoutResult.cutFor(wide: Int): Int { val line = lineCount - 1; val start = getLineStart(line); val free = size.width - wide; val end = getLineEnd(line, visibleEnd = true)
    val to = if (getLineRight(line) <= free) end else getOffsetForPosition(Offset(free.toFloat(), (getLineTop(line) + getLineBottom(line)) / 2)) - 1
    return trimmed(layoutInput.text.text, start, to) }
/** Without the blank before the cut, and never in the middle of a sign that is written as two. */
internal fun trimmed(text: String, start: Int, to: Int): Int { var at = to.coerceIn(start.coerceAtMost(text.length), text.length); if (at in 1 until text.length && text[at].isLowSurrogate()) at--; while (at > start && text[at - 1].isWhitespace()) at--; return at }
private const val SHORT_LINES = 7

/** The ground of the card: the colour that rules the Short's picture, nearly black. */
@Composable private fun shortTint(video: WatchVideo): Color { val context = LocalContext.current; var tint by remember(video.id) { mutableStateOf(WatchLook.shortCard) }
    LaunchedEffect(video.id) { for (still in shortStills(WatchShort(video.id, ""))) { val drawn = WatchNews.drawn(context, still.address, TINT_SIZE) ?: continue; tint = withContext(Dispatchers.Default) { darkOf(drawn) }; break } }
    return tint }
private const val TINT_SIZE = 48
private fun darkOf(picture: Bitmap): Color { val dots = IntArray(picture.width * picture.height); picture.getPixels(dots, 0, picture.width, 0, 0, picture.width, picture.height); return shortCardOf(dominantArtworkRgb(dots)) }
/** [rgb] as dark as YouTube's card, with its colour left; a grey stays one. */
internal fun shortCardOf(rgb: Int): Color { val hsv = FloatArray(3); Rgb.colorToHSV(rgb or (255 shl 24), hsv); hsv[1] = hsv[1].coerceAtMost(.65f); hsv[2] = .135f; return Color(Rgb.HSVToColor(hsv)) }
