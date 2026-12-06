package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 0.50.0 Phase 6.1 (T6.5, G6c): Home's moods as the phone's 0.50.0 sheet draws them - a cover tile in the mood's own
 * colour, its name in the corner, the chosen one ringed. Before 0.50.0 Home put a daily photograph behind the page
 * (`MoodPhotos`); the owner retired that imagery (G6c), so a mood now colours the page from its cover's tone
 * ([ShareToneWithShell]) and this sheet shows the covers themselves. Nothing here fetches a photograph.
 */
@Composable
internal fun HomeMoodsSheet(moods: List<HomeMood>, mood: HomeMood?, covers: Map<String, String>,
    onPick: (HomeMood?) -> Unit, onDismiss: () -> Unit) {
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true,
        width = RiffDesktop.dialogWidth, paneTitle = "Moods") {
        Column(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block, vertical = RiffSpace.item),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("What mood?", style = RiffHome.shelfHeading,
                modifier = Modifier.padding(start = RiffSpace.tight, bottom = RiffSpace.tight).testTag("home_moods_title"))
            // "Everything" spans the sheet, as on the phone, and is the way back to the unfiltered feed.
            HomeMoodTile(title = "Everything", tag = "home_mood_all", chosen = mood == null, coverUrl = null,
                onClick = { onPick(null) })
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = adaptiveGridColumns(maxWidth, RiffSearch.moodTile).coerceAtLeast(1)
                Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                    moods.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                            row.forEach { item ->
                                Box(Modifier.weight(1f)) {
                                    HomeMoodTile(item.title, "home_mood:${item.title}", item == mood,
                                        covers[item.title], onClick = { onPick(item) })
                                }
                            }
                            repeat(columns - row.size) { Box(Modifier.weight(1f)) {} }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The header's mood pill: "Moods" while the feed is unfiltered, or the mood's name and a Close to leave it, as the
 * phone's MoodButton. It is a full 48 dp target on the desktop's dense header.
 */
@Composable
internal fun HomeMoodButton(mood: HomeMood?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffRadius.pill)
    val spoken = mood?.let { "Leave ${it.title}" } ?: "Moods"
    Row(Modifier.heightIn(min = RiffSpace.touch).clip(shape)
        .background(if (mood == null) RiffColors.white.copy(alpha = RiffHome.softFill) else RiffColors.white)
        .riffClickable(focusShape = shape, role = Role.Button, label = spoken, onClick = onClick)
        .semantics { contentDescription = spoken }
        .testTag("home_moods")
        .padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        RiffText(mood?.title ?: "Moods", style = RiffText.subtitle,
            color = if (mood == null) RiffColors.white else RiffColors.ink)
        RiffIcon(if (mood == null) RiffIcons.ExpandUp else RiffIcons.Close,
            tint = if (mood == null) RiffColors.white else RiffColors.ink,
            modifier = Modifier.size(HomeMoodGlyph).graphicsLayer { if (mood == null) rotationZ = 180f })
    }
}

@Composable
private fun HomeMoodTile(title: String, tag: String, chosen: Boolean, coverUrl: String?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffRadius.card)
    val tone = remember(title) { homeMoodTone(title) }
    val cover = remember(title, coverUrl) {
        coverUrl?.let { url -> ProviderHomeCard(title, "", url, browseId = "mood-cover:$title", kind = CatalogKind.Playlist).song() }
    }
    Box(Modifier.fillMaxWidth().heightIn(min = HomeMoodTileHeight).clip(shape).background(tone)
        .then(if (chosen) Modifier.border(HomeMoodRing, RiffColors.white, shape) else Modifier)
        .riffClickable(focusShape = shape, role = Role.Button, label = title, onClick = onClick)
        .semantics { contentDescription = if (chosen) "$title, chosen" else title }
        .testTag(tag)) {
        if (cover != null) Box(Modifier.align(Alignment.TopEnd).padding(HomeMoodCoverInset).size(HomeMoodCover)
            .graphicsLayer { rotationZ = 9f }.clip(RoundedCornerShape(RiffRadius.artwork))
            .semantics(mergeDescendants = true) {}.testTag("home_mood_cover:$title")) {
            Box(Modifier.matchParentSize().trackArtwork(cover, requestPixels = 256))
        }
        Box(Modifier.matchParentSize()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = RiffHome.scrimLow)))))
        RiffText(title, style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle),
            color = RiffColors.white, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart)
                .padding(start = RiffSpace.block, end = if (cover == null) RiffSpace.block else HomeMoodCover + RiffSpace.block,
                    bottom = RiffSpace.item))
    }
}

/** A mood's colour until its shelf cover is known: always the same colour for the same name, as the phone does. */
internal fun homeMoodTone(title: String): Color =
    homeMoodPalette[Math.floorMod(title.hashCode(), homeMoodPalette.size)]

private val homeMoodPalette = listOf(Color(0xFF5B4A7A), Color(0xFF33597A), Color(0xFF2F6658), Color(0xFF7A4A33),
    Color(0xFF7A3B55), Color(0xFF5F5B2E), Color(0xFF3D4C86), Color(0xFF6A3F3F))
private val HomeMoodTileHeight = 96.dp
private val HomeMoodCover = 56.dp
private val HomeMoodCoverInset = 10.dp
private val HomeMoodRing = 2.dp
private val HomeMoodGlyph = 16.dp
