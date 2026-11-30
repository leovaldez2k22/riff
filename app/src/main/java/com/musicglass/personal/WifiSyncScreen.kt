package com.musicglass.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.QrCodeScanner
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

/** Wi-Fi sync screen (plan Phases 1–4): Sync on/off (18), laptops on Wi-Fi, pairing, status/errors (17), one-time settings copy (20). */
@OptIn(ExperimentalLayoutApi::class)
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
    var scanningQr by remember { mutableStateOf(false) }
    var qrProblem by remember { mutableStateOf<String?>(null) }
    var oneTap by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var oneTapCode by remember { mutableStateOf<String?>(null) }
    var oneTapProblem by remember { mutableStateOf<String?>(null) }
    var pairing by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var pairingName by remember { mutableStateOf("") }
    var askAddress by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var forgetting by remember { mutableStateOf<PairedLaptop?>(null) }
    var testing by remember { mutableStateOf<PairedLaptop?>(null) }
    var tested by remember { mutableStateOf<SyncTestResult?>(null) }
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

    if (scanningQr && Edition.hasQrScanner) {
        FrostedAlertDialog(
            onDismissRequest = { scanningQr = false; qrProblem = null },
            title = { Text(string(R.string.wifi_sync_scan_qr)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                    Text(
                        qrProblem ?: string(R.string.wifi_sync_scan_qr_help),
                        color = if (qrProblem != null) Pink else Muted,
                        fontSize = RiffType.detail,
                    )
                    Edition.QrScannerView(
                        modifier = Modifier.fillMaxWidth().height(RiffQrScanner.height).clip(RoundedCornerShape(RiffRadius.card)),
                    ) { raw ->
                        val parsedQr = parseSyncPairingQr(raw)
                        val fallbackAddr = if (parsedQr == null) parseTypedAddress(raw) else null
                        when {
                            parsedQr != null -> {
                                uiHaptic(HapticCue.Confirm)
                                scanningQr = false
                                qrProblem = null
                                pairingName = parsedQr.name
                                oneTap = parsedQr.host to parsedQr.port
                            }
                            fallbackAddr != null -> {
                                uiHaptic(HapticCue.Confirm)
                                scanningQr = false
                                qrProblem = null
                                pairingName = fallbackAddr.first
                                oneTap = fallbackAddr
                            }
                            else -> qrProblem = string(R.string.wifi_sync_scan_qr_wrong)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({ scanningQr = false; qrProblem = null }) { Text(string(R.string.cancel)) }
            },
        )
    }

    if (askAddress) FrostedAlertDialog(onDismissRequest = { askAddress = false },
        title = { Text(string(R.string.wifi_sync_by_address)) },
        text = { Column {
            Text(string(R.string.wifi_sync_by_address_help))
            OutlinedTextField(address, { address = it.take(120) }, singleLine = true, label = { Text(string(R.string.wifi_sync_address)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth().padding(top = RiffSpace.item).testTag("wifi_sync_address"))
        } },
        confirmButton = { TextButton(enabled = parseTypedAddress(address) != null, modifier = Modifier.testTag("wifi_sync_address_next"), onClick = {
            val parsed = parseTypedAddress(address) ?: return@TextButton
            askAddress = false; pairingName = parsed.first; oneTap = parsed
        }) { Text(string(R.string.wifi_sync_next)) } },
        dismissButton = { TextButton({ askAddress = false }) { Text(string(R.string.cancel)) } })

    forgetting?.let { laptop ->
        FrostedAlertDialog(onDismissRequest = { forgetting = null }, title = { Text(string(R.string.wifi_sync_forget_title, laptop.name)) },
            text = { Text(string(R.string.wifi_sync_forget_detail)) },
            confirmButton = { TextButton(modifier = Modifier.testTag("wifi_sync_forget_confirm"), onClick = {
                store.forget(laptop.id); phoneSyncLog(context).forgetPeer(laptop.id); forgetting = null; revision++; uiHaptic(HapticCue.Confirm)
            }) { Text(string(R.string.wifi_sync_forget), color = Pink) } },
            dismissButton = { TextButton({ forgetting = null }) { Text(string(R.string.cancel)) } })
    }

    testing?.let { laptop ->
        LaunchedEffect(laptop) {
            tested = null
            tested = withContext(Dispatchers.IO) { WifiSyncPhone.test(store, laptop, found.firstOrNull { it.id == laptop.id }) }
            revision++
        }
        val result = tested
        FrostedAlertDialog(onDismissRequest = { testing = null; tested = null }, title = { Text(string(R.string.wifi_sync_test_title, laptop.name)) },
            text = { Text(modifier = Modifier.testTag("wifi_sync_test_result"), text = if (result == null) string(R.string.wifi_sync_testing) else listOfNotNull(
                string(if (result.found) R.string.wifi_sync_test_found else R.string.wifi_sync_test_not_found),
                string(if (result.reached) R.string.wifi_sync_test_reached else R.string.wifi_sync_test_not_reached),
                if (result.reached) string(if (result.authentic) R.string.wifi_sync_test_authentic else R.string.wifi_sync_test_not_authentic) else null,
                result.roundTripMs?.let { string(R.string.wifi_sync_test_round_trip, it) },
                result.failure?.let(::wifiSyncProblem),
                string(R.string.wifi_sync_test_last, whenText(store.stepAt("found")), whenText(store.stepAt("reached")), whenText(store.stepAt("authentic"))),
            ).joinToString("\n")) },
            confirmButton = { TextButton({ testing = null; tested = null }) { Text(string(R.string.close)) } })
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
        item(key = "diagnostics") {
            SettingsLinkRow(string(R.string.diagnostics), null, Icons.Rounded.Sync, "wifi_sync_diagnostics") {
                uiHaptic()
                model.push(Route.Settings(SettingsSection.Diagnostics))
            }
        }
        item(key = "found") {
            BentoTile(Modifier.fillMaxWidth(), tag = "wifi_sync_found") {
                BentoTitle(string(R.string.wifi_sync_on_this_wifi))
                val unpaired = found.filter { f -> paired.none { it.id == f.id } }
                if (unpaired.isEmpty()) BentoHelp(string(if (searchedLong) R.string.wifi_sync_none_found else R.string.wifi_sync_looking))
                unpaired.forEach { laptop ->
                    SettingsLinkRow(laptop.name, "Tap to connect · ${laptop.host}", Icons.Rounded.Computer, "wifi_sync_found_${laptop.service}") {
                        uiHaptic(); pairingName = laptop.name; oneTap = laptop.host to laptop.port
                    }
                }
                if (Edition.hasQrScanner) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        TextButton(
                            onClick = { uiHaptic(); qrProblem = null; scanningQr = true },
                            modifier = Modifier.testTag("wifi_sync_scan_qr"),
                        ) { Text(string(R.string.wifi_sync_scan_qr), color = Pink) }
                        TextButton(
                            onClick = { uiHaptic(); askAddress = true },
                            modifier = Modifier.testTag("wifi_sync_by_address"),
                        ) { Text(string(R.string.wifi_sync_by_address)) }
                    }
                } else {
                    SettingsLinkRow(string(R.string.wifi_sync_by_address), null, Icons.Rounded.Lan, "wifi_sync_by_address") { uiHaptic(); askAddress = true }
                }
            }
        }
        item(key = "paired") {
            BentoTile(Modifier.fillMaxWidth(), lit = paired.isNotEmpty() && syncEnabled, tag = "wifi_sync_paired") {
                BentoTitle(string(R.string.wifi_sync_paired_title))
                if (paired.isEmpty()) BentoHelp(string(R.string.wifi_sync_none_paired))
                paired.forEach { laptop ->
                    Column(Modifier.fillMaxWidth().testTag("wifi_sync_laptop_${laptop.id}")) {
                        Text(laptop.name, color = White, style = RiffText.settingsRow)
                        BentoHelp(string(R.string.wifi_sync_laptop_detail, whenText(laptop.connectedAt), whenText(laptop.syncedAt)))
                        if (laptop.lastSummary.isNotBlank()) {
                            Text(string(R.string.wifi_sync_last_change, laptop.lastSummary), color = Muted, fontSize = RiffType.detail,
                                modifier = Modifier.testTag("wifi_sync_summary_${laptop.id}"))
                        }
                        if (laptop.lastError.isNotBlank()) {
                            Text(string(R.string.wifi_sync_last_error, laptop.lastError), color = Pink, fontSize = RiffType.detail,
                                modifier = Modifier.testTag("wifi_sync_error_${laptop.id}"))
                        }
                        val link = wifiSyncLink
                        if (link?.connected?.id == laptop.id) {
                            BentoHelp(string(R.string.wifi_sync_linked))
                            val now = link.handler.laptopPlaying
                            if (now != null || link.remoteQueue.acceptedOnce) {
                                LaptopNowPlayingCard(
                                    laptop = laptop,
                                    nowPlaying = now,
                                    remoteSupported = link.remoteQueue.acceptedOnce,
                                    onRemote = link::remote,
                                    onOpenRemote = { model.push(Route.Settings(SettingsSection.WifiSyncRemote)) },
                                )
                            }
                        } else if (!laptop.syncEnabled) {
                            BentoHelp(string(R.string.wifi_sync_laptop_off))
                        }
                        SettingsToggleRow(string(R.string.wifi_sync_laptop_toggle), laptop.syncEnabled, { on ->
                            uiHaptic(); store.setLaptopSyncEnabled(laptop.id, on); revision++
                        }, Icons.Rounded.Sync, "wifi_sync_toggle_${laptop.id}")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                            TextButton({ uiHaptic(); testing = laptop }, modifier = Modifier.testTag("wifi_sync_test_${laptop.id}")) { Text(string(R.string.wifi_sync_test)) }
                            TextButton(enabled = syncing == null && syncEnabled && laptop.syncEnabled, modifier = Modifier.testTag("wifi_sync_now_${laptop.id}"), onClick = {
                                uiHaptic(); syncing = laptop.id
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        try { Result.success(syncWithLaptop(store, laptop, found.firstOrNull { it.id == laptop.id }, phoneSyncStore(context))) }
                                        catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
                                    }
                                    syncing = null; revision++
                                    result.onSuccess { uiHaptic(HapticCue.Confirm); onNotice(string(R.string.wifi_sync_synced, laptop.name)) }
                                        .onFailure { uiHaptic(HapticCue.Reject); onNotice(wifiSyncProblem(it)) }
                                }
                            }) { Text(string(if (syncing == laptop.id) R.string.wifi_sync_syncing else R.string.wifi_sync_now)) }
                            TextButton({ uiHaptic(); copyChoices = CopiedSettings.names; copying = laptop }, modifier = Modifier.testTag("wifi_sync_copy_${laptop.id}")) { Text(string(R.string.wifi_sync_copy_settings)) }
                            TextButton({ uiHaptic(); forgetting = laptop }, modifier = Modifier.testTag("wifi_sync_forget_${laptop.id}")) { Text(string(R.string.wifi_sync_forget)) }
                        }
                    }
                }
            }
        }
    }
}
