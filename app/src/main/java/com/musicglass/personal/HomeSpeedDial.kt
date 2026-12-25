package com.musicglass.personal

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Under a speed-dial tile's title. The title's top edge is 22 dp up; by there the black is deep enough for 4.5:1 (Q13). */
internal const val SPEED_DIAL_SCRIM_DP = 42
internal val speedDialScrim = arrayOf(0f to Color.Transparent, .45f to Color.Black.copy(alpha = .62f), 1f to Color.Black.copy(alpha = .9f))

/** 5.6.3: two columns on a narrow window or at large text, so a label has room; three otherwise. */
internal fun speedDialColumns(widthDp: Float, fontScale: Float): Int = if (widthDp < 340f || fontScale > 1.3f) 2 else 3

@Composable
internal fun HomeSpeedDial(cards: List<ProviderHomeCard>, pinned: Set<String>, onOpen: (ProviderHomeCard) -> Unit) {
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    val columns = speedDialColumns(window / density.density, density.fontScale)
    val perPage = columns * 3
    val pages = ((cards.size + perPage - 1) / perPage).coerceAtLeast(1)
    val pager = rememberPagerState(pageCount = { pages })
    val pagerDragged by pager.interactionSource.collectIsDraggedAsState()
    var manualPage by remember {mutableStateOf(false)}
    LaunchedEffect(pagerDragged) {if(pagerDragged) manualPage=true}
    LaunchedEffect(pager.settledPage,pager.isScrollInProgress) {
        if(manualPage && !pager.isScrollInProgress) {uiHaptic(HapticCue.Selection);manualPage=false}
    }
    Column {
        HorizontalPager(state = pager,modifier=Modifier) { page ->
            Column(Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(columns) { column ->
                            val card = cards.getOrNull(page * perPage + row * columns + column)
                            Box(Modifier.weight(1f).aspectRatio(1f)
                                .then(if (card != null) Modifier.cardPeek(card, 13.dp) { onOpen(card) }
                                    else Modifier).clip(RoundedCornerShape(13.dp))
                                .background(White.copy(alpha = .08f))) {
                                if (card != null) {
                                    HomeArtwork(card.artworkUrl,card.key(), Modifier.fillMaxSize())
                                    Box(Modifier.fillMaxWidth().height(SPEED_DIAL_SCRIM_DP.dp)
                                        .background(speedDialScrimBrush)
                                        .align(Alignment.BottomCenter))
                                    if (card.key() in pinned) Icon(Icons.Rounded.PushPin, string(R.string.pinned), tint = White,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(RiffSpace.tight).size(RiffSpace.icon).clip(CircleShape)
                                            .background(Color.Black.copy(alpha = .55f)).padding(RiffSpace.tight))
                                    Text(card.title, color = White, fontSize = 11.sp.larger(),
                                        fontWeight = FontWeight.SemiBold, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.BottomStart)
                                            .padding(8.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.Center) {
            repeat(pages) { index ->
                Box(Modifier.padding(horizontal = 3.dp).size(7.dp).clip(CircleShape)
                    .background(if (pager.currentPage == index) White else White.copy(alpha = .3f)))
            }
        }
    }
}

@Composable
internal fun HomeArtwork(url:String?,key:String,modifier:Modifier=Modifier) {
    CatalogArtwork(url,key,modifier)
}

private val speedDialScrimBrush = Brush.verticalGradient(*speedDialScrim)

