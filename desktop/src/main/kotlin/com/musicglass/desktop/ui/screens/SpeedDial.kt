package com.musicglass.desktop

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Recovery R4.11 (vision 2.1, G19, M40): one row of compact speed-dial tiles, the names inside,
 * Pill-glass page arrows over the ends while the row can move, and a dot per page below with the active one widened from
 * 6 to 16 dp. Paging moves one screenful; reduced motion jumps.
 */
@Composable
internal fun SpeedDial(cards: List<ProviderHomeCard>, pins: List<ProviderHomeCard>, dispatch: HostCommandSink,
    owner: String = "guest", state: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState()) {
    val scope = rememberCoroutineScope()
    val motion = LocalMotionPolicy.current
    val visible by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1) } }
    val first by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0 } }
    val pageIndex = first / visible
    val pages = ((cards.size + visible - 1) / visible).coerceAtLeast(1)
    fun page(next: Boolean) {
        scope.launch {
            val target = (first + if (next) visible else -visible).coerceIn(0, (cards.size - 1).coerceAtLeast(0))
            if (motion.reduced) state.scrollToItem(target) else state.animateScrollToItem(target)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Speed dial", style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle))
        Box {
            RiffLazyRow(Modifier.fillMaxWidth().height(RiffHome.speedTile + RiffHome.tileLabelBlock),
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.block), state = state, scrollbar = false) {
                items(cards, key = { it.key() }) { card ->
                    ProviderTile(card, pins.any { it.key() == card.key() }, dispatch, owner = owner,
                        size = RiffHome.speedTile, nameSize = RiffHome.speedName)
                }
            }
            if (state.canScrollBackward) PageArrow("Previous speed dial page", RiffIcons.ChevronLeft,
                Modifier.align(Alignment.CenterStart)) { page(false) }
            if (state.canScrollForward) PageArrow("Next speed dial page", RiffIcons.ChevronRight,
                Modifier.align(Alignment.CenterEnd)) { page(true) }
        }
        if (pages > 1) {
            Row(Modifier.fillMaxWidth().testTag("speed_dot_row"), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                for (index in 0 until pages) {
                    val width by animateDpAsState(if (index == pageIndex) RiffHome.dotActive else RiffHome.dot,
                        GlassMotion.timed(GlassMotion.selectionMs, motion), label = "speed dot")
                    Box(Modifier.padding(horizontal = RiffHome.dotGap / 2).width(width).height(RiffHome.dot)
                        .clip(CircleShape).background(if (index == pageIndex) RiffColors.white
                            else RiffColors.white.copy(alpha = RiffOpacity.strong)))
                }
            }
        }
    }
}

@Composable
private fun PageArrow(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.padding(RiffHome.arrowInset).size(RiffHome.arrow).clip(CircleShape)
        .riffGlass(RiffGlassRole.Pill, CircleShape)
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffDesktop.largeArtworkRadius))
    }
}
