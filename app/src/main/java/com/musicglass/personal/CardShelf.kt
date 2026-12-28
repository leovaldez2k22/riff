package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun HomeHeading(title: String, action: (() -> Unit)? = null,
    actionLabel: String = string(R.string.play_all)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = White, style = RiffText.sectionHeading,
            maxLines = 2, modifier = Modifier.weight(1f))
        if (action != null) Text(actionLabel, color = White, fontSize = 12.sp.larger(),
            modifier = Modifier.clip(RoundedCornerShape(20.dp))
                .background(White.copy(alpha = .10f)).clickable(onClick = hapticClick(action))
                .padding(horizontal = 12.dp, vertical = 7.dp))
    }
}

@Composable
internal fun HomeCardShelf(title: String, cards: List<ProviderHomeCard>, width: Dp, maxCards:Int=12,
    /** Feature 8: set when YouTube sent a "See all" for this shelf. */
    onMore: (() -> Unit)? = null,
    onOpen: (ProviderHomeCard) -> Unit) {
    // 5.3.2: cards keyed by their own id, not their position, so a reordered shelf keeps each card's state.
    val shown = remember(cards, maxCards) { cards.take(maxCards) }
    val keys = remember(shown) { occurrenceKeys(shown) { it.key() } }
    Column(Modifier.fillMaxWidth().fullBleed(LocalShelfInset.current), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Box(Modifier.padding(horizontal=20.dp)) {HomeHeading(title, onMore.takeIf { cards.isNotEmpty() }, string(R.string.see_all))}
        if (cards.isEmpty()) CardShelfSkeleton(width)
        else LazyRow(Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(shown,key={index,_->keys[index]},contentType={_,_->"card"}) {_,card->
                Column(Modifier.width(width).cardPeek(card, 15.dp) { onOpen(card) }) {
                    HomeArtwork(card.artworkUrl,card.key(), Modifier.fillMaxWidth()
                        .aspectRatio(if (width > 200.dp && title.contains("videos", true)) 1.7f
                            else 1f).clip(RoundedCornerShape(15.dp)))
                    Spacer(Modifier.height(7.dp))
                    Text(card.title, color = White, fontSize = 13.sp.larger(), fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(card.subtitle, color = Muted, fontSize = 12.sp.larger(), maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
