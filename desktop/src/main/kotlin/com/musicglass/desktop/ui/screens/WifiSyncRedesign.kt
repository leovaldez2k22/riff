package com.musicglass.desktop

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import com.musicglass.desktop.sync.AnnounceState
import com.musicglass.desktop.sync.PAIRING_WINDOW_LIFETIME_MS
import com.musicglass.desktop.sync.PairedPhoneRecord
import com.musicglass.desktop.sync.SYNC_FIREWALL_NOTICE
import com.musicglass.desktop.sync.WifiSyncAction
import com.musicglass.desktop.sync.WifiSyncUiState
import com.musicglass.desktop.sync.pairingCountdownTicks
import com.musicglass.desktop.sync.toSyncSong
import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.encodeSyncPairingQr
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Optional gallery-only visual override for deterministic `19-wifi-sync-*` renders.
 * Production code never populates this; live values come from [WifiSyncUiState] and [HostSnapshot].
 */
internal data class WifiSyncGalleryOverride(
    val networkName: String? = null,
    val pcArtworkKey: String? = null,
    val phoneArtworkKey: String? = null,
    val syncedAgoLabel: String? = null,
    val historyPlaysCount: Int? = null,
    val pairDialogOpen: Boolean = false,
    val pairCode: String? = null,
    val pairRemainingMs: Long? = null,
    val pendingPairPhoneName: String? = null,
    val deviceSheetOpen: Boolean = false,
    val deviceSheetPhoneName: String? = null,
    val deviceSheetOutputs: List<GalleryDeviceOutput>? = null,
    val qrPayloadOverride: String? = null,
)

internal val LocalWifiSyncGalleryOverride = compositionLocalOf<WifiSyncGalleryOverride?> { null }

/**
 * Locked Redesign v2 Wi-Fi sync page (`19-wifi-sync.html`, `19-wifi-sync-page.png`, `LOCKED.md` "Wi-Fi sync").
 */
@Composable
internal fun WifiSyncRedesignPage(
    state: WifiSyncUiState,
    resumeOutput: Boolean,
    pauseOnMute: Boolean,
    currentPcTrack: SongItem,
    historyPlayCount: Int,
    account: AccountState,
    accountName: String?,
    avatarKey: String?,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    nowProvider: () -> Long = System::currentTimeMillis,
) {
    val gallery = LocalWifiSyncGalleryOverride.current
    val scroll = rememberScrollState()
    val pageScrolled by remember(scroll) { derivedStateOf { scroll.value > 0 } }
    ReportPageScrolled(pageScrolled)

    LaunchedEffect(state.enabled) {
        if (state.enabled) dispatch(DesktopCommand.WifiSync(WifiSyncAction.RefreshNetwork))
    }

    var nowMs by remember { mutableLongStateOf(nowProvider()) }
    var confirmingForgetId by remember { mutableStateOf<String?>(null) }
    var confirmingCopyId by remember { mutableStateOf<String?>(null) }
    var copyChoices by remember { mutableStateOf(CopiedSettings.names) }
    var openOnPcLyrics by remember { mutableStateOf(false) }

    val primaryPhone = state.pairedPhones.firstOrNull { it.id in state.connectedPhoneIds }
        ?: state.pairedPhones.firstOrNull()
    val primaryOnline = primaryPhone != null && primaryPhone.id in state.connectedPhoneIds
    val primarySyncAgo = gallery?.syncedAgoLabel ?: primaryPhone?.let { formatSyncTimestamp(it.syncedAt, nowMs) } ?: "never"
    val addresses = state.connectAddresses.ifEmpty { state.boundAddresses }
    val primaryHost = addresses.firstOrNull()
    val qrPayload = gallery?.qrPayloadOverride ?: remember(primaryHost, state.boundPort, state.deviceName) {
        val host = primaryHost ?: "127.0.0.1"
        val port = state.boundPort ?: 47120
        encodeSyncPairingQr(host, port, state.deviceName.ifBlank { "Riff PC" })
    }
    val networkLabel = gallery?.networkName
        ?: (state.announceState as? AnnounceState.Active)?.instanceName?.let { "Local Wi-Fi" }
        ?: "Local Wi-Fi"
    val pcName = state.deviceName.ifBlank { "Riff PC" }
    val phoneNow = primaryPhone?.let { state.nowPlayingFor(it.id) }
    val phoneTrack = remember(phoneNow) { phoneNow?.phoneTrack() }
    val playsCount = gallery?.historyPlaysCount ?: historyPlayCount

    BoxWithConstraints(modifier.fillMaxSize().testTag("wifi_sync_page")) {
        val wide = maxWidth >= RiffRedesignWifiSync.wideBreakpoint
        Column(
            Modifier
                .fillMaxSize()
                .riffVerticalScroll(scroll)
                .padding(bottom = RiffRedesignShell.pageBottomClearance),
        ) {
            // Top header row (.top: fixed 64 dp box at top 34 dp so Row 1 starts cleanly at y = 124 dp).
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignShell.topRowMarginTop)
                    .height(RiffRedesignShell.topRowHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    Modifier.fillMaxWidth().wrapContentHeight(unbounded = true),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                        RiffText(
                            text = "Wi-Fi sync",
                            style = RiffRedesignShell.pageTitleStyle,
                            color = RiffColors.white,
                            tracked = false,
                            isPageTitle = true,
                            modifier = Modifier.semantics { heading() },
                        )
                        Row(
                            Modifier.padding(top = RiffRedesignWifiSync.subTop),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.subIconGap),
                        ) {
                            RiffIcon(
                                RiffIcons.Lock,
                                tint = RiffRedesignWifiSync.mint,
                                modifier = Modifier.size(RiffRedesignWifiSync.subIcon),
                            )
                            RiffText(
                                text = "Your phone and this PC keep your library, history and what\u2019s playing in step, over your own Wi-Fi. Nothing leaves your network.",
                                style = RiffRedesignWifiSync.subStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.subAlpha),
                                tracked = false,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(
                        Modifier
                            .padding(end = RiffRedesignWifiSync.masterSwitchEnd)
                            .testTag("wifi_sync_master_switch"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.masterSwitchGap),
                    ) {
                        RiffText(
                            text = "Sync over Wi-Fi",
                            style = RiffRedesignWifiSync.masterSwitchStyle,
                            color = RiffColors.white,
                            tracked = false,
                            maxLines = 1,
                        )
                        WifiSyncPillSwitch(
                            checked = state.enabled,
                            label = "Sync over Wi-Fi",
                            onToggle = { on -> dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetEnabled(on))) },
                        )
                    }
                    AccountButton(
                        account = account,
                        accountName = accountName,
                        accountColor = LocalAccent.current,
                        avatarKey = avatarKey,
                        onClick = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                        size = RiffRedesignShell.avatarSize,
                    )
                }
            }

            if (!state.firewallNoticeSeen && !state.enabled) {
                RiffText(
                    text = SYNC_FIREWALL_NOTICE,
                    style = RiffRedesignWifiSync.panelSubStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 3,
                    modifier = Modifier.padding(top = RiffSpace.tight).testTag("wifi_sync_firewall_notice"),
                )
            }
            state.statusNotice?.let { notice ->
                RiffText(
                    text = notice,
                    style = RiffRedesignWifiSync.panelSubStyle,
                    color = RiffRedesignWifiSync.mint,
                    tracked = false,
                    maxLines = 2,
                    modifier = Modifier.padding(top = RiffSpace.tight).testTag("wifi_sync_notice"),
                )
            }
            state.listenerError?.let { error ->
                RiffText(
                    text = error,
                    style = RiffRedesignWifiSync.panelSubStyle,
                    color = RiffRedesignWifiSync.danger,
                    tracked = false,
                    maxLines = 2,
                    modifier = Modifier.padding(top = RiffSpace.tight).testTag("wifi_sync_error"),
                )
            }

            // Row 1: Pair hero card + right Side column (Pair another phone + Connection).
            @Composable
            fun PairHeroCard(cardMod: Modifier) {
                WifiSyncPairCard(
                    pcName = pcName,
                    pcTrack = currentPcTrack,
                    pcArtworkKeyOverride = gallery?.pcArtworkKey,
                    phone = primaryPhone,
                    phoneOnline = primaryOnline,
                    phoneTrack = phoneTrack,
                    phoneArtworkKeyOverride = gallery?.phoneArtworkKey,
                    syncedAgo = primarySyncAgo,
                    networkLabel = gallery?.networkName,
                    syncEnabled = state.enabled,
                    confirmingForget = primaryPhone != null && confirmingForgetId == primaryPhone.id,
                    onSyncNow = { primaryPhone?.let { dispatch(DesktopCommand.WifiSync(WifiSyncAction.SyncNow(it.id))) } },
                    onCopySettings = { primaryPhone?.let { confirmingCopyId = it.id } },
                    onControlPhone = {
                        primaryPhone?.let {
                            val panel = if (openOnPcLyrics) PlayerPanel.Lyrics else PlayerPanel.Controls
                            dispatch(DesktopCommand.OpenRemotePlayer(it.id, panel))
                        }
                    },
                    onRequestForget = { primaryPhone?.let { confirmingForgetId = it.id } },
                    onConfirmForget = {
                        primaryPhone?.let {
                            confirmingForgetId = null
                            dispatch(DesktopCommand.WifiSync(WifiSyncAction.ForgetPhone(it.id)))
                        }
                    },
                    onCancelForget = { confirmingForgetId = null },
                    onOpenPairing = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing)) },
                    onTurnOn = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetEnabled(true))) },
                    onRetry = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.RefreshNetwork)) },
                    onCheckLink = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.RefreshNetwork)) },
                    modifier = cardMod,
                )
            }

            @Composable
            fun SideCards(sideMod: Modifier, fill: Boolean) {
                Column(sideMod, verticalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rowGap)) {
                    WifiSyncPairAnotherCard(
                        hasPhones = state.pairedPhones.isNotEmpty(),
                        qrPayload = qrPayload,
                        enabled = state.enabled,
                        onOpenPairing = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing)) },
                    )
                    WifiSyncConnectionCard(
                        syncEnabled = state.enabled,
                        listening = addresses.isNotEmpty() && state.listenerError == null,
                        address = addresses.firstOrNull()?.let { a -> state.boundPort?.let { "$a:$it" } ?: a },
                        announce = state.announceState,
                        networkLabel = networkLabel,
                        phoneName = primaryPhone?.name,
                        phoneOnline = primaryOnline,
                        syncedAgo = primarySyncAgo,
                        onDiagnostics = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics)) },
                        modifier = if (fill) Modifier.weight(RiffRedesignShell.fullFraction) else Modifier.height(RiffRedesignWifiSync.sideCardHeight),
                    )
                }
            }

            if (wide) {
                Row(
                    Modifier.fillMaxWidth().padding(top = RiffRedesignWifiSync.rowTop),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rowGap),
                ) {
                    PairHeroCard(Modifier.weight(RiffRedesignShell.fullFraction))
                    SideCards(Modifier.width(RiffRedesignWifiSync.sideWidth).height(RiffRedesignWifiSync.pairHeight), fill = true)
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(top = RiffRedesignWifiSync.rowTop),
                    verticalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rowGap),
                ) {
                    PairHeroCard(Modifier.fillMaxWidth())
                    SideCards(Modifier.fillMaxWidth(), fill = false)
                }
            }

            // Inline Copy settings confirmation drawer if requested.
            val copyPhone = state.pairedPhones.firstOrNull { it.id == confirmingCopyId }
            if (copyPhone != null) {
                WifiSyncCopySettingsCard(
                    phoneName = copyPhone.name,
                    choices = copyChoices,
                    onToggle = { key, on -> copyChoices = if (on) copyChoices + key else copyChoices - key },
                    onConfirm = {
                        confirmingCopyId = null
                        dispatch(DesktopCommand.WifiSync(WifiSyncAction.CopySettingsToPhone(copyPhone.id, copyChoices)))
                    },
                    onCancel = { confirmingCopyId = null },
                    modifier = Modifier.fillMaxWidth().padding(top = RiffRedesignWifiSync.rowGap),
                )
            }

            // Row 2: What stays in step + When the phone plays here.
            val phoneSyncOn = state.enabled && (primaryPhone?.syncEnabled ?: true)
            val syncDotLive = primaryOnline && phoneSyncOn
            val playsFormatted = remember(playsCount) { NumberFormat.getIntegerInstance(Locale.US).format(playsCount) }

            @Composable
            fun StepsCard(cardMod: Modifier) {
                WifiSyncPanel(cardMod.testTag("wifi_sync_steps_panel")) {
                    RiffText("What stays in step", style = RiffRedesignWifiSync.panelTitleStyle, color = RiffColors.white, tracked = false)
                    RiffText(
                        "Both ways, each time the two can see each other",
                        style = RiffRedesignWifiSync.panelSubStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        modifier = Modifier.padding(top = RiffRedesignWifiSync.panelSubTop),
                    )
                    Spacer(Modifier.height(RiffRedesignWifiSync.stepsListTop))
                    // M12: everything below is kept in step together, so there is one switch for the phone, not one per line.
                    // Gemini concept, change 3: with one phone, its switches repeat Sync over Wi-Fi; they show with two or
                    // more phones, or while this phone's sync is off so it can be turned back on.
                    val rowSwitches = state.pairedPhones.size >= 2 || primaryPhone?.syncEnabled == false
                    val togglePhoneSync: (Boolean) -> Unit = { on ->
                        if (primaryPhone != null) {
                            dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetPhoneSyncEnabled(primaryPhone.id, on)))
                        } else {
                            dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetEnabled(on)))
                        }
                    }
                    if (rowSwitches) WifiSyncStepRow(
                        icon = RiffIcons.Phone,
                        title = "Keep ${primaryPhone?.name ?: "this phone"} in step",
                        subtitle = "Everything below, together",
                        whenText = if (phoneSyncOn) primarySyncAgo else "Off",
                        live = false,
                        muted = !phoneSyncOn,
                        checked = phoneSyncOn,
                        showTopDivider = false,
                        showSwitch = true,
                        onToggle = togglePhoneSync,
                    )
                    WifiSyncStepRow(
                        icon = RiffIcons.like,
                        title = "Liked songs and library",
                        // M11: playlists made on this PC have no owner the phone knows; the page says so instead of promising them.
                        subtitle = "Saves, playlists and pins. Playlists made on this PC stay here.",
                        whenText = if (phoneSyncOn) primarySyncAgo else "Off",
                        live = false,
                        muted = !phoneSyncOn,
                        checked = phoneSyncOn,
                        showTopDivider = rowSwitches,
                        showSwitch = false,
                        onToggle = togglePhoneSync,
                    )
                    WifiSyncStepRow(
                        icon = RiffIcons.History,
                        title = "Listening history",
                        subtitle = "$playsFormatted plays; each device keeps its own on-device plays",
                        whenText = if (phoneSyncOn) primarySyncAgo else "Off",
                        live = false,
                        muted = !phoneSyncOn,
                        checked = phoneSyncOn,
                        showTopDivider = true,
                        showSwitch = false,
                        onToggle = togglePhoneSync,
                    )
                    WifiSyncStepRow(
                        icon = RiffIcons.Star,
                        title = "Encore",
                        subtitle = "Your week, month and year on both",
                        whenText = if (phoneSyncOn) primarySyncAgo else "Off",
                        live = false,
                        muted = !phoneSyncOn,
                        checked = phoneSyncOn,
                        showTopDivider = true,
                        showSwitch = false,
                        onToggle = togglePhoneSync,
                    )
                    WifiSyncStepRow(
                        icon = RiffIcons.PlayNext,
                        title = "What\u2019s playing",
                        subtitle = "Queue and position, so one can pick up from the other",
                        whenText = if (syncDotLive) "Live" else "Off",
                        live = syncDotLive,
                        muted = !syncDotLive,
                        checked = phoneSyncOn,
                        showTopDivider = true,
                        showSwitch = false,
                        onToggle = togglePhoneSync,
                    )
                }
            }

            @Composable
            fun BehaviorCard(cardMod: Modifier) {
                WifiSyncPanel(cardMod.testTag("wifi_sync_behavior_panel")) {
                    RiffText("When the phone plays here", style = RiffRedesignWifiSync.panelTitleStyle, color = RiffColors.white, tracked = false)
                    RiffText(
                        "Open on this PC",
                        style = RiffRedesignWifiSync.stepWhenStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        modifier = Modifier.padding(top = RiffRedesignWifiSync.behLabTop),
                    )
                    val segOuter = RoundedCornerShape(RiffRedesignWifiSync.segCorner)
                    val segInner = RoundedCornerShape(RiffRedesignWifiSync.segItemCorner)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = RiffRedesignWifiSync.segTop)
                            .clip(segOuter)
                            .background(Color.Black.copy(alpha = RiffRedesignWifiSync.segBgAlpha), segOuter)
                            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelRimAlpha), segOuter)
                            .padding(RiffRedesignWifiSync.segPad),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.segGap),
                    ) {
                        WifiSyncSegTab(
                            label = "The player",
                            selected = !openOnPcLyrics,
                            shape = segInner,
                            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                        ) { openOnPcLyrics = false }
                        WifiSyncSegTab(
                            label = "The lyrics screen",
                            selected = openOnPcLyrics,
                            shape = segInner,
                            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                        ) { openOnPcLyrics = true }
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(top = RiffRedesignWifiSync.swRowTop),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.swRowGap),
                    ) {
                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                            RiffText("Resume when the output comes back", style = RiffRedesignWifiSync.stepTitleStyle, color = RiffColors.white, tracked = false)
                            RiffText(
                                "The same device, within ten minutes, after Riff paused it",
                                style = RiffRedesignWifiSync.stepSubStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.stepSubAlpha),
                                tracked = false,
                                maxLines = 2,
                                modifier = Modifier.padding(top = RiffRedesignWifiSync.swRowSubTop),
                            )
                        }
                        WifiSyncPillSwitch(
                            checked = resumeOutput,
                            label = "Resume when the output comes back",
                            onToggle = { on -> dispatch(DesktopCommand.SetRouteOptions(on, pauseOnMute)) },
                        )
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(top = RiffRedesignWifiSync.swRowTop),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.swRowGap),
                    ) {
                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                            RiffText("Copy settings from the phone", style = RiffRedesignWifiSync.stepTitleStyle, color = RiffColors.white, tracked = false)
                            RiffText(
                                "One-time copy of Background, Equalizer, Crossfade and Automix. They do not stay synced.",
                                style = RiffRedesignWifiSync.stepSubStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.stepSubAlpha),
                                tracked = false,
                                maxLines = 3,
                                modifier = Modifier.padding(top = RiffRedesignWifiSync.swRowSubTop),
                            )
                        }
                        WifiSyncActionPill(
                            label = "Copy",
                            icon = RiffIcons.Copy,
                            style = WifiSyncPillStyle.Glass,
                            compact = true,
                            enabled = primaryPhone != null && primaryOnline,
                            onClick = { primaryPhone?.let { confirmingCopyId = it.id } },
                        )
                    }

                    val backups = primaryPhone?.let { state.backupsByPhone[it.id] }.orEmpty()
                    if (primaryPhone != null && backups.isNotEmpty()) {
                        val latest = backups.first()
                        Row(
                            Modifier.fillMaxWidth().padding(top = RiffRedesignWifiSync.swRowTop),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.swRowGap),
                        ) {
                            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                RiffText("Sync backups", style = RiffRedesignWifiSync.stepTitleStyle, color = RiffColors.white, tracked = false)
                                RiffText(
                                    "${backups.size} saved (latest ${latest.date})",
                                    style = RiffRedesignWifiSync.stepSubStyle,
                                    color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.stepSubAlpha),
                                    tracked = false,
                                )
                            }
                            WifiSyncActionPill(
                                label = "Restore latest",
                                icon = RiffIcons.Refresh,
                                style = WifiSyncPillStyle.Glass,
                                compact = true,
                                onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.RestoreBackup(primaryPhone.id, latest.date))) },
                            )
                        }
                    }
                }
            }

            if (wide) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = RiffRedesignWifiSync.rowTop)
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rowGap),
                ) {
                    StepsCard(Modifier.weight(RiffRedesignShell.fullFraction).fillMaxHeight())
                    BehaviorCard(Modifier.width(RiffRedesignWifiSync.sideWidth).fillMaxHeight())
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(top = RiffRedesignWifiSync.rowTop),
                    verticalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rowGap),
                ) {
                    StepsCard(Modifier.fillMaxWidth())
                    BehaviorCard(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun WifiSyncPanel(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = RiffRedesignWifiSync.panelPadX, vertical = RiffRedesignWifiSync.panelPadY),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignWifiSync.panelCorner)
    Column(
        modifier
            .riffGlass(RiffGlassRole.Card, shape, tint = RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelRimAlpha), shape)
            .padding(padding),
        content = content,
    )
}

@Composable
private fun WifiSyncPairCard(
    pcName: String,
    pcTrack: SongItem,
    pcArtworkKeyOverride: String?,
    phone: PairedPhoneRecord?,
    phoneOnline: Boolean,
    phoneTrack: SongItem?,
    phoneArtworkKeyOverride: String?,
    syncedAgo: String,
    networkLabel: String?,
    syncEnabled: Boolean,
    confirmingForget: Boolean,
    onSyncNow: () -> Unit,
    onCopySettings: () -> Unit,
    onControlPhone: () -> Unit,
    onRequestForget: () -> Unit,
    onConfirmForget: () -> Unit,
    onCancelForget: () -> Unit,
    onOpenPairing: () -> Unit,
    onTurnOn: () -> Unit,
    onRetry: () -> Unit,
    onCheckLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignWifiSync.panelCorner)
    BoxWithConstraints(
        modifier
            .height(RiffRedesignWifiSync.pairHeight)
            .riffGlass(RiffGlassRole.Card, shape, tint = RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelRimAlpha), shape)
            .testTag("wifi_sync_pair_card"),
    ) {
        val wideCard = maxWidth >= RiffRedesignWifiSync.linkEdgeInset * 2 + RiffRedesignWifiSync.panelPadX * 2
        val devInset = if (wideCard) RiffRedesignWifiSync.devEdgeInset else RiffRedesignWifiSync.panelPadX
        val devW = if (wideCard) RiffRedesignWifiSync.devWidth else (maxWidth * 0.36f).coerceAtMost(RiffRedesignWifiSync.devWidth)
        val linkInset = if (wideCard) RiffRedesignWifiSync.linkEdgeInset else devInset + devW

        // Mint radial glow behind the pair.
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.width * 0.42f
            drawCircle(
                brush = Brush.radialGradient(
                    0f to RiffRedesignWifiSync.mint.copy(alpha = RiffRedesignWifiSync.pairGlowAlpha),
                    1f to Color.Transparent,
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(size.width / 2f, size.height / 2f),
            )
        }

        // Left device: This PC monitor.
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = devInset, top = RiffRedesignWifiSync.devTop)
                .width(devW),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(RiffRedesignWifiSync.devStandHeight), contentAlignment = Alignment.BottomCenter) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val pcShape = RoundedCornerShape(RiffRedesignWifiSync.pcCorner)
                    val screenShape = RoundedCornerShape(RiffRedesignWifiSync.pcScreenCorner)
                    Box(
                        Modifier
                            .size(RiffRedesignWifiSync.pcWidth, RiffRedesignWifiSync.pcHeight)
                            .shadow(RiffRedesignWifiSync.deviceShadow, pcShape)
                            .clip(pcShape)
                            .background(
                                Brush.linearGradient(listOf(RiffRedesignWifiSync.deviceGradTop, RiffRedesignWifiSync.deviceGradBottom)),
                                pcShape,
                            )
                            .border(
                                RiffRedesignWifiSync.deviceRimWidth,
                                RiffColors.white.copy(alpha = RiffRedesignWifiSync.deviceRimAlpha),
                                pcShape,
                            )
                            .padding(RiffRedesignWifiSync.pcScreenInset),
                    ) {
                        val artMod = Modifier.fillMaxSize().clip(screenShape)
                        if (pcArtworkKeyOverride != null) {
                            Box(artMod.trackArtwork(pcTrack.copy(artworkKey = pcArtworkKeyOverride, artworkUrl = null)))
                        } else if (pcTrack.id.isNotBlank()) {
                            Box(artMod.trackArtwork(pcTrack))
                        } else {
                            Box(artMod.background(RiffColors.raised))
                        }
                    }
                    Spacer(Modifier.height(RiffRedesignWifiSync.pcStandGap))
                    val standShape = RoundedCornerShape(
                        bottomStart = RiffRedesignWifiSync.pcStandCorner,
                        bottomEnd = RiffRedesignWifiSync.pcStandCorner,
                    )
                    Box(
                        Modifier
                            .size(RiffRedesignWifiSync.pcStandWidth, RiffRedesignWifiSync.pcStandHeight)
                            .clip(standShape)
                            .background(RiffColors.white.copy(alpha = RiffRedesignWifiSync.deviceRimAlpha), standShape),
                    )
                }
            }
            RiffText(
                text = pcName,
                style = RiffRedesignWifiSync.devNameStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = RiffRedesignWifiSync.devNameTop),
            )
            RiffText(
                text = "This PC",
                style = RiffRedesignWifiSync.devSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha),
                tracked = false,
                maxLines = 1,
                modifier = Modifier.padding(top = RiffRedesignWifiSync.devSubTop),
            )
        }

        // Middle dotted mint arc + Same Wi-Fi label.
        if (maxWidth > linkInset * 2 + RiffRedesignWifiSync.panelPadX) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(start = linkInset, end = linkInset, top = RiffRedesignWifiSync.linkTop),
                contentAlignment = Alignment.TopCenter,
            ) {
                val arcColor = if (phoneOnline && syncEnabled) RiffRedesignWifiSync.mint else RiffColors.muted
                Canvas(Modifier.fillMaxWidth().height(RiffRedesignWifiSync.linkHeight)) {
                    val endY = RiffRedesignWifiSync.linkEndY.toPx()
                    val ctrlY = RiffRedesignWifiSync.linkCtrlY.toPx()
                    val dashOn = RiffRedesignWifiSync.linkDashOn.toPx()
                    val dashOff = RiffRedesignWifiSync.linkDashOff.toPx()
                    val path = Path().apply {
                        moveTo(0f, endY)
                        quadraticTo(size.width / 2f, ctrlY, size.width, endY)
                    }
                    drawPath(
                        path = path,
                        color = arcColor,
                        style = Stroke(
                            width = RiffRedesignWifiSync.linkStrokeWidth.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashOn, dashOff), 0f),
                        ),
                    )
                    if (phoneOnline && syncEnabled) {
                        drawCircle(
                            color = arcColor,
                            radius = RiffRedesignWifiSync.linkDotRadius.toPx(),
                            center = Offset(size.width / 2f, RiffRedesignWifiSync.linkDotY.toPx()),
                        )
                    }
                }
                // Gemini concept, change 2: the link badge runs the connection check (shown in the Connection card).
                val badgeShape = RoundedCornerShape(RiffRedesignWifiSync.linkBadgeCorner)
                Row(
                    Modifier
                        .padding(top = RiffRedesignWifiSync.linkLabelTop - RiffRedesignWifiSync.linkBadgePadY)
                        .clip(badgeShape)
                        .background(arcColor.copy(alpha = RiffRedesignWifiSync.linkBadgeBgAlpha), badgeShape)
                        .riffClickable(focusShape = badgeShape, role = Role.Button, label = "Check the connection", hover = HoverKind.None, onClick = onCheckLink)
                        .padding(horizontal = RiffRedesignWifiSync.linkBadgePadX, vertical = RiffRedesignWifiSync.linkBadgePadY)
                        .testTag("wifi_sync_link_badge"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.linkLabelGap),
                ) {
                    RiffIcon(RiffIcons.Wifi, tint = arcColor, modifier = Modifier.size(RiffRedesignWifiSync.linkLabelIcon))
                    val wifiText = when {
                        !syncEnabled -> "Wi-Fi sync off"
                        !networkLabel.isNullOrBlank() -> "Same Wi-Fi \u00b7 $networkLabel"
                        phoneOnline -> "Same Wi-Fi"
                        else -> "Waiting for phone"
                    }
                    RiffText(
                        text = wifiText,
                        style = RiffRedesignWifiSync.linkLabelStyle,
                        color = arcColor,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }

        // Right device: Paired phone frame.
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = devInset, top = RiffRedesignWifiSync.devTop)
                .width(devW),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(RiffRedesignWifiSync.devStandHeight), contentAlignment = Alignment.BottomCenter) {
                val phoneShape = RoundedCornerShape(RiffRedesignWifiSync.phoneCorner)
                val screenShape = RoundedCornerShape(RiffRedesignWifiSync.phoneScreenCorner)
                Box(
                    Modifier
                        .size(RiffRedesignWifiSync.phoneWidth, RiffRedesignWifiSync.phoneHeight)
                        .shadow(RiffRedesignWifiSync.deviceShadow, phoneShape)
                        .clip(phoneShape)
                        .background(
                            Brush.linearGradient(listOf(RiffRedesignWifiSync.deviceGradTop, RiffRedesignWifiSync.deviceGradBottom)),
                            phoneShape,
                        )
                        .border(
                            RiffRedesignWifiSync.deviceRimWidth,
                            RiffColors.white.copy(alpha = RiffRedesignWifiSync.deviceRimAlpha),
                            phoneShape,
                        )
                        .padding(RiffRedesignWifiSync.phoneScreenInset),
                ) {
                    val artMod = Modifier.fillMaxSize().clip(screenShape)
                    if (phoneArtworkKeyOverride != null) {
                        Box(artMod.trackArtwork(pcTrack.copy(artworkKey = phoneArtworkKeyOverride, artworkUrl = null)))
                    } else if (phoneTrack != null) {
                        Box(artMod.trackArtwork(phoneTrack))
                    } else {
                        Box(artMod.background(RiffColors.raised))
                    }
                }
            }
            RiffText(
                text = phone?.name ?: "No phone paired",
                style = RiffRedesignWifiSync.devNameStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = RiffRedesignWifiSync.devNameTop),
            )
            val subText = buildAnnotatedString {
                if (phone == null) {
                    withStyle(SpanStyle(color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha))) {
                        append("Pair a phone to start")
                    }
                } else if (phoneOnline) {
                    withStyle(SpanStyle(color = RiffRedesignWifiSync.mint, fontWeight = FontWeight.SemiBold)) {
                        append("Online now")
                    }
                    withStyle(SpanStyle(color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha))) {
                        append(" \u00b7 synced $syncedAgo")
                    }
                } else {
                    withStyle(SpanStyle(color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha))) {
                        append("Offline \u00b7 synced $syncedAgo")
                    }
                }
            }
            RiffText(
                text = subText,
                style = RiffRedesignWifiSync.devSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha),
                tracked = false,
                maxLines = 1,
                modifier = Modifier.padding(top = RiffRedesignWifiSync.devSubTop),
            )
        }

        // Bottom centered action pills (.pacts).
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = RiffRedesignWifiSync.actionsBottom),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.actionsGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (confirmingForget && phone != null) {
                RiffText(
                    text = "Forget ${phone.name}? To connect again, pair again.",
                    style = RiffRedesignWifiSync.panelSubStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                )
                WifiSyncActionPill(
                    label = "Confirm forget",
                    icon = null,
                    style = WifiSyncPillStyle.Danger,
                    onClick = onConfirmForget,
                    modifier = Modifier.testTag("wifi_sync_forget_confirm:${phone.id}"),
                )
                WifiSyncActionPill(
                    label = "Cancel",
                    icon = null,
                    style = WifiSyncPillStyle.Glass,
                    onClick = onCancelForget,
                )
            } else {
                // Gemini concept, change 1: one primary action for the moment (pair, turn on, retry, control the phone
                // while it plays, otherwise sync), Sync now beside it when it is not the primary, the rest under ⋯.
                val canControl = phone != null && phoneOnline && phoneTrack != null
                val primaryIsSync = phone != null && syncEnabled && phoneOnline && !canControl
                when {
                    phone == null -> WifiSyncActionPill(
                        label = "Pair a phone",
                        icon = RiffIcons.Add,
                        style = WifiSyncPillStyle.White,
                        enabled = syncEnabled,
                        onClick = onOpenPairing,
                        modifier = Modifier.testTag("wifi_sync_primary"),
                    )
                    !syncEnabled -> WifiSyncActionPill(
                        label = "Turn on sync",
                        icon = RiffIcons.Wifi,
                        style = WifiSyncPillStyle.White,
                        onClick = onTurnOn,
                        modifier = Modifier.testTag("wifi_sync_primary"),
                    )
                    !phoneOnline -> WifiSyncActionPill(
                        label = "Retry",
                        icon = RiffIcons.Refresh,
                        style = WifiSyncPillStyle.White,
                        onClick = onRetry,
                        modifier = Modifier.testTag("wifi_sync_primary"),
                    )
                    canControl -> WifiSyncActionPill(
                        label = "Control the phone",
                        icon = RiffIcons.Phone,
                        style = WifiSyncPillStyle.White,
                        onClick = onControlPhone,
                        modifier = Modifier.testTag("wifi_sync_control_phone"),
                    )
                    else -> WifiSyncActionPill(
                        label = "Sync now",
                        icon = RiffIcons.Refresh,
                        style = WifiSyncPillStyle.White,
                        onClick = onSyncNow,
                        modifier = Modifier.testTag("wifi_sync_now:${phone.id}"),
                    )
                }
                if (canControl && syncEnabled) {
                    WifiSyncActionPill(
                        label = "Sync now",
                        icon = RiffIcons.Refresh,
                        style = WifiSyncPillStyle.Glass,
                        onClick = onSyncNow,
                        modifier = Modifier.testTag("wifi_sync_now:${phone.id}"),
                    )
                }
                if (phone != null) {
                    WifiSyncMoreButton(
                        phone = phone,
                        phoneOnline = phoneOnline,
                        offerSync = !primaryIsSync && !(canControl && syncEnabled) && syncEnabled && phoneOnline,
                        offerControl = phoneOnline && !canControl,
                        onSyncNow = onSyncNow,
                        onCopySettings = onCopySettings,
                        onControlPhone = onControlPhone,
                        onRequestForget = onRequestForget,
                    )
                }
            }
        }
    }
}

/** The hero card's ⋯ button: the actions it does not show (Gemini concept, change 1). */
@Composable
private fun WifiSyncMoreButton(
    phone: PairedPhoneRecord,
    phoneOnline: Boolean,
    offerSync: Boolean,
    offerControl: Boolean,
    onSyncNow: () -> Unit,
    onCopySettings: () -> Unit,
    onControlPhone: () -> Unit,
    onRequestForget: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    val at = rememberPlacedBounds()
    val shape = CircleShape
    Box(
        Modifier
            .size(RiffRedesignWifiSync.moreButtonSize)
            .placedBounds(at)
            .riffGlass(RiffGlassRole.Pill, shape, tint = RiffColors.white.copy(alpha = RiffRedesignWifiSync.btnGlassBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignWifiSync.btnGlassRimAlpha), shape)
            .riffClickable(focusShape = shape, role = Role.Button, label = "More for ${phone.name}") { anchor = at.inWindow(); open = true }
            .testTag("wifi_sync_more:${phone.id}"),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(RiffIcons.MoreHoriz, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignWifiSync.moreIcon))
    }
    if (open) {
        RiffGlassPopup(
            expanded = true,
            onDismissRequest = { open = false },
            anchor = anchor,
            placement = PopupPlacement.Above,
            width = RiffRedesignWifiSync.actionsMenuWidth,
            paneTitle = "${phone.name} actions",
        ) {
            if (offerSync) RiffGlassMenuRow("Sync now", RiffIcons.Refresh, compact = true) { open = false; onSyncNow() }
            if (offerControl) RiffGlassMenuRow("Control the phone", RiffIcons.Phone, compact = true) { open = false; onControlPhone() }
            RiffGlassMenuRow("Copy settings from the phone", RiffIcons.Copy, enabled = phoneOnline, compact = true) { open = false; onCopySettings() }
            RiffGlassMenuDivider()
            RiffGlassMenuRow("Forget ${phone.name}", RiffIcons.Close, compact = true) { open = false; onRequestForget() }
        }
    }
}

@Composable
private fun WifiSyncPairAnotherCard(
    hasPhones: Boolean,
    qrPayload: String,
    enabled: Boolean,
    onOpenPairing: () -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignWifiSync.panelCorner)
    // Gemini concept, change 5: once a phone is paired, pairing folds to one quiet button.
    if (hasPhones) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignWifiSync.pairCollapsedHeight)
                .clip(shape)
                .background(RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelBgAlpha), shape)
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelRimAlpha), shape)
                .padding(horizontal = RiffRedesignWifiSync.panelPadX),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.pnewGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RiffText(
                text = "Scan a code with Riff on the phone.",
                style = RiffRedesignWifiSync.panelSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha),
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
            )
            WifiSyncActionPill(
                label = "Pair another phone",
                icon = RiffIcons.Add,
                style = WifiSyncPillStyle.Glass,
                compact = true,
                enabled = enabled,
                onClick = onOpenPairing,
                modifier = Modifier.testTag("wifi_sync_pair_button"),
            )
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignWifiSync.sideCardHeight)
            .clip(shape)
            .background(RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelBgAlpha), shape)
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignWifiSync.panelRimAlpha), shape)
            .padding(horizontal = RiffRedesignWifiSync.panelPadX, vertical = RiffRedesignWifiSync.panelPadY),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.pnewGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WifiSyncQrBox(
            payload = qrPayload,
            size = RiffRedesignWifiSync.qrSmallSize,
            corner = RiffRedesignWifiSync.qrSmallCorner,
            padding = RiffRedesignWifiSync.qrSmallPad,
        )
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = "Pair a phone",
                style = RiffRedesignWifiSync.panelTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            RiffText(
                text = "Show a code here, scan it with Riff on the phone, then click Allow.",
                style = RiffRedesignWifiSync.panelSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha),
                tracked = false,
                maxLines = 2,
                modifier = Modifier.padding(top = RiffRedesignWifiSync.pnewDescTop, bottom = RiffRedesignWifiSync.pnewDescBottom),
            )
            WifiSyncActionPill(
                label = "Pair a phone",
                icon = null,
                style = WifiSyncPillStyle.White,
                enabled = enabled,
                onClick = onOpenPairing,
                modifier = Modifier.testTag("wifi_sync_pair_button"),
            )
        }
    }
}

@Composable
private fun WifiSyncConnectionCard(
    syncEnabled: Boolean,
    listening: Boolean,
    address: String?,
    announce: AnnounceState,
    networkLabel: String,
    phoneName: String?,
    phoneOnline: Boolean,
    syncedAgo: String,
    onDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Gemini concept, change 2: one connection check in three steps, in place of the address list; Diagnostics stays
    // one click away for the details.
    WifiSyncPanel(modifier.fillMaxWidth().testTag("wifi_sync_connection")) {
        RiffText("Connection", style = RiffRedesignWifiSync.panelTitleStyle, color = RiffColors.white, tracked = false)
        Column(
            Modifier.padding(top = RiffRedesignWifiSync.checkTop),
            verticalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.checkRowGap),
        ) {
            WifiSyncCheckRow(
                ok = syncEnabled && listening,
                failed = syncEnabled && !listening,
                title = "Listening on this PC",
                detail = when {
                    !syncEnabled -> "Wi-Fi sync is off"
                    address != null -> address
                    else -> "Not listening"
                },
                detailTag = "wifi_sync_addresses",
            )
            WifiSyncCheckRow(
                ok = syncEnabled && announce is AnnounceState.Active,
                failed = syncEnabled && announce is AnnounceState.Failed,
                title = "Visible on $networkLabel",
                detail = when {
                    !syncEnabled -> "Wi-Fi sync is off"
                    announce is AnnounceState.Active -> "Phones nearby can find it"
                    announce is AnnounceState.Failed -> "Not announced; pair with the code instead"
                    else -> "Starting"
                },
            )
            WifiSyncCheckRow(
                ok = syncEnabled && phoneOnline,
                failed = false,
                title = phoneName?.let { "Linked to $it" } ?: "Linked to a phone",
                detail = when {
                    !syncEnabled -> "Wi-Fi sync is off"
                    phoneName == null -> "No phone paired yet"
                    phoneOnline -> "Synced $syncedAgo"
                    else -> "Open Riff on the phone, on the same Wi-Fi"
                },
            )
        }
        Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
        Row(
            Modifier.fillMaxWidth().padding(top = RiffRedesignWifiSync.kvTop),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RiffText("Problems?", style = RiffRedesignWifiSync.kvStyle, color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha), tracked = false)
            RiffText(
                text = "Diagnostics",
                style = RiffRedesignWifiSync.kvStyle.copy(
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = TextDecoration.Underline,
                ),
                color = RiffColors.white,
                tracked = false,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Diagnostics",
                        onClick = onDiagnostics,
                    )
                    .testTag("wifi_sync_diagnostics"),
            )
        }
    }
}

@Composable
private fun WifiSyncCheckRow(ok: Boolean, failed: Boolean, title: String, detail: String, detailTag: String? = null) {
    val dot = when {
        ok -> RiffRedesignWifiSync.mint
        failed -> RiffRedesignWifiSync.danger
        else -> RiffColors.muted
    }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.checkDotGap),
    ) {
        Box(Modifier.size(RiffRedesignWifiSync.checkDot).clip(CircleShape).background(dot, CircleShape))
        RiffText(title, style = RiffRedesignWifiSync.kvStyle.copy(fontWeight = FontWeight.SemiBold), color = RiffColors.white, tracked = false, maxLines = 1)
        RiffText(
            text = detail,
            style = RiffRedesignWifiSync.kvStyle,
            color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.devSubAlpha),
            tracked = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction).let { m -> detailTag?.let { m.testTag(it) } ?: m },
        )
    }
}

@Composable
private fun WifiSyncStepRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    whenText: String,
    live: Boolean,
    muted: Boolean,
    checked: Boolean,
    showTopDivider: Boolean,
    onToggle: (Boolean) -> Unit,
    showSwitch: Boolean = true,
) {
    val accent = LocalAccent.current
    Column(Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            Box(Modifier.fillMaxWidth().height(RiffRedesignShell.hairline).background(RiffColors.white.copy(alpha = RiffRedesignWifiSync.stepDividerAlpha)))
        }
        Row(
            Modifier.fillMaxWidth().height(RiffRedesignWifiSync.stepRowHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.stepRowGap),
        ) {
            val iconShape = RoundedCornerShape(RiffRedesignWifiSync.stepIconCorner)
            Box(
                Modifier
                    .size(RiffRedesignWifiSync.stepIconBox)
                    .clip(iconShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignWifiSync.stepIconBgAlpha), iconShape),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignWifiSync.stepIcon))
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(title, style = RiffRedesignWifiSync.stepTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                RiffText(
                    subtitle,
                    style = RiffRedesignWifiSync.stepSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.stepSubAlpha),
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val dotColor = when {
                live -> accent
                muted -> RiffColors.muted
                else -> RiffRedesignWifiSync.mint
            }
            Row(
                Modifier.padding(end = RiffRedesignWifiSync.stepWhenEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.stepWhenGap),
            ) {
                Box(Modifier.size(RiffRedesignWifiSync.stepDotSize).clip(CircleShape).background(dotColor, CircleShape))
                RiffText(whenText, style = RiffRedesignWifiSync.stepWhenStyle, color = dotColor, tracked = false, maxLines = 1)
            }
            if (showSwitch) WifiSyncPillSwitch(checked = checked, label = title, onToggle = onToggle)
        }
    }
}

@Composable
private fun WifiSyncCopySettingsCard(
    phoneName: String,
    choices: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WifiSyncPanel(modifier.testTag("wifi_sync_copy_panel")) {
        RiffText("Copy settings to $phoneName", style = RiffRedesignWifiSync.panelTitleStyle, color = RiffColors.white, tracked = false)
        RiffText(
            "One-time copy. Device settings do not stay synced after this.",
            style = RiffRedesignWifiSync.panelSubStyle,
            color = RiffColors.muted,
            tracked = false,
            modifier = Modifier.padding(top = RiffRedesignWifiSync.panelSubTop, bottom = RiffRedesignWifiSync.stepsListTop),
        )
        listOf(
            CopiedSettings.BACKGROUND to "Background",
            CopiedSettings.EQUALIZER to "Equalizer",
            CopiedSettings.CROSSFADE to "Crossfade",
            CopiedSettings.AUTOMIX to "Automix",
        ).forEach { (key, label) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = RiffSpace.tight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                RiffText(label, style = RiffRedesignWifiSync.stepTitleStyle, color = RiffColors.white, tracked = false)
                WifiSyncPillSwitch(checked = key in choices, label = label, onToggle = { on -> onToggle(key, on) })
            }
        }
        Row(
            Modifier.padding(top = RiffRedesignWifiSync.stepsListTop),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.actionsGap),
        ) {
            WifiSyncActionPill(
                label = "Copy to $phoneName",
                icon = RiffIcons.Copy,
                style = WifiSyncPillStyle.White,
                enabled = choices.isNotEmpty(),
                onClick = onConfirm,
            )
            WifiSyncActionPill(label = "Cancel", icon = null, style = WifiSyncPillStyle.Glass, onClick = onCancel)
        }
    }
}

/**
 * Locked Redesign v2 frosted Pair dialog (`19-wifi-sync-pair.png`, `19-wifi-sync.html .dialog`).
 * Rendered at the DesktopWorkspace root so its dimmer sits over the page and rail while keeping the player bar bright.
 */
@Composable
internal fun WifiSyncPairDialogOverlay(
    state: WifiSyncUiState,
    dispatch: HostCommandSink,
    nowProvider: () -> Long = System::currentTimeMillis,
) {
    val gallery = LocalWifiSyncGalleryOverride.current
    val activeCode = gallery?.pairCode ?: state.pairingCode
    val open = gallery?.pairDialogOpen == true || activeCode != null
    if (!open || activeCode == null) return

    val accent = LocalAccent.current
    var nowMs by remember { mutableLongStateOf(nowProvider()) }
    LaunchedEffect(state.pairingCode, state.pairingExpiresAtMs) {
        val expires = state.pairingExpiresAtMs
        if (gallery == null && state.pairingCode != null && expires != null) {
            pairingCountdownTicks(nowProvider = nowProvider).collect { tick ->
                nowMs = tick
                if (tick >= expires) dispatch(DesktopCommand.WifiSync(WifiSyncAction.RefreshPairing))
            }
        }
    }

    val remainingMs = gallery?.pairRemainingMs
        ?: state.pairingExpiresAtMs?.let { (it - nowMs).coerceAtLeast(0L) }
        ?: PAIRING_WINDOW_LIFETIME_MS
    val remainingFraction = (remainingMs.toFloat() / PAIRING_WINDOW_LIFETIME_MS.toFloat()).coerceIn(0f, 1f)
    val addresses = state.connectAddresses.ifEmpty { state.boundAddresses }
    val qrPayload = gallery?.qrPayloadOverride ?: remember(addresses.firstOrNull(), state.boundPort, state.deviceName) {
        encodeSyncPairingQr(addresses.firstOrNull() ?: "127.0.0.1", state.boundPort ?: 47120, state.deviceName.ifBlank { "Riff PC" })
    }
    val pendingPhone = gallery?.pendingPairPhoneName ?: state.pendingOneTapPair?.phoneName
    val pendingId = state.pendingOneTapPair?.requestId

    // Dimmer above page & rail, below PlayerBar.
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(RiffRedesignWifiSync.dimmerZIndex)
            .comesAndGoes(sheet = true, grows = false, veil = true)
            .background(Color.Black.copy(alpha = RiffRedesignWifiSync.pairDimmerAlpha))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                dispatch(DesktopCommand.WifiSync(WifiSyncAction.ClosePairing))
            }
            .testTag("wifi_sync_pair_dimmer"),
    )

    // Frosted Pair dialog centered at (50%, 47%).
    BoxWithConstraints(Modifier.fillMaxSize().zIndex(RiffRedesignWifiSync.overlayZIndex)) {
        val density = LocalDensity.current
        val maxH = with(density) { maxHeight.toPx() }
        val maxW = with(density) { maxWidth.toPx() }
        val dialogW = with(density) { RiffRedesignWifiSync.dialogWidth.coerceAtMost(maxWidth - RiffRedesignShell.edge).toPx() }
        var dialogH by remember { mutableStateOf(0) }
        val leftPx = ((maxW - dialogW) / 2f).coerceAtLeast(0f)
        val topPx = (maxH * RiffRedesignWifiSync.dialogCenterYFraction - dialogH / 2f).coerceAtLeast(0f)
        val shape = RoundedCornerShape(RiffRedesignWifiSync.dialogCorner)

        Row(
            Modifier
                .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                .comesAndGoes(sheet = true)
                .width(RiffRedesignWifiSync.dialogWidth.coerceAtMost(maxWidth - RiffRedesignShell.edge))
                .onGloballyPositioned { dialogH = it.size.height }
                .shadow(RiffRedesignWifiSync.dialogShadow, shape)
                .riffGlass(RiffGlassRole.Popup, shape, tint = RiffRedesignWifiSync.dialogSurface, readPage = true)
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignWifiSync.dialogRimAlpha), shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .padding(RiffRedesignWifiSync.dialogPad)
                .testTag("wifi_sync_pair_dialog"),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.dialogGap),
            verticalAlignment = Alignment.Top,
        ) {
            WifiSyncQrBox(
                payload = qrPayload,
                size = RiffRedesignWifiSync.dialogQrSize,
                corner = RiffRedesignWifiSync.dialogQrCorner,
                padding = RiffRedesignWifiSync.dialogQrPad,
            )
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText("Pair a phone", style = RiffRedesignWifiSync.dialogTitleStyle, color = RiffColors.white, tracked = false)
                RiffText(
                    text = "On the phone, open Riff \u2192 Settings \u2192 Devices \u2192 Pair with a PC and scan this, or type the code.",
                    style = RiffRedesignWifiSync.dialogDescStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignWifiSync.dialogDescAlpha),
                    tracked = false,
                    maxLines = 3,
                    modifier = Modifier.padding(top = RiffRedesignWifiSync.dialogDescTop),
                )
                RiffText(
                    text = formatPairingCode(activeCode),
                    style = RiffRedesignWifiSync.dialogCodeStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.padding(top = RiffRedesignWifiSync.dialogCodeTop).testTag("wifi_sync_pairing_code"),
                )
                Row(
                    Modifier.padding(top = RiffRedesignWifiSync.dialogTimerTop),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.dialogTimerGap),
                ) {
                    val barShape = RoundedCornerShape(RiffRedesignWifiSync.dialogBarCorner)
                    Box(
                        Modifier
                            .size(RiffRedesignWifiSync.dialogBarWidth, RiffRedesignWifiSync.dialogBarHeight)
                            .clip(barShape)
                            .background(RiffColors.white.copy(alpha = RiffRedesignWifiSync.dialogBarTrackAlpha), barShape),
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(remainingFraction)
                                .clip(barShape)
                                .background(accent, barShape),
                        )
                    }
                    RiffText(
                        text = "${formatCountdown(remainingMs)} left",
                        style = RiffRedesignWifiSync.panelSubStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        modifier = Modifier.testTag("wifi_sync_pairing_countdown"),
                    )
                }

                if (!pendingPhone.isNullOrBlank()) {
                    val askShape = RoundedCornerShape(RiffRedesignWifiSync.dialogAskCorner)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = RiffRedesignWifiSync.dialogAskTop)
                            .clip(askShape)
                            .background(RiffRedesignWifiSync.mint.copy(alpha = RiffRedesignWifiSync.dialogAskBgAlpha), askShape)
                            .border(RiffRedesignShell.hairline, RiffRedesignWifiSync.mint.copy(alpha = RiffRedesignWifiSync.dialogAskRimAlpha), askShape)
                            .padding(horizontal = RiffRedesignWifiSync.dialogAskPadX, vertical = RiffRedesignWifiSync.dialogAskPadY)
                            .testTag("wifi_sync_pair_ask"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.dialogAskGap),
                    ) {
                        RiffIcon(RiffIcons.Phone, tint = RiffRedesignWifiSync.mint, modifier = Modifier.size(RiffRedesignWifiSync.dialogAskIcon))
                        val askText = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(pendingPhone) }
                            append(" wants to pair")
                        }
                        RiffText(
                            text = askText,
                            style = RiffRedesignWifiSync.dialogAskStyle,
                            color = RiffColors.white,
                            tracked = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                        )
                        WifiSyncActionPill(
                            label = "Allow",
                            icon = null,
                            style = WifiSyncPillStyle.White,
                            compact = true,
                            onClick = {
                                if (pendingId != null) {
                                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.RespondOneTapPair(pendingId, allow = true)))
                                }
                            },
                            modifier = Modifier.testTag("wifi_sync_pair_allow"),
                        )
                    }
                }

                Row(
                    Modifier.padding(top = RiffRedesignWifiSync.dialogBtnsTop),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.actionsGap),
                ) {
                    WifiSyncActionPill(
                        label = "New code",
                        icon = null,
                        style = WifiSyncPillStyle.Glass,
                        onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing)) },
                    )
                    WifiSyncActionPill(
                        label = "Cancel",
                        icon = null,
                        style = WifiSyncPillStyle.Glass,
                        onClick = { dispatch(DesktopCommand.WifiSync(WifiSyncAction.ClosePairing)) },
                    )
                }
            }
        }
    }
}

/**
 * Locked Redesign v2 Device sheet over the player bar (`19-wifi-sync-sheet.png`).
 * Uses the shared [RedesignDeviceSheetCard] anchored at `end = 150 dp, bottom = 96 dp`.
 */
@Composable
internal fun BarRedesignDeviceSheetOverlay(
    open: Boolean,
    snapshot: HostSnapshot,
    dispatch: HostCommandSink,
    onDismiss: () -> Unit,
) {
    val gallery = LocalWifiSyncGalleryOverride.current
    val effectiveOpen = open || gallery?.deviceSheetOpen == true
    if (!effectiveOpen) return

    val connectedPhones = snapshot.wifiSync.pairedPhones.filter { it.id in snapshot.wifiSync.connectedPhoneIds }
    val primaryPhone = connectedPhones.firstOrNull()
    val phoneName = gallery?.deviceSheetPhoneName ?: primaryPhone?.name
    val initialRemote = snapshot.remoteTargetPeerId != null && primaryPhone?.id == snapshot.remoteTargetPeerId
    var selectedPhoneTab by remember(effectiveOpen, initialRemote) { mutableStateOf(initialRemote) }

    // Dimmer covers page & rail while keeping the bottom PlayerBar un-dimmed.
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(RiffRedesignWifiSync.dimmerZIndex)
            .comesAndGoes(sheet = true, grows = false, veil = true)
            .background(Color.Black.copy(alpha = RiffRedesignWifiSync.sheetDimmerAlpha))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .testTag("bar_device_sheet_dimmer"),
    )

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(RiffRedesignWifiSync.overlayZIndex)
            .padding(end = RiffRedesignWifiSync.barSheetEnd, bottom = RiffRedesignWifiSync.barSheetBottom)
            .comesAndGoes(TransformOrigin(1f, 1f), sheet = true),
        contentAlignment = Alignment.BottomEnd,
    ) {
        RedesignDeviceSheetCard(
            phoneName = phoneName,
            selectedPhoneTab = selectedPhoneTab,
            onSelectPhoneTab = { wantPhone ->
                selectedPhoneTab = wantPhone
                if (!wantPhone) {
                    dispatch(DesktopCommand.SetRemoteTarget(null))
                } else {
                    primaryPhone?.let { phone ->
                        if (snapshot.wifiSync.nowPlayingFor(phone.id)?.phoneTrack() != null) {
                            dispatch(DesktopCommand.SetRemoteTarget(phone.id))
                        }
                    }
                }
            },
            pcCanMove = snapshot.currentTrack.takeIf { it.id.isNotBlank() }?.toSyncSong() != null || gallery != null,
            phoneCanPull = primaryPhone?.let { snapshot.wifiSync.nowPlayingFor(it.id) != null } == true,
            onMoveToPhone = {
                onDismiss()
                primaryPhone?.let { dispatch(DesktopCommand.WifiSync(WifiSyncAction.HandOffToPhone(it.id))) }
            },
            onPullToPc = {
                onDismiss()
                primaryPhone?.let { dispatch(DesktopCommand.WifiSync(WifiSyncAction.SendRemote(it.id, RemoteCommand.RequestHandoff))) }
            },
            projectLyricsAsSwitch = true,
            projectLyricsOn = snapshot.projectingLyricsToPeerId != null && snapshot.projectingLyricsToPeerId == primaryPhone?.id,
            onProjectLyrics = {
                primaryPhone?.let { phone ->
                    val on = snapshot.projectingLyricsToPeerId == phone.id
                    dispatch(
                        DesktopCommand.WifiSync(
                            if (on) WifiSyncAction.StopProjectingLyricsToPhone(phone.id)
                            else WifiSyncAction.ProjectLyricsToPhone(phone.id),
                        ),
                    )
                }
            },
            fixtureOutputs = gallery?.deviceSheetOutputs,
            outputDevices = snapshot.outputDevices,
            chosenOutputId = heardOutputId(snapshot.outputDeviceId, snapshot.outputRouteState?.endpointId, snapshot.outputDevices.endpoints),
            onSelectOutput = { id ->
                onDismiss()
                dispatch(DesktopCommand.SetOutputDevice(id))
            },
            onDismiss = onDismiss,
        )
    }
}

/**
 * Locked Redesign v2 Remote Player Bar (`.rbar`, `19-wifi-sync-remote.png`, `LOCKED.md` "Wi-Fi sync").
 * Shown along the window's bottom when this PC is controlling playback on a paired phone.
 */
@Composable
internal fun RedesignRemotePlayerBar(
    currentTrack: SongItem,
    isPlaying: Boolean,
    position: State<Long>,
    volume: Float,
    remoteName: String,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onOpenFocusedPlayer: () -> Unit,
    onPlayHereInstead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val barShape = RoundedCornerShape(RiffRedesignWifiSync.rbarCorner)
    val duration = currentTrack.durationMs.coerceAtLeast(1L)
    // Read while drawing, so the clock does not rebuild the glass bar ten times a second.
    val progress: () -> Float = { (position.value.toFloat() / duration.toFloat()).coerceIn(0f, 1f) }

    Box(
        modifier
            .fillMaxWidth()
            .height(RiffRedesignWifiSync.rbarHeight)
            .blockInputBehind()
            .testTag("remote_player_bar"),
    ) {
        RiffGlassSurface(
            RiffGlassRole.Dock,
            Modifier
                .fillMaxSize()
                .border(RiffRedesignWifiSync.rbarRimWidth, accent.copy(alpha = RiffRedesignWifiSync.rbarRimAlpha), barShape),
            barShape,
            readPage = true,
        ) {
            Box(Modifier.matchParentSize().background(RiffRedesignWifiSync.remoteBarSurface))
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = RiffRedesignWifiSync.rbarPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rbarGap),
            ) {
                // Left: 52 dp cover + title + pink "Playing on <phone>" (clicking opens full player).
                Row(
                    Modifier
                        .riffClickable(role = Role.Button, label = "Open the player", hover = HoverKind.None, onClick = onOpenFocusedPlayer),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rbarGap),
                ) {
                    Box(
                        Modifier
                            .size(RiffRedesignWifiSync.rbarCover)
                            .clip(RoundedCornerShape(RiffRedesignWifiSync.rbarCoverCorner))
                            .trackArtwork(currentTrack),
                    )
                    Column {
                        RiffText(
                            text = currentTrack.title,
                            style = RiffRedesignWifiSync.rbarTitleStyle,
                            color = RiffColors.white,
                            tracked = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rbarStatusGap),
                        ) {
                            RiffIcon(
                                RiffIcons.Phone,
                                tint = accent,
                                modifier = Modifier.size(RiffRedesignWifiSync.rbarStatusIcon),
                            )
                            RiffText(
                                text = "Playing on $remoteName",
                                style = RiffRedesignWifiSync.rbarStatusStyle,
                                color = accent,
                                tracked = false,
                                maxLines = 1,
                                modifier = Modifier.semantics { contentDescription = "Playback status" },
                            )
                        }
                    }
                }

                // Center: Previous, white 52 dp Play/Pause, Next.
                Row(
                    Modifier.weight(RiffRedesignShell.fullFraction),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rbarMidGap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(RiffRedesignWifiSync.rbarBtnSize)
                            .clip(CircleShape)
                            .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Previous", onClick = onPrevious)
                            .semantics { contentDescription = "Previous" },
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(RiffIcons.Previous, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignWifiSync.rbarBtnIcon))
                    }
                    val playLabel = if (isPlaying) "Pause" else "Play"
                    Box(
                        Modifier
                            .size(RiffRedesignWifiSync.rbarBigBtnSize)
                            .clip(CircleShape)
                            .background(RiffColors.white, CircleShape)
                            .riffClickable(focusShape = CircleShape, role = Role.Button, label = playLabel, onClick = onTogglePlay)
                            .semantics { contentDescription = playLabel },
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(
                            if (isPlaying) RiffIcons.Pause else RiffIcons.Play,
                            tint = Color.Black,
                            modifier = Modifier.size(RiffRedesignWifiSync.rbarBtnIcon),
                        )
                    }
                    Box(
                        Modifier
                            .size(RiffRedesignWifiSync.rbarBtnSize)
                            .clip(CircleShape)
                            .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Next", onClick = onNext)
                            .semantics { contentDescription = "Next" },
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(RiffIcons.Next, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignWifiSync.rbarBtnIcon))
                    }
                }

                // Right: Phone volume bar (28 dp interactive hit target around 4 dp visual track + wheel + optimistic follow, owner #11)
                // + "Play here instead" pink pill.
                run {
                    val effectiveVol = if (volume >= 0f) volume.coerceIn(0f, 1f) else 0.5f
                    var holding by remember { mutableStateOf(false) }
                    val follow = rememberSliderFollow(effectiveVol, holding)
                    val shownVol = (follow.value ?: effectiveVol).coerceIn(0f, 1f)
                    val latestOnVolumeChange by rememberUpdatedState(onVolumeChange)
                    fun setVol(next: Float) {
                        val v = next.coerceIn(0f, 1f)
                        follow.value = v
                        latestOnVolumeChange(v)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rbarVolGap),
                    ) {
                        RiffIcon(RiffIcons.Phone, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignWifiSync.rbarVolIcon))
                        val volShape = RoundedCornerShape(RiffRedesignWifiSync.rbarVolBarCorner)
                        @OptIn(ExperimentalComposeUiApi::class)
                        Box(
                            Modifier
                                .width(RiffRedesignWifiSync.rbarVolBarWidth)
                                .height(RiffRedesignWifiSync.rbarBtnSize)
                                .onPointerEvent(PointerEventType.Scroll) { event ->
                                    val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                    if (delta != 0f) {
                                        setVol(shownVol - (if (delta < 0f) -1f else 1f) * RiffPlayerBar.WHEEL_STEP)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown()
                                        down.consume()
                                        fun at(x: Float) = x / size.width.coerceAtLeast(1)
                                        holding = true
                                        setVol(at(down.position.x))
                                        try {
                                            while (true) {
                                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break
                                                change.consume()
                                                setVol(at(change.position.x))
                                            }
                                        } finally {
                                            holding = false
                                        }
                                    }
                                }
                                .semantics { contentDescription = "Phone volume" },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(RiffRedesignWifiSync.rbarVolBarHeight)
                                    .clip(volShape)
                                    .background(RiffColors.white.copy(alpha = RiffRedesignWifiSync.rbarVolTrackAlpha), volShape),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(shownVol)
                                        .clip(volShape)
                                        .background(RiffColors.white, volShape),
                                )
                            }
                        }
                        RiffText("Phone volume", style = RiffRedesignWifiSync.rbarVolStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                    }
                }

                val backShape = RoundedCornerShape(RiffRedesignWifiSync.rbarBackCorner)
                Row(
                    Modifier
                        .height(RiffRedesignWifiSync.rbarBackHeight)
                        .clip(backShape)
                        .background(accent.copy(alpha = RiffRedesignWifiSync.rbarBackBgAlpha), backShape)
                        .riffClickable(focusShape = backShape, role = Role.Button, label = "Play here instead", onClick = onPlayHereInstead)
                        .semantics { contentDescription = "Play here instead" }
                        .padding(horizontal = RiffRedesignWifiSync.rbarBackPadX)
                        .testTag("remote_bar_play_here"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.rbarBackGap),
                ) {
                    RiffIcon(RiffIcons.Computer, tint = accent, modifier = Modifier.size(RiffRedesignWifiSync.rbarBackIcon))
                    RiffText("Play here instead", style = RiffRedesignWifiSync.rbarBackStyle, color = accent, tracked = false, maxLines = 1)
                }
            }
        }

        // Top pink progress bar (.tl).
        val tlShape = RoundedCornerShape(RiffRedesignWifiSync.rbarTimelineCorner)
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(horizontal = RiffRedesignWifiSync.rbarTimelineInset)
                .offset(y = -RiffRedesignWifiSync.rbarTimelineOverhang)
                .height(RiffRedesignWifiSync.rbarTimelineHeight)
                .clip(tlShape)
                .background(RiffColors.white.copy(alpha = RiffRedesignWifiSync.rbarTimelineTrackAlpha), tlShape)
                .pointerInput(duration) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeek((frac * duration).toLong())
                    }
                }
                .semantics { contentDescription = "Playback seek slider" },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val radius = CornerRadius(RiffRedesignWifiSync.rbarTimelineCorner.toPx())
                        drawRoundRect(accent, size = Size(size.width * progress(), size.height), cornerRadius = radius)
                    },
            )
        }
    }
}

private enum class WifiSyncPillStyle { White, Glass, Danger }

@Composable
private fun WifiSyncActionPill(
    label: String,
    icon: ImageVector?,
    style: WifiSyncPillStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(RiffRedesignWifiSync.btnCorner)
    val height = if (compact) RiffRedesignWifiSync.btnCompactHeight else RiffRedesignWifiSync.btnHeight
    val bg = when (style) {
        WifiSyncPillStyle.White -> RiffColors.white
        WifiSyncPillStyle.Glass -> RiffColors.white.copy(alpha = RiffRedesignWifiSync.btnGlassBgAlpha)
        WifiSyncPillStyle.Danger -> RiffRedesignWifiSync.danger.copy(alpha = RiffRedesignWifiSync.btnDangerBgAlpha)
    }
    val fg = when (style) {
        WifiSyncPillStyle.White -> Color.Black
        WifiSyncPillStyle.Glass -> RiffColors.white
        WifiSyncPillStyle.Danger -> RiffRedesignWifiSync.danger
    }
    val padStart = if (compact || icon == null) RiffRedesignWifiSync.btnCompactPadX else RiffRedesignWifiSync.btnPadStart
    val padEnd = if (compact) RiffRedesignWifiSync.btnCompactPadX else RiffRedesignWifiSync.btnPadEnd
    val surfaceMod = when (style) {
        WifiSyncPillStyle.White -> Modifier.clip(shape).background(RiffColors.white, shape)
        WifiSyncPillStyle.Glass -> Modifier
            .riffGlass(RiffGlassRole.Pill, shape, tint = RiffColors.white.copy(alpha = RiffRedesignWifiSync.btnGlassBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignWifiSync.btnGlassRimAlpha), shape)
        WifiSyncPillStyle.Danger -> Modifier
            .riffGlass(RiffGlassRole.Pill, shape, tint = RiffRedesignWifiSync.danger.copy(alpha = RiffRedesignWifiSync.btnDangerBgAlpha))
            .border(RiffRedesignShell.hairline, RiffRedesignWifiSync.danger.copy(alpha = RiffRedesignWifiSync.btnGlassRimAlpha), shape)
    }
    Row(
        modifier
            .height(height)
            .then(surfaceMod)
            .riffClickable(focusShape = shape, role = Role.Button, label = label, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(start = padStart, end = padEnd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignWifiSync.btnGap),
    ) {
        if (icon != null) {
            RiffIcon(icon, tint = fg, modifier = Modifier.size(RiffRedesignWifiSync.btnIcon))
        }
        RiffText(label, style = RiffRedesignWifiSync.btnStyle, color = fg, tracked = false, maxLines = 1)
    }
}

@Composable
private fun WifiSyncPillSwitch(
    checked: Boolean,
    label: String,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignWifiSync.switchCorner)
    Box(
        modifier
            .riffClickable(focusShape = shape, role = Role.Switch, label = label, hover = HoverKind.None, onClick = { onToggle(!checked) })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RiffLiquidSwitch(checked = checked, onCheckedChange = onToggle)
    }
}

@Composable
private fun WifiSyncSegTab(
    label: String,
    selected: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val fg = if (selected) Color.Black else RiffColors.white.copy(alpha = RiffRedesignWifiSync.segOffTextAlpha)
    Box(
        modifier
            .height(RiffRedesignWifiSync.segItemHeight)
            .clip(shape)
            .background(if (selected) RiffColors.white else Color.Transparent, shape)
            .riffClickable(focusShape = shape, role = Role.Tab, label = label, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        RiffText(label, style = RiffRedesignWifiSync.segStyle, color = fg, tracked = false, maxLines = 1)
    }
}

@Composable
private fun WifiSyncQrBox(
    payload: String,
    size: Dp,
    corner: Dp,
    padding: Dp,
) {
    val matrix = remember(payload) { blendMatrix(payload) }
    val shape = RoundedCornerShape(corner)
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(Color.White, shape)
            .padding(padding),
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .testTag("wifi_sync_qr_code")
                .semantics { contentDescription = "Wi-Fi sync pairing QR code" },
        ) {
            val cell = floor(minOf(this.size.width, this.size.height) / matrix.width).coerceAtLeast(1f)
            val left = floor((this.size.width - cell * matrix.width) / 2f)
            val top = floor((this.size.height - cell * matrix.height) / 2f)
            for (y in 0 until matrix.height) {
                var x = 0
                while (x < matrix.width) {
                    if (!matrix[x, y]) {
                        x++
                        continue
                    }
                    val start = x
                    while (x < matrix.width && matrix[x, y]) x++
                    drawRect(
                        Color.Black,
                        Offset(left + start * cell, top + y * cell),
                        Size((x - start) * cell, cell),
                    )
                }
            }
        }
    }
}
