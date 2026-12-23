@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * R4.9: the queue panel's frame inside the full player - the header with the source and time left, its ... (DJ order and
 * the queue's actions) and x, then today's `QueueView` untouched so R3.15/R3.16 keep their behaviour.
 */
/** The end inset a panel's header keeps so its buttons never sit under the full player's corner button. */
internal val LocalPlayerCornerInset = staticCompositionLocalOf { RiffDesktop.zero }

/** R4.9: the DJ order panel in place of the queue; its x returns to the queue. */
@Composable
internal fun PlayerDjPanel(dispatch: HostCommandSink, onPanel: (PlayerPanel) -> Unit, modifier: Modifier = Modifier) {
    val host = LocalDesktopHost.current ?: return
    val djSlice by host.collectSlice { it.dj to it.djMode }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = RiffImmersive.panelHeader).padding(end = LocalPlayerCornerInset.current), verticalAlignment = Alignment.CenterVertically) {
            // Overnight wireframe, 22 November 2026: a back arrow to the queue beside the title, as on the phone's sheet.
            RiffIconButton(RiffIcons.ChevronLeft, "Queue") {
                dispatch(DesktopCommand.Dj(DjAction.Close))
                onPanel(PlayerPanel.Queue)
            }
            RiffText("DJ order", style = RiffText.headline.copy(fontSize = RiffImmersive.titleSize),
                color = RiffColors.white, modifier = Modifier.weight(1f))
            RiffIconButton(RiffIcons.Close, "Back to the queue") {
                dispatch(DesktopCommand.Dj(DjAction.Close))
                onPanel(PlayerPanel.Queue)
            }
        }
        Box(Modifier.weight(1f)) { DjOrderPanel(djSlice.first, djSlice.second, dispatch, embedded = true) }
    }
}
