package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow

/** An "E" in a small box, as YouTube marks a song with explicit words; read out as a word. */
@Composable internal fun ExplicitMark() {
    val name = string(R.string.explicit)
    Text("E", color = White, style = RiffArtist.tiny, modifier = Modifier.clearAndSetSemantics { contentDescription = name }.clip(RoundedCornerShape(RiffSpace.tight))
        .background(White.copy(alpha = .28f)).padding(horizontal = RiffSpace.tight))
}

/**
 * One of an artist's top songs on its own cover's colours, with a lighter bar as long as its plays beside the most played
 * ([share], null where YouTube gave no counts). The bar grows in when the page opens.
 */
@Composable internal fun ArtistSongRow(song: ProviderHomeCard, place: Int, share: Float?, current: Boolean, playing: Boolean, onOpen: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val large = LocalDensity.current.fontScale > RiffQueuePage.largeText
    var grown by remember { mutableStateOf(motion.reduced) }
    LaunchedEffect(Unit) { grown = true }
    val length by animateFloatAsState(if (grown) share ?: 0f else 0f, GlassMotion.grown(place, motion), label = "plays")
    val cover by rememberArtworkTargetColorState(song.artworkUrl)
    val shade = remember(cover) { coverShade(cover, LIGHT) }
    Box(Modifier.fillMaxWidth().padding(bottom = RiffArtist.between).heightIn(min = RiffArtist.song).clip(RoundedCornerShape(RiffArtist.songCorner)).background(PageColour.button)
        .cardPeek(song, RiffArtist.songCorner, onOpen).testTag("artist_song_$place")) {
        TinyCover(song.artworkUrl, Modifier.matchParentSize(), .3f)
        if (share != null) Box(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            val from = RiffArtist.playsFrom.toPx(); val fade = RiffArtist.playsFade.toPx()
            val to = from + (size.width - from) * length + if (length >= 1f) fade else 0f
            if (to > from) {
                drawContent(); drawRect(shade); drawRect(Color.White.copy(alpha = LIGHT))
                drawRect(Brush.horizontalGradient(0f to Color.White, (to - fade) / to to Color.White, 1f to Color.Transparent, endX = to), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            }
        }) { TinyCover(song.artworkUrl, Modifier.matchParentSize()) }
        Row(Modifier.heightIn(min = RiffArtist.song), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                CatalogArtwork(song.artworkUrl, song.key(), Modifier.size(RiffArtist.song).clip(RoundedCornerShape(RiffArtist.songCorner)))
                if (current) Box(Modifier.size(RiffArtist.song).clip(RoundedCornerShape(RiffArtist.songCorner)).background(Color.Black.copy(alpha = .55f)), contentAlignment = Alignment.Center) { EqualizerMark(playing) }
            }
            Column(Modifier.weight(1f).padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.item)) {
                Text(song.title, color = White, style = RiffArtist.title, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
                    if (song.facts?.explicit == true) ExplicitMark()
                    Text(song.album.ifBlank { song.subtitle }, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            song.facts?.count?.let { count ->
                val known = song.facts.number != null
                Column(Modifier.padding(end = RiffSpace.block), horizontalAlignment = Alignment.End) {
                    Text(if (known) song.facts.short ?: count else count, color = White, style = if (known) RiffArtist.number else RiffArtist.small)
                    // With large text the title needs the room more than the word does.
                    if (known && !large) Text(string(if (share == 1f) R.string.most_played else R.string.plays), color = PageColour.dim, style = RiffArtist.tiny)
                }
            }
        }
    }
}
private const val LIGHT = .13f
