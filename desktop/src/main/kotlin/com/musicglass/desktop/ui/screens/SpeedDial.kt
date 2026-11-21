package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * Speed dial, after the owner's Home picture (19 November): the first shelf, in the place YouTube Music gives
 * "Listen again", with the account's picture and name above its heading, a More pill that opens the Speed dial chip,
 * and the same round arrows as every other shelf. The old page dots and floating arrows are gone.
 */
@Composable
internal fun SpeedDial(cards: List<ProviderHomeCard>, pins: List<ProviderHomeCard>, dispatch: HostCommandSink,
    owner: String = "guest", name: String? = null, picture: (@Composable () -> Unit)? = null, more: (() -> Unit)? = null,
    state: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(), endPad: androidx.compose.ui.unit.Dp = RiffDesktop.zero) {
    RiffShelf("Speed dial", state = state, height = RiffHome.speedTile, large = true, picture = picture, overline = name,
        more = more, endPad = endPad) {
        items(cards, key = { it.key() }) { card ->
            ProviderTile(card, pins.any { it.key() == card.key() }, dispatch, owner = owner,
                size = RiffHome.speedTile, nameSize = RiffHome.tileName)
        }
    }
}

/** The Speed dial chip: every speed-dial choice at once, wrapping onto as many rows as it needs. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SpeedDialGrid(cards: List<ProviderHomeCard>, pins: List<ProviderHomeCard>, dispatch: HostCommandSink,
    owner: String = "guest") {
    Column(verticalArrangement = Arrangement.spacedBy(RiffHome.headerGap)) {
        RiffText("Speed dial", style = RiffHome.shelfHeading)
        FlowRow(Modifier.fillMaxWidth().testTag("speed_dial_grid"), horizontalArrangement = Arrangement.spacedBy(RiffHome.tileGap),
            verticalArrangement = Arrangement.spacedBy(RiffHome.tileGap)) {
            cards.forEach { card ->
                ProviderTile(card, pins.any { it.key() == card.key() }, dispatch, owner = owner,
                    size = RiffHome.speedTile, nameSize = RiffHome.tileName)
            }
        }
    }
}
