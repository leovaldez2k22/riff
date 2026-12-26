package com.musicglass.personal.watch

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.LocalAccessibilitySettings
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.R
import com.musicglass.personal.WifiSyncLinkHost
import com.musicglass.personal.WifiSyncStore
import com.musicglass.personal.ownServer
import com.musicglass.personal.string
import com.musicglass.personal.wifiSyncLink

/** Watch keeps the line to the user's computer open as Listen does, once a computer was paired. */
@Composable internal fun WatchLinked(playback: PlaybackGateway, accessibility: AccessibilitySettings, notice: (String) -> Unit) { val context = LocalContext.current
    val paired = remember(context) { WifiSyncStore.get(context).laptops().isNotEmpty() }
    if (paired) CompositionLocalProvider(LocalAccessibilitySettings provides accessibility) { WifiSyncLinkHost(playback, notice) } }

/** Goes on with the video on the computer, at the same second; the phone stops once the computer has it. */
@Composable internal fun ColumnScope.SendRow(model: WatchModel, video: WatchVideo, onDone: () -> Unit) { val link = wifiSyncLink ?: return; val computer = link.connected ?: return
    if (video.live || ownServer(video.id) || model.video?.id != video.id) return
    WatchMenuRow(WatchSigns.Send, string(R.string.wifi_sync_continue_on, computer.name), "watch_option_send") { if (!link.handOff()) model.notice(string(R.string.watch_send_not)); onDone() } }
