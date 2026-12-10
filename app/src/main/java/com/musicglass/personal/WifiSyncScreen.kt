package com.musicglass.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncPairingQr
import com.musicglass.sync.parseSyncPairingQr
import com.musicglass.sync.parseTypedAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a failed pairing or connection says, in words (plan 1.8 for the Wi-Fi that keeps devices apart). */
internal fun wifiSyncProblem(failure: Throwable?): String = when (failure) {
    is SyncUnreachable -> string(R.string.wifi_sync_unreachable)
    is SyncFailure.WrongCode -> string(R.string.wifi_sync_wrong_code)
    is SyncFailure.NotPairing -> string(R.string.wifi_sync_not_pairing)
    is SyncFailure.TooManyTries -> string(R.string.wifi_sync_too_many_tries)
    is SyncFailure.UnknownDevice -> string(R.string.wifi_sync_unknown_device)
    is SyncFailure.Version -> string(if (failure.theirs < com.musicglass.sync.SYNC_MIN_VERSION) R.string.wifi_sync_laptop_too_old else R.string.wifi_sync_phone_too_old)
    is SyncFailure.NotAuthentic -> string(R.string.wifi_sync_not_authentic)
    is SyncFailure.Timeout, is SyncFailure.Closed -> string(R.string.wifi_sync_dropped)
    else -> string(R.string.wifi_sync_failed)
}

private fun whenText(at: Long): String = if (at <= 0) string(R.string.wifi_sync_never)
    else android.text.format.DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()

/** Holds a scanned `riff-sync://pair?...` target arriving from MainActivity so [WifiSyncScreen] launches One-Tap Pairing immediately. */
internal object PendingWifiSyncQr {
    val pending = kotlinx.coroutines.flow.MutableStateFlow<SyncPairingQr?>(null)
}

/**
 * Wi-Fi sync screen (plan Phases 1–4): Sync on/off (18), laptops on Wi-Fi, pairing, status/errors (17), one-time settings
 * copy (20). Laid out after Gemini's streamlined concept (owner, 10 December 2026): see WifiSyncScreenParts.kt.
 */
@Composable internal fun WifiSyncScreen(model: ShellModel, bottom: Dp, onNotice: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { WifiSyncStore.get(context) }
    var found by remember { mutableStateOf(emptyList<FoundLaptop>()) }
    var searchedLong by remember { mutableStateOf(false) }
    val storeChanges by store.changes.collectAsStateWithLifecycle()
    var revision by remember { mutableIntStateOf(0) }
    val syncEnabled = remember(revision, storeChanges) { store.isSyncEnabled() }
    val paired = remember(revision, storeChanges) { store.laptops() }
    // Pairing: one-tap with a found laptop, scanned QR, or 8-digit code fallback / typed address (plan 1.5).
    var pairSheet by remember { mutableStateOf(false) }
    var pairMode by remember { mutableIntStateOf(0) }
    var managing by remember { mutableStateOf<PairedLaptop?>(null) }
    var qrProblem by remember { mutableStateOf<String?>(null) }
    var oneTap by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var oneTapCode by remember { mutableStateOf<String?>(null) }
    var oneTapProblem by remember { mutableStateOf<String?>(null) }
    var pairing by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var pairingName by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var forgetting by remember { mutableStateOf<PairedLaptop?>(null) }
    var checking by remember { mutableStateOf<String?>(null) }
    var checkRun by remember { mutableIntStateOf(0) }
    var checkResult by remember { mutableStateOf<SyncTestResult?>(null) }
    var syncing by remember { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf<PairedLaptop?>(null) }
    var copyChoices by remember { mutableStateOf(CopiedSettings.names) }
    var copyBusy by remember { mutableStateOf(false) }

    val pendingQr by PendingWifiSyncQr.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingQr) {
        val qr = pendingQr ?: return@LaunchedEffect
        PendingWifiSyncQr.pending.compareAndSet(qr, null)
        pairingName = qr.name
        oneTap = qr.host to qr.port
    }

    DisposableEffect(context) {
        val discovery = WifiSyncDiscovery(context) { found = it }
        discovery.start()
        onDispose { discovery.stop() }
    }
    LaunchedEffect(Unit) { delay(10_000); searchedLong = true }

    fun closePairing() { pairing = null; code = ""; problem = null }

    oneTap?.let { (host, port) ->
        LaunchedEffect(host, port) {
            oneTapCode = null
            oneTapProblem = null
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(WifiSyncPhone.pairOneTap(store, host, port, onCode = { sas -> oneTapCode = sas }))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            result.onSuccess { laptop ->
                uiHaptic(HapticCue.Confirm)
                oneTap = null
                oneTapCode = null
                revision++
                onNotice(string(R.string.wifi_sync_paired, laptop.name))
            }.onFailure { err ->
                uiHaptic(HapticCue.Reject)
                oneTapProblem = wifiSyncProblem(err)
            }
        }
        FrostedAlertDialog(
            onDismissRequest = { oneTap = null; oneTapCode = null; oneTapProblem = null },
            title = { Text(string(R.string.wifi_sync_pair_title, pairingName)) },
            text = {
                Column {
                    val err = oneTapProblem
                    val sas = oneTapCode
                    when {
                        err != null -> Text(err, color = Pink, modifier = Modifier.testTag("wifi_sync_onetap_problem"))
                        sas != null -> Text(
                            string(R.string.wifi_sync_onetap_allow, pairingName, sas),
                            modifier = Modifier.testTag("wifi_sync_onetap_code"),
                        )
                        else -> Text(string(R.string.wifi_sync_onetap_connecting, pairingName))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("wifi_sync_use_code"),
                    onClick = {
                        oneTap = null; oneTapCode = null; oneTapProblem = null
                        pairing = host to port
                    },
                ) { Text(string(R.string.wifi_sync_use_code)) }
            },
            dismissButton = {
                TextButton(onClick = { oneTap = null; oneTapCode = null; oneTapProblem = null }) {
                    Text(string(R.string.cancel))
                }
            },
        )
    }

    pairing?.let { (host, port) ->
        FrostedAlertDialog(onDismissRequest = { if (!busy) closePairing() },
            title = { Text(string(R.string.wifi_sync_pair_title, pairingName)) },
            text = { Column {
                Text(problem ?: string(R.string.wifi_sync_code_help), modifier = Modifier.testTag(if (problem == null) "wifi_sync_code_help" else "wifi_sync_problem"))
                OutlinedTextField(code, { typed -> code = typed.filter(Char::isDigit).take(8) }, singleLine = true, label = { Text(string(R.string.wifi_sync_code)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().padding(top = RiffSpace.item).testTag("wifi_sync_code"))
            } },
            confirmButton = { TextButton(enabled = !busy && code.length == 8, modifier = Modifier.testTag("wifi_sync_pair_confirm"), onClick = {
                busy = true; problem = null
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        try { Result.success(WifiSyncPhone.pair(store, host, port, code)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
                    }
                    busy = false
                    result.onSuccess { laptop -> uiHaptic(HapticCue.Confirm); closePairing(); revision++; onNotice(string(R.string.wifi_sync_paired, laptop.name)) }
                        .onFailure { uiHaptic(HapticCue.Reject); problem = wifiSyncProblem(it); code = "" }
                }
            }) { Text(string(R.string.wifi_sync_pair)) } },
            dismissButton = { TextButton(enabled = !busy, onClick = ::closePairing) { Text(string(R.string.cancel)) } })
    }

    forgetting?.let { laptop ->
        FrostedAlertDialog(onDismissRequest = { forgetting = null }, title = { Text(string(R.string.wifi_sync_forget_title, laptop.name)) },
            text = { Text(string(R.string.wifi_sync_forget_detail)) },
            confirmButton = { TextButton(modifier = Modifier.testTag("wifi_sync_forget_confirm"), onClick = {
                store.forget(laptop.id); phoneSyncLog(context).forgetPeer(laptop.id); forgetting = null; revision++; uiHaptic(HapticCue.Confirm)
            }) { Text(string(R.string.wifi_sync_forget), color = Pink) } },
            dismissButton = { TextButton({ forgetting = null }) { Text(string(R.string.cancel)) } })
    }

    copying?.let { laptop ->
        val options = listOf(
            CopiedSettings.BACKGROUND to R.string.wifi_sync_copy_background,
            CopiedSettings.EQUALIZER to R.string.wifi_sync_copy_equalizer,
            CopiedSettings.CROSSFADE to R.string.wifi_sync_copy_crossfade,
            CopiedSettings.AUTOMIX to R.string.wifi_sync_copy_automix,
        )
        FrostedAlertDialog(onDismissRequest = { if (!copyBusy) copying = null },
            modifier = Modifier.testTag("wifi_sync_copy_dialog"),
            title = { Text(string(R.string.wifi_sync_copy_title, laptop.name)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                Text(string(R.string.wifi_sync_copy_detail), color = Muted, fontSize = RiffType.detail)
                options.forEach { (key, labelRes) ->
                    SettingsToggleRow(string(labelRes), key in copyChoices, { on ->
                        uiHaptic()
                        copyChoices = if (on) copyChoices + key else copyChoices - key
                    }, Icons.Rounded.Sync, "wifi_sync_copy_opt_$key")
                }
            } },
            confirmButton = { TextButton(enabled = !copyBusy && copyChoices.isNotEmpty(), modifier = Modifier.testTag("wifi_sync_copy_confirm"), onClick = {
                copyBusy = true
                val values = phoneCopyableSettings(context, copyChoices)
                val activeLink = wifiSyncLink?.takeIf { it.connected?.id == laptop.id }
                scope.launch {
                    val result = if (activeLink != null && activeLink.copySettings(values)) Result.success(Unit)
                    else withContext(Dispatchers.IO) {
                        try { copySettingsOnce(store, laptop, found.firstOrNull { it.id == laptop.id }, values); Result.success(Unit) }
                        catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
                    }
                    copyBusy = false; copying = null; revision++
                    result.onSuccess { uiHaptic(HapticCue.Confirm); onNotice(string(R.string.wifi_sync_copy_sent, laptop.name)) }
                        .onFailure { uiHaptic(HapticCue.Reject); onNotice(wifiSyncProblem(it)) }
                }
            }) { Text(string(R.string.wifi_sync_copy_confirm, laptop.name), color = Pink) } },
            dismissButton = { TextButton(enabled = !copyBusy, onClick = { copying = null }) { Text(string(R.string.cancel)) } })
    }

    // The connection check opens under the link badge (Gemini's concept: Test connection and its result in one place).
    checking?.let { id ->
        val laptop = paired.firstOrNull { it.id == id }
        LaunchedEffect(id, checkRun) {
            checkResult = null
            if (laptop != null) checkResult = withContext(Dispatchers.IO) { WifiSyncPhone.test(store, laptop, found.firstOrNull { it.id == laptop.id }) }
            revision++
        }
    }
    fun runCheck(laptop: PairedLaptop) { checking = laptop.id; checkRun++ }

    managing?.let { laptop ->
        GlassSheet(onDismissRequest = { managing = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block).padding(bottom = RiffSpace.item)) {
                Text(string(R.string.wifi_sync_manage_title, laptop.name), color = White, fontSize = RiffType.heading, fontWeight = FontWeight.Bold)
                Text(listOfNotNull(laptop.host, string(R.string.wifi_sync_manage_detail, whenText(laptop.syncedAt))).joinToString(" · "),
                    color = Muted, fontSize = RiffType.detail)
            }
            SyncSheetRow(string(R.string.wifi_sync_copy_settings), string(R.string.wifi_sync_copy_row_detail), "wifi_sync_copy_${laptop.id}") {
                managing = null; copyChoices = CopiedSettings.names; copying = laptop
            }
            SyncSheetRow(string(R.string.wifi_sync_check_run), string(R.string.wifi_sync_check_run_detail), "wifi_sync_test_${laptop.id}") {
                managing = null; runCheck(laptop)
            }
            SyncSheetRow(string(R.string.diagnostics), string(R.string.wifi_sync_diagnostics_detail), "wifi_sync_diagnostics_${laptop.id}") {
                managing = null; model.push(Route.Settings(SettingsSection.Diagnostics))
            }
            SyncSheetRow(string(R.string.wifi_sync_forget), null, "wifi_sync_forget_${laptop.id}", danger = true) {
                managing = null; forgetting = laptop
            }
            Spacer(Modifier.height(RiffSpace.block))
        }
    }

    // One sheet for every way to pair: laptops on this Wi-Fi, the PC's QR code, or an address (Gemini's concept).
    if (pairSheet) GlassSheet(onDismissRequest = { pairSheet = false; qrProblem = null }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block).padding(bottom = RiffSpace.block),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Text(string(R.string.wifi_sync_pair_pc), color = White, fontSize = RiffType.heading, fontWeight = FontWeight.Bold)
            val modes = buildList {
                add(string(R.string.wifi_sync_pair_nearby))
                add(string(R.string.wifi_sync_pair_qr))
                add(string(R.string.wifi_sync_pair_address))
            }
            val addressMode = modes.lastIndex
            val qrMode = 1
            GlassSegmented(modes, pairMode.coerceIn(0, addressMode), { pairMode = it; qrProblem = null }, "wifi_sync_pair_modes")
            when (pairMode.coerceIn(0, addressMode)) {
                0 -> {
                    val unpaired = found.filter { f -> paired.none { it.id == f.id } }
                    if (unpaired.isEmpty()) BentoHelp(string(if (searchedLong) R.string.wifi_sync_none_found else R.string.wifi_sync_looking))
                    else BentoHelp(string(R.string.wifi_sync_pair_nearby_help))
                    unpaired.forEach { laptop ->
                        SyncSheetRow(laptop.name, string(R.string.wifi_sync_tap_to_pair, laptop.host), "wifi_sync_found_${laptop.service}") {
                            pairSheet = false; pairingName = laptop.name; oneTap = laptop.host to laptop.port
                        }
                    }
                }
                qrMode -> {
                    Text(qrProblem ?: string(R.string.wifi_sync_scan_qr_help), color = if (qrProblem != null) Pink else Muted, fontSize = RiffType.detail)
                    QrScan(
                        modifier = Modifier.fillMaxWidth().height(RiffQrScanner.height).clip(RoundedCornerShape(RiffRadius.card)),
                    ) { raw ->
                        val parsedQr = parseSyncPairingQr(raw)
                        val fallbackAddr = if (parsedQr == null) parseTypedAddress(raw) else null
                        when {
                            parsedQr != null -> {
                                uiHaptic(HapticCue.Confirm); pairSheet = false; qrProblem = null
                                pairingName = parsedQr.name; oneTap = parsedQr.host to parsedQr.port
                            }
                            fallbackAddr != null -> {
                                uiHaptic(HapticCue.Confirm); pairSheet = false; qrProblem = null
                                pairingName = fallbackAddr.first; oneTap = fallbackAddr
                            }
                            else -> qrProblem = string(R.string.wifi_sync_scan_qr_wrong)
                        }
                    }
                }
                else -> {
                    BentoHelp(string(R.string.wifi_sync_by_address_help))
                    OutlinedTextField(address, { address = it.take(120) }, singleLine = true, label = { Text(string(R.string.wifi_sync_address)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth().testTag("wifi_sync_address"))
                    SyncPrimaryPill(string(R.string.wifi_sync_connect), parseTypedAddress(address) != null, "wifi_sync_address_next", Modifier.fillMaxWidth()) {
                        val parsed = parseTypedAddress(address) ?: return@SyncPrimaryPill
                        pairSheet = false; pairingName = parsed.first; oneTap = parsed
                    }
                }
            }
        }
    }

    fun syncNow(laptop: PairedLaptop) {
        syncing = laptop.id
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try { Result.success(syncWithLaptop(store, laptop, found.firstOrNull { it.id == laptop.id }, phoneSyncStore(context))) }
                catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
            }
            syncing = null; revision++
            result.onSuccess { uiHaptic(HapticCue.Confirm); onNotice(string(R.string.wifi_sync_synced, laptop.name)) }
                .onFailure { uiHaptic(HapticCue.Reject); onNotice(wifiSyncProblem(it)) }
        }
    }

    SettingsPage(model, bottom, string(R.string.wifi_sync)) {
        item { Text(string(R.string.wifi_sync_detail), color = Muted, fontSize = RiffType.detail) }
        item(key = "master_toggle") {
            BentoTile(Modifier.fillMaxWidth(), lit = syncEnabled, tag = "wifi_sync_master") {
                SettingsToggleRow(string(R.string.wifi_sync_enabled_toggle), syncEnabled, { on ->
                    uiHaptic(); store.setSyncEnabled(on); revision++
                }, Icons.Rounded.Sync, "wifi_sync_master_toggle")
                if (!syncEnabled) BentoHelp(string(R.string.wifi_sync_off_detail))
            }
        }
        if (paired.isEmpty()) item(key = "unpaired") {
            // Nothing paired yet: the card offers the one thing there is to do.
            BentoTile(Modifier.fillMaxWidth(), tag = "wifi_sync_paired") {
                SyncDeviceStage(phonePlaying = false, laptopName = string(R.string.wifi_sync_none_paired),
                    laptopState = string(R.string.wifi_sync_state_offline), online = false,
                    badge = string(R.string.wifi_sync_badge_waiting), onLinkTap = null, tag = "wifi_sync_link_none")
                SyncPrimaryPill(string(R.string.wifi_sync_pair_pc), true, "wifi_sync_pair_open", Modifier.fillMaxWidth()) {
                    pairMode = 0; pairSheet = true
                }
            }
        }
        // A PC that turned up on this Wi-Fi and is not paired surfaces by itself; otherwise pairing waits behind one pill.
        val newcomer = found.firstOrNull { f -> paired.none { it.id == f.id } }
        if (paired.isNotEmpty() && newcomer != null) item(key = "nearby") {
            BentoTile(Modifier.fillMaxWidth(), lit = true, tint = Sky, tag = "wifi_sync_found") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BentoTitle(string(R.string.wifi_sync_new_nearby))
                        BentoHelp(string(R.string.wifi_sync_tap_to_pair, newcomer.name))
                    }
                    SyncPrimaryPill(string(R.string.wifi_sync_pair), true, "wifi_sync_found_${newcomer.service}") {
                        pairingName = newcomer.name; oneTap = newcomer.host to newcomer.port
                    }
                }
            }
        }
        paired.forEach { laptop ->
            item(key = "laptop_${laptop.id}") {
                val link = wifiSyncLink
                val linked = link?.connected?.id == laptop.id
                val online = linked && syncEnabled && laptop.syncEnabled
                val now = if (linked) link?.handler?.laptopPlaying else null
                val laptopPlaying = online && now?.playing == true
                val phonePlaying = link?.phonePlaying == true
                val canSync = syncing == null && syncEnabled && laptop.syncEnabled
                val result = checkResult.takeIf { checking == laptop.id }
                BentoTile(Modifier.fillMaxWidth(), lit = online, tint = Mint, tag = "wifi_sync_laptop_${laptop.id}") {
                    SyncDeviceStage(
                        phonePlaying = phonePlaying && !laptopPlaying,
                        laptopName = laptop.name,
                        laptopState = when {
                            online -> string(R.string.wifi_sync_state_online, whenText(laptop.syncedAt))
                            !laptop.syncEnabled -> string(R.string.wifi_sync_laptop_off)
                            else -> string(R.string.wifi_sync_state_offline)
                        },
                        online = online,
                        badge = when {
                            !syncEnabled || !laptop.syncEnabled -> string(R.string.wifi_sync_badge_paused)
                            online -> result?.roundTripMs?.let { string(R.string.wifi_sync_badge_same_wifi_ms, it) } ?: string(R.string.wifi_sync_badge_same_wifi)
                            else -> string(R.string.wifi_sync_badge_waiting)
                        },
                        onLinkTap = { runCheck(laptop) },
                        tag = "wifi_sync_link_${laptop.id}",
                    )
                    if (laptop.lastSummary.isNotBlank()) {
                        Text(string(R.string.wifi_sync_last_change, laptop.lastSummary), color = Muted, fontSize = RiffType.detail,
                            modifier = Modifier.testTag("wifi_sync_summary_${laptop.id}"))
                    }
                    if (laptop.lastError.isNotBlank()) {
                        Text(string(R.string.wifi_sync_last_error, laptop.lastError), color = Pink, fontSize = RiffType.detail,
                            modifier = Modifier.testTag("wifi_sync_error_${laptop.id}"))
                    }
                    if (checking == laptop.id) ConnectionCheckDrawer(laptop.name, result, onHide = { checking = null; checkResult = null },
                        onDiagnostics = { model.push(Route.Settings(SettingsSection.Diagnostics)) })
                    if (linked && link != null && (now != null || link.remoteQueue.acceptedOnce)) {
                        LaptopNowPlayingCard(
                            laptop = laptop,
                            nowPlaying = now,
                            remoteSupported = link.remoteQueue.acceptedOnce,
                            onRemote = link::remote,
                            onOpenRemote = { model.push(Route.Settings(SettingsSection.WifiSyncRemote)) },
                        )
                    }
                    // One white action that fits the moment, a round Sync now beside it, the rest behind ⋯.
                    val remoteOpen = laptopPlaying && link?.remoteQueue?.acceptedOnce == true && wifiSyncShown
                    val primary: Pair<String, () -> Unit>? = when {
                        !syncEnabled || !laptop.syncEnabled -> null
                        !online -> string(R.string.wifi_sync_retry) to { runCheck(laptop) }
                        phonePlaying && !laptopPlaying -> string(R.string.wifi_sync_continue_on, laptop.name) to {
                            if (link?.handOff() != true) onNotice(string(R.string.wifi_sync_cannot_hand_off))
                        }
                        remoteOpen -> string(R.string.wifi_sync_remote_open) to { model.push(Route.Settings(SettingsSection.WifiSyncRemote)) }
                        else -> null
                    }
                    Row(Modifier.fillMaxWidth().padding(top = RiffSpace.item), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        val syncLabel = string(if (syncing == laptop.id) R.string.wifi_sync_syncing else R.string.wifi_sync_now)
                        if (primary != null) {
                            SyncPrimaryPill(primary.first, true, "wifi_sync_primary_${laptop.id}", Modifier.weight(1f)) { primary.second() }
                            SyncGlassPill("wifi_sync_now_${laptop.id}", enabled = canSync, description = syncLabel, icon = Icons.Rounded.Sync) { syncNow(laptop) }
                        } else {
                            SyncPrimaryPill(syncLabel, canSync, "wifi_sync_now_${laptop.id}", Modifier.weight(1f)) { syncNow(laptop) }
                        }
                        SyncGlassPill("wifi_sync_manage_${laptop.id}", description = string(R.string.wifi_sync_manage), label = "⋯") { managing = laptop }
                    }
                    // A second switch only where it means something: with two or more laptops, or this one turned off.
                    if (paired.size > 1 || !laptop.syncEnabled) {
                        SettingsToggleRow(string(R.string.wifi_sync_laptop_toggle), laptop.syncEnabled, { on ->
                            uiHaptic(); store.setLaptopSyncEnabled(laptop.id, on); revision++
                        }, Icons.Rounded.Sync, "wifi_sync_toggle_${laptop.id}")
                    }
                }
            }
        }
        if (paired.isNotEmpty()) item(key = "pair_another") {
            SyncGlassPill("wifi_sync_pair_open", label = "+ " + string(R.string.wifi_sync_pair_another), modifier = Modifier.fillMaxWidth()) {
                pairMode = 0; pairSheet = true
            }
        }
    }
}
