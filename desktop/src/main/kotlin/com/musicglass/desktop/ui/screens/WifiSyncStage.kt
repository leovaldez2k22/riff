package com.musicglass.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.musicglass.desktop.sync.AnnounceState
import com.musicglass.desktop.sync.PairedPhoneRecord
import com.musicglass.desktop.sync.SYNC_FIREWALL_NOTICE
import com.musicglass.desktop.sync.SYNC_FIREWALL_TITLE
import com.musicglass.desktop.sync.SyncBackupEntry
import com.musicglass.desktop.sync.WifiSyncAction
import com.musicglass.desktop.sync.WifiSyncUiState
import com.musicglass.desktop.sync.announceFailureFallbackText
import com.musicglass.desktop.sync.pairingCountdownTicks
import com.musicglass.sync.CopiedSettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats an 8-digit pairing code as `1234 5678` for display only; never logged. */
internal fun formatPairingCode(code: String): String =
    if (code.length == 8) "${code.substring(0, 4)} ${code.substring(4)}" else code

/** Formats remaining milliseconds of a pairing window as `m:ss`. */
internal fun formatCountdown(remainingMs: Long): String {
    val totalSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:%02d".format(Locale.ROOT, seconds)
}

internal fun formatSyncTimestamp(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs <= 0L) return "never"
    val deltaSec = ((nowMs - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        deltaSec < 60L -> "just now"
        deltaSec < 3600L -> "${deltaSec / 60L} min ago"
        deltaSec < 86400L -> "${deltaSec / 3600L} h ago"
        else -> DateTimeFormatter.ofPattern("d MMM", Locale.ROOT)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMs))
    }
}

/**
 * PLAN.md Tasks 14.3–14.4: Wi-Fi sync screen inside Settings → Downloads & data.
 * Shows the firewall notice before first enable, listener addresses & mDNS fallback,
 * "Pair a phone" with large 8-digit code and 5-minute countdown, and paired phones with Forget.
 */
@Composable
internal fun WifiSyncStage(
    state: WifiSyncUiState,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    nowProvider: () -> Long = System::currentTimeMillis,
) {
    var confirmingForget by remember { mutableStateOf<PairedPhoneRecord?>(null) }
    var confirmingCopyPhoneId by remember { mutableStateOf<String?>(null) }
    var copyChoices by remember { mutableStateOf(CopiedSettings.names) }
    var showingPhoneLyrics by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(nowProvider()) }
    val host = LocalDesktopHost.current

    if (showingPhoneLyrics) {
        val peerName = state.pairedPhones.firstOrNull { it.id == state.phoneNowPlayingPeerId }?.name ?: "phone"
        PhoneLyricsStage(
            nowPlaying = state.phoneNowPlaying,
            peerName = peerName,
            loadLyrics = { track -> host?.lookupLyricsForPhone(track) },
            onClose = { showingPhoneLyrics = false },
            modifier = modifier,
            nowProvider = nowProvider,
        )
        return
    }

    LaunchedEffect(state.pairingCode, state.pairingExpiresAtMs) {
        val expires = state.pairingExpiresAtMs
        if (state.pairingCode != null && expires != null) {
            pairingCountdownTicks(nowProvider = nowProvider).collect { tick ->
                nowMs = tick
                if (tick >= expires) {
                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.RefreshPairing))
                }
            }
        }
    }

    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(RiffSpace.screenEdge).testTag("wifi_sync_stage"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.block),
    ) {
        item(key = "wifi-sync-toggle") {
            RiffSectionCard("Wi-Fi sync", Modifier.testTag("wifi_sync_controls"), tint = RiffSettingsHome.downloads) {
                RiffSwitchRow(
                    label = "Sync over Wi-Fi",
                    checked = state.enabled,
                    onCheckedChange = { on -> dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetEnabled(on))) },
                )
                if (state.deviceName.isNotBlank()) {
                    RiffText("This PC: ${state.deviceName}", color = RiffColors.muted, maxLines = 1)
                }
                state.statusNotice?.let { notice ->
                    RiffText(notice, color = RiffColors.white, maxLines = 3, modifier = Modifier.testTag("wifi_sync_notice"))
                }
                state.listenerError?.let { error ->
                    RiffText(error, color = RiffColors.muted, maxLines = 3, modifier = Modifier.testTag("wifi_sync_error"))
                }
            }
        }

        if (state.firewallPromptOpen) {
            item(key = "wifi-sync-firewall") {
                RiffSectionCard(SYNC_FIREWALL_TITLE, Modifier.testTag("wifi_sync_firewall_notice"), tint = RiffSettingsHome.downloads) {
                    RiffText(SYNC_FIREWALL_NOTICE, color = RiffColors.muted, maxLines = 6)
                    Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffButton(
                            text = "Turn on Wi-Fi sync",
                            onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.ConfirmFirewallAndEnable)) },
                            modifier = Modifier.testTag("wifi_sync_firewall_confirm"),
                        )
                        RiffButton(
                            text = "Keep off",
                            onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.DismissFirewallPrompt)) },
                            emphasis = ButtonEmphasis.Secondary,
                        )
                    }
                }
            }
        }

        if (state.running && state.boundPort != null) {
            item(key = "wifi-sync-address") {
                RiffSectionCard("Connection", Modifier.testTag("wifi_sync_connection"), tint = RiffSettingsHome.downloads) {
                    val addresses = state.connectAddresses.ifEmpty { state.boundAddresses }
                    val formatted = addresses.joinToString(", ") { "$it:${state.boundPort}" }
                    RiffText("Address: $formatted", maxLines = 3, modifier = Modifier.testTag("wifi_sync_addresses"))
                    when (val announce = state.announceState) {
                        is AnnounceState.Active -> RiffText(
                            "Visible on this Wi-Fi as ${announce.instanceName}",
                            color = RiffColors.muted,
                            maxLines = 2,
                        )
                        is AnnounceState.Failed -> RiffText(
                            announceFailureFallbackText(addresses, state.boundPort),
                            color = RiffColors.muted,
                            maxLines = 4,
                            modifier = Modifier.testTag("wifi_sync_announce_fallback"),
                        )
                        AnnounceState.Stopped -> Unit
                    }
                }
            }

            item(key = "wifi-sync-pair") {
                RiffSectionCard("Pair a phone", Modifier.testTag("wifi_sync_pairing_card"), tint = RiffSettingsHome.downloads) {
                    val code = state.pairingCode
                    val expires = state.pairingExpiresAtMs
                    if (code != null && expires != null) {
                        val remaining = (expires - nowMs).coerceAtLeast(0L)
                        RiffText(
                            text = formatPairingCode(code),
                            style = RiffPage.title,
                            modifier = Modifier.testTag("wifi_sync_pairing_code"),
                        )
                        RiffText(
                            text = "Enter this code on your phone · ${formatCountdown(remaining)} left",
                            color = RiffColors.muted,
                            maxLines = 2,
                            modifier = Modifier.testTag("wifi_sync_pairing_countdown"),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                            RiffButton(
                                text = "New code",
                                onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing)) },
                                emphasis = ButtonEmphasis.Secondary,
                            )
                            RiffButton(
                                text = "Cancel",
                                onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.ClosePairing)) },
                                emphasis = ButtonEmphasis.Quiet,
                            )
                        }
                    } else {
                        RiffButton(
                            text = "Pair a phone",
                            onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing)) },
                            modifier = Modifier.testTag("wifi_sync_pair_button"),
                        )
                    }
                }
            }
        }

        state.phoneNowPlaying?.let { phoneNow ->
            val peerId = state.phoneNowPlayingPeerId
            val peerName = state.pairedPhones.firstOrNull { it.id == peerId }?.name ?: "phone"
            item(key = "wifi-sync-phone-now-playing") {
                RiffSectionCard("Playing on $peerName", Modifier.testTag("wifi_sync_phone_now_playing"), tint = RiffSettingsHome.downloads) {
                    RiffText(phoneNow.title, style = RiffText.rowTitle, maxLines = 1)
                    if (phoneNow.artist.isNotBlank()) RiffText(phoneNow.artist, color = RiffColors.muted, maxLines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        if (peerId != null) {
                            RiffButton(
                                text = "Previous",
                                onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.SendRemote(peerId, com.musicglass.sync.RemoteCommand.Previous))) },
                                emphasis = ButtonEmphasis.Secondary,
                            )
                            RiffButton(
                                text = if (phoneNow.playing) "Pause" else "Play",
                                onClick = {
                                    val cmd = if (phoneNow.playing) com.musicglass.sync.RemoteCommand.Pause else com.musicglass.sync.RemoteCommand.Play
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.SendRemote(peerId, cmd)))
                                },
                            )
                            RiffButton(
                                text = "Next",
                                onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.SendRemote(peerId, com.musicglass.sync.RemoteCommand.Next))) },
                                emphasis = ButtonEmphasis.Secondary,
                            )
                        }
                        RiffButton(
                            text = "Lyrics screen",
                            onClick = { showingPhoneLyrics = true },
                            emphasis = ButtonEmphasis.Quiet,
                            modifier = Modifier.testTag("wifi_sync_open_lyrics"),
                        )
                    }
                }
            }
        }

        item(key = "wifi-sync-phones") {
            RiffSectionCard("Paired phones", Modifier.testTag("wifi_sync_paired_phones"), tint = RiffSettingsHome.downloads) {
                if (state.pairedPhones.isEmpty()) {
                    RiffText("None yet.", color = RiffColors.muted, modifier = Modifier.testTag("wifi_sync_no_phones"))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        state.pairedPhones.forEach { phone ->
                            val live = phone.id in state.connectedPhoneIds
                            val confirming = confirmingForget?.id == phone.id
                            PairedPhoneRow(
                                phone = phone,
                                connectedNow = live,
                                backups = state.backupsByPhone[phone.id].orEmpty(),
                                confirmingForget = confirming,
                                confirmingCopy = confirmingCopyPhoneId == phone.id,
                                copyChoices = copyChoices,
                                nowMs = nowMs,
                                onToggleSync = { on ->
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetPhoneSyncEnabled(phone.id, on)))
                                },
                                onSyncNow = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.SyncNow(phone.id))) },
                                onHandOff = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.HandOffToPhone(phone.id))) },
                                onRestoreBackup = { date ->
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.RestoreBackup(phone.id, date)))
                                },
                                onRequestCopy = { confirmingCopyPhoneId = phone.id },
                                onToggleCopyChoice = { key, on ->
                                    copyChoices = if (on) copyChoices + key else copyChoices - key
                                },
                                onConfirmCopy = {
                                    confirmingCopyPhoneId = null
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.CopySettingsToPhone(phone.id, copyChoices)))
                                },
                                onCancelCopy = { confirmingCopyPhoneId = null },
                                onRequestForget = { confirmingForget = phone },
                                onConfirmForget = {
                                    confirmingForget = null
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.ForgetPhone(phone.id)))
                                },
                                onCancelForget = { confirmingForget = null },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PairedPhoneRow(
    phone: PairedPhoneRecord,
    connectedNow: Boolean,
    backups: List<SyncBackupEntry>,
    confirmingForget: Boolean,
    confirmingCopy: Boolean,
    copyChoices: Set<String>,
    nowMs: Long,
    onToggleSync: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onHandOff: () -> Unit,
    onRestoreBackup: (LocalDate) -> Unit,
    onRequestCopy: () -> Unit,
    onToggleCopyChoice: (String, Boolean) -> Unit,
    onConfirmCopy: () -> Unit,
    onCancelCopy: () -> Unit,
    onRequestForget: () -> Unit,
    onConfirmForget: () -> Unit,
    onCancelForget: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("wifi_sync_phone:${phone.id}"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
        ) {
            Column(Modifier.weight(1f)) {
                val title = if (connectedNow) "${phone.name} · Linked now" else phone.name
                RiffText(title, style = RiffText.rowTitle, maxLines = 1)
                val detail = "Connected ${formatSyncTimestamp(phone.connectedAt, nowMs)} · Synced ${formatSyncTimestamp(phone.syncedAt, nowMs)}"
                RiffText(detail, color = RiffColors.muted, maxLines = 2)
                if (phone.lastSummary.isNotBlank()) {
                    RiffText("Last sync: ${phone.lastSummary}", color = RiffColors.muted, maxLines = 2)
                }
                if (phone.lastError.isNotBlank()) {
                    RiffText("Last error: ${phone.lastError}", color = RiffColors.muted, maxLines = 2)
                }
            }
            if (connectedNow && phone.syncEnabled) {
                RiffButton(
                    text = "Sync now",
                    onClick = onSyncNow,
                    emphasis = ButtonEmphasis.Secondary,
                    modifier = Modifier.testTag("wifi_sync_now:${phone.id}"),
                )
            }
            if (connectedNow) {
                RiffButton(
                    text = "Continue on ${phone.name}",
                    onClick = onHandOff,
                    emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("wifi_sync_handoff:${phone.id}"),
                )
            }
            if (connectedNow && !confirmingCopy) {
                RiffButton(
                    text = "Copy settings",
                    onClick = onRequestCopy,
                    emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("wifi_sync_copy:${phone.id}"),
                )
            }
            if (!confirmingForget) {
                RiffButton(
                    text = "Forget device",
                    onClick = onRequestForget,
                    emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("wifi_sync_forget:${phone.id}"),
                )
            }
        }
        RiffSwitchRow("Sync with this phone", phone.syncEnabled, onToggleSync)
        if (confirmingCopy) {
            Column(
                modifier = Modifier.fillMaxWidth().testTag("wifi_sync_copy_panel:${phone.id}"),
                verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
            ) {
                RiffText("One-time copy. Device settings do not stay synced after this.", color = RiffColors.muted, maxLines = 2)
                listOf(
                    CopiedSettings.BACKGROUND to "Background",
                    CopiedSettings.EQUALIZER to "Equalizer",
                    CopiedSettings.CROSSFADE to "Crossfade",
                    CopiedSettings.AUTOMIX to "Automix",
                ).forEach { (key, label) ->
                    RiffSwitchRow(label, key in copyChoices, { on -> onToggleCopyChoice(key, on) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffButton(
                        text = "Copy to ${phone.name}",
                        onClick = onConfirmCopy,
                        enabled = copyChoices.isNotEmpty(),
                        modifier = Modifier.testTag("wifi_sync_copy_confirm:${phone.id}"),
                    )
                    RiffButton(text = "Cancel", onClick = onCancelCopy, emphasis = ButtonEmphasis.Quiet)
                }
            }
        }
        if (backups.isNotEmpty()) {
            val latest = backups.first()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
            ) {
                RiffText(
                    "Backups: ${backups.size} (latest ${latest.date})",
                    color = RiffColors.muted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                RiffButton(
                    text = "Restore latest",
                    onClick = { onRestoreBackup(latest.date) },
                    emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("wifi_sync_restore:${phone.id}"),
                )
            }
        }
        if (confirmingForget) {
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                RiffText("Forget ${phone.name}? To connect again, pair again.", color = RiffColors.muted, modifier = Modifier.weight(1f), maxLines = 2)
                RiffButton(
                    text = "Confirm forget",
                    onClick = onConfirmForget,
                    modifier = Modifier.testTag("wifi_sync_forget_confirm:${phone.id}"),
                )
                RiffButton(text = "Cancel", onClick = onCancelForget, emphasis = ButtonEmphasis.Quiet)
            }
        }
    }
}
