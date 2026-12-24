package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay

/** A page only passed through is not looked up. */
private const val BOOKLET_REST_MS = 1_200L

/** Feature 59: "Look inside" on an album whose sleeve pages are known; nothing at all on any other. */
@Composable
internal fun AlbumBookletLink(model: CollectionPageModel) {
    val host = LocalDesktopHost.current ?: return
    val artist = model.tracks.groupingBy { it.artist.substringBefore(", ").substringBefore(" & ") }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
    val count = model.headerSongCount ?: model.tracks.size
    // A half-loaded album has a wrong number of songs.
    val whole = !model.loading && model.onLoadMore == null && count == model.tracks.size
    val pages by produceState(emptyList<SleevePage>(), model.title, artist, count, whole) {
        if (whole) { delay(BOOKLET_REST_MS); value = host.albumBooklet(model.title, artist, count) }
    }
    if (pages.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    RiffButton("Look inside (${counted(pages.size, "page")})", { open = true }, modifier = Modifier.testTag("album_booklet"), emphasis = ButtonEmphasis.Quiet)
    Spacer(Modifier.height(RiffRedesignCollection.dlTop))
    if (open) BookletDialog(model.title, pages) { open = false }
}

@Composable
internal fun BookletDialog(album: String, pages: List<SleevePage>, onDismiss: () -> Unit) {
    var at by remember { mutableIntStateOf(0) }
    val page = pages[at.coerceIn(pages.indices)]
    fun go(by: Int) { at = (at + by).coerceIn(pages.indices) }
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true, width = BookletTokens.width, paneTitle = "The sleeve of $album",
        keyHandler = { event ->
            if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                Key.DirectionRight, Key.PageDown -> { go(1); true }
                Key.DirectionLeft, Key.PageUp -> { go(-1); true }
                Key.Escape -> { onDismiss(); true }
                else -> false
            }
        }) {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("booklet"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    RiffText(album, style = RiffText.sectionHeading, maxLines = 1)
                    RiffText("${page.kind}, ${at + 1} of ${pages.size}", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                }
                RiffButton("Close", onDismiss, emphasis = ButtonEmphasis.Primary)
            }
            Row(Modifier.fillMaxWidth().height(BookletTokens.stage), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffIconButton(RiffIcons.ChevronLeft, "Page before", enabled = at > 0) { go(-1) }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    // The small picture stands in while the large one comes.
                    val large = rememberArtworkBitmap(page.large, SHARP_ARTWORK_PIXELS)
                    val picture = large ?: rememberArtworkBitmap(page.small, SHARP_ARTWORK_PIXELS)
                    if (picture != null) Image(picture, "${page.kind} of $album", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else RiffText("This page is on its way\u2026", style = RiffText.subtitle, color = RiffColors.muted)
                }
                RiffIconButton(RiffIcons.ChevronRight, "Page after", enabled = at < pages.lastIndex) { go(1) }
            }
            if (pages.size > 1) RiffLazyRow(Modifier.fillMaxWidth().height(BookletTokens.thumb), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                items(pages.size) { index ->
                    val shape = RoundedCornerShape(RiffRadius.artwork)
                    val small = rememberArtworkBitmap(pages[index].small, SHARP_ARTWORK_PIXELS)
                    Box(Modifier.size(BookletTokens.thumb).clip(shape).background(RiffColors.raised)
                        .riffClickable(focusShape = shape, role = Role.Button, label = "Page ${index + 1}") { at = index }) {
                        if (small != null) Image(small, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = if (index == at) 1f else RiffOpacity.quiet)
                    }
                }
            }
            RiffText("Pictures from the Cover Art Archive", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        }
    }
}
