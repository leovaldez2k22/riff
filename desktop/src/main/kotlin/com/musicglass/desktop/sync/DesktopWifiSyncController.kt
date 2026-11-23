package com.musicglass.desktop.sync

import com.musicglass.sync.FrameLink
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.SYNC_DEFAULT_PORT
import com.musicglass.sync.SYNC_MIN_VERSION
import com.musicglass.sync.SYNC_STEP_TIMEOUT_MS
import com.musicglass.sync.SecureChannel
import com.musicglass.sync.SyncFailure
import java.io.File
import java.net.InetAddress
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal const val PAIRING_WINDOW_LIFETIME_MS = 5 * 60_000L

/** Emits wall-clock ticks once a second for pairing countdown display without hand-written delays in UI screens. */
internal fun pairingCountdownTicks(
    intervalMs: Long = 1_000L,
    nowProvider: () -> Long = System::currentTimeMillis,
): kotlinx.coroutines.flow.Flow<Long> = kotlinx.coroutines.flow.flow {
    while (true) {
        emit(nowProvider())
        kotlinx.coroutines.delay(intervalMs)
    }
}

/**
 * Translates a sync/pairing failure into the phone's exact wording (`app/src/main/res/values/strings.xml`)
 * so Diagnostics and Settings speak the same language on both devices (PLAN.md Task 14.4).
 */
internal fun wifiSyncProblemText(failure: Throwable?): String = when (failure) {
    is SyncFailure.WrongCode -> "That code is not the one the laptop shows. Try again."
    is SyncFailure.NotPairing -> "The laptop is not showing a code. Start pairing on the laptop first."
    is SyncFailure.TooManyTries -> "Too many wrong codes. The laptop now shows a new one."
    is SyncFailure.UnknownDevice -> "The laptop does not know this phone any more. Forget it on the phone and pair again."
    is SyncFailure.Version -> if (failure.theirs < SYNC_MIN_VERSION) {
        "Riff on the phone is too old for this PC. Update it."
    } else {
        "Riff on this PC is too old for that phone. Update it here."
    }
    is SyncFailure.NotAuthentic -> "The phone could not prove it is the one you paired with, so the connection stopped."
    is SyncFailure.Timeout, is SyncFailure.Closed -> "The connection dropped. Try again."
    else -> "That did not work. Try again."
}

/** UI and diagnostics view of desktop Wi-Fi sync. Redacts [pairingCode] in [toString] so it is never logged. */
internal data class WifiSyncUiState(
    val enabled: Boolean = false,
    val firewallNoticeSeen: Boolean = false,
    val firewallPromptOpen: Boolean = false,
    val deviceName: String = "",
    val running: Boolean = false,
    val boundAddresses: List<String> = emptyList(),
    val connectAddresses: List<String> = emptyList(),
    val boundPort: Int? = null,
    val announceState: AnnounceState = AnnounceState.Stopped,
    val pairingCode: String? = null,
    val pairingExpiresAtMs: Long? = null,
    val pairedPhones: List<PairedPhoneRecord> = emptyList(),
    val connectedPhoneIds: Set<String> = emptySet(),
    val lastConnectionResult: String? = null,
    val lastConnectionAtMs: Long = 0L,
    val statusNotice: String? = null,
    val listenerError: String? = null,
) {
    override fun toString(): String =
        "WifiSyncUiState(enabled=$enabled, running=$running, port=$boundPort, announce=$announceState, " +
            "pairingActive=${pairingCode != null}, phones=${pairedPhones.size}, connected=${connectedPhoneIds.size})"
}

/** Actions dispatched from Settings → Wi-Fi sync or Diagnostics. */
internal sealed interface WifiSyncAction {
    data class SetEnabled(val enabled: Boolean) : WifiSyncAction
    data object ConfirmFirewallAndEnable : WifiSyncAction
    data object DismissFirewallPrompt : WifiSyncAction
    data object OpenPairing : WifiSyncAction
    data object ClosePairing : WifiSyncAction
    data object RefreshPairing : WifiSyncAction
    data class ForgetPhone(val phoneId: String) : WifiSyncAction
    data class SetPhoneSyncEnabled(val phoneId: String, val enabled: Boolean) : WifiSyncAction
    data object DismissNotice : WifiSyncAction
}

/**
 * PLAN.md Tasks 14.3–14.4: owns the desktop's [DesktopPairedPhones], [PairingWindow], [SyncListener], and
 * [SyncAnnouncer]. The listener runs only while Wi-Fi sync is enabled and closes cleanly on [close].
 */
internal class DesktopWifiSyncController(
    directory: File,
    internal val phones: DesktopPairedPhones = DesktopPairedPhones(File(directory, "wifi-sync")),
    private val port: Int = SYNC_DEFAULT_PORT,
    private val addressProvider: () -> List<InetAddress> = ::localSyncBindAddresses,
    private val announcerFactory: () -> SyncAnnouncer = { WindowsSyncAnnouncer() },
    private val clock: () -> Long = System::currentTimeMillis,
    private val stepTimeoutMs: Long = SYNC_STEP_TIMEOUT_MS,
    private val sessionHandler: (PairedPeer, SecureChannel, FrameLink) -> Unit = LaptopSync::answerPings,
) : AutoCloseable {
    private val lock = Any()
    private val window = PairingWindow(clock = clock, lifetimeMs = PAIRING_WINDOW_LIFETIME_MS)
    private val connectedIds = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private var listener: SyncListener? = null
    private var pairingExpiresAt: Long? = null
    private var firewallPromptOpen: Boolean = false
    private var lastConnectionResult: String? = null
    private var lastConnectionAt: Long = 0L
    private var statusNotice: String? = null
    private var listenerError: String? = null

    private val mutableState = MutableStateFlow(snapshotLocked())
    val state: StateFlow<WifiSyncUiState> = mutableState

    /** Starts the listener if the user previously left Wi-Fi sync turned on. */
    fun startIfEnabled() = synchronized(lock) {
        if (phones.isEnabled() && listener == null) startListenerLocked()
        publishLocked()
    }

    fun handle(action: WifiSyncAction) {
        when (action) {
            is WifiSyncAction.SetEnabled -> if (action.enabled) requestEnable() else disable()
            WifiSyncAction.ConfirmFirewallAndEnable -> confirmFirewallAndEnable()
            WifiSyncAction.DismissFirewallPrompt -> dismissFirewallPrompt()
            WifiSyncAction.OpenPairing -> openPairing()
            WifiSyncAction.ClosePairing -> closePairing()
            WifiSyncAction.RefreshPairing -> refreshPairingExpiry()
            is WifiSyncAction.ForgetPhone -> forgetPhone(action.phoneId)
            is WifiSyncAction.SetPhoneSyncEnabled -> setPhoneSyncEnabled(action.phoneId, action.enabled)
            WifiSyncAction.DismissNotice -> synchronized(lock) {
                statusNotice = null
                publishLocked()
            }
        }
    }

    fun requestEnable() {
        synchronized(lock) {
            if (phones.isEnabled() && listener?.isRunning == true) return
            if (!phones.firewallNoticeSeen()) {
                firewallPromptOpen = true
                publishLocked()
                return
            }
            phones.setEnabled(true)
            startListenerLocked()
            publishLocked()
        }
    }

    fun confirmFirewallAndEnable() = synchronized(lock) {
        phones.markFirewallNoticeSeen()
        firewallPromptOpen = false
        phones.setEnabled(true)
        startListenerLocked()
        publishLocked()
    }

    fun dismissFirewallPrompt() = synchronized(lock) {
        firewallPromptOpen = false
        publishLocked()
    }

    fun disable() = synchronized(lock) {
        firewallPromptOpen = false
        phones.setEnabled(false)
        closePairingLocked()
        stopListenerLocked()
        statusNotice = null
        listenerError = null
        publishLocked()
    }

    fun openPairing(): String? = synchronized(lock) {
        if (listener?.isRunning != true) {
            statusNotice = "Turn on Wi-Fi sync before pairing a phone."
            publishLocked()
            return null
        }
        val code = window.open()
        pairingExpiresAt = clock() + PAIRING_WINDOW_LIFETIME_MS
        statusNotice = null
        publishLocked()
        code
    }

    fun closePairing() = synchronized(lock) {
        closePairingLocked()
        publishLocked()
    }

    fun refreshPairingExpiry() = synchronized(lock) {
        val exp = pairingExpiresAt
        if (window.code != null && exp != null && clock() >= exp) {
            closePairingLocked()
            publishLocked()
        }
    }

    fun forgetPhone(phoneId: String) = synchronized(lock) {
        listener?.disconnectPeer(phoneId)
        connectedIds.remove(phoneId)
        val name = phones.list().firstOrNull { it.id == phoneId }?.name
        if (phones.forget(phoneId)) {
            statusNotice = name?.let { "Forgot $it" } ?: "Forgot device"
        }
        publishLocked()
    }

    fun setPhoneSyncEnabled(phoneId: String, enabled: Boolean) = synchronized(lock) {
        phones.setPhoneSyncEnabled(phoneId, enabled)
        publishLocked()
    }

    /** Diagnostics summary for Settings → Diagnostics (PLAN.md Task 14.4). */
    fun diagnosticsFacts(): List<Pair<String, String>> = wifiSyncDiagnosticsFacts(state.value)

    override fun close() = synchronized(lock) {
        closePairingLocked()
        stopListenerLocked()
        publishLocked()
    }

    private fun closePairingLocked() {
        window.close()
        pairingExpiresAt = null
    }

    private fun startListenerLocked() {
        stopListenerLocked()
        listenerError = null
        val identity = phones.identity()
        val sync = LaptopSync(
            me = identity,
            window = window,
            phones = phones,
            session = { peer, channel, link -> runPeerSession(peer, channel, link) },
        )
        val newListener = SyncListener(
            sync = sync,
            port = port,
            addressProvider = addressProvider,
            stepTimeoutMs = stepTimeoutMs,
            onConnectionResult = ::onConnectionEvent,
            announcer = announcerFactory(),
            announceIdentity = identity,
        )
        try {
            newListener.start()
            listener = newListener
        } catch (e: Throwable) {
            runCatching { newListener.stop() }
            listener = null
            listenerError = e.message?.take(200) ?: "Could not start the Wi-Fi sync listener."
        }
    }

    private fun stopListenerLocked() {
        val current = listener
        listener = null
        connectedIds.clear()
        runCatching { current?.stop() }
    }

    private fun runPeerSession(peer: PairedPeer, channel: SecureChannel, link: FrameLink) {
        connectedIds += peer.id
        phones.recordConnected(peer.id, peer.name)
        synchronized(lock) {
            lastConnectionResult = "Connected (${peer.name})"
            lastConnectionAt = clock()
            publishLocked()
        }
        try {
            sessionHandler(peer, channel, link)
        } finally {
            connectedIds -= peer.id
            synchronized(lock) { publishLocked() }
        }
    }

    private fun onConnectionEvent(event: SyncConnectionEvent) = synchronized(lock) {
        lastConnectionAt = clock()
        when (event) {
            is SyncConnectionEvent.RefusedRemote -> {
                lastConnectionResult = "Refused non-local address"
            }
            is SyncConnectionEvent.Served -> {
                when {
                    event.peer != null && event.kind == "pair_start" -> {
                        pairingExpiresAt = null
                        lastConnectionResult = "Paired with ${event.peer.name}"
                        statusNotice = "Paired with ${event.peer.name}"
                    }
                    event.peer != null -> {
                        lastConnectionResult = "Connected (${event.peer.name})"
                    }
                    event.failure != null -> {
                        if (event.failure is SyncFailure.TooManyTries && window.code != null) {
                            pairingExpiresAt = clock() + PAIRING_WINDOW_LIFETIME_MS
                        } else if (event.failure is SyncFailure.NotPairing) {
                            pairingExpiresAt = null
                        }
                        lastConnectionResult = wifiSyncProblemText(event.failure)
                    }
                    else -> {
                        lastConnectionResult = wifiSyncProblemText(SyncFailure.Closed())
                    }
                }
            }
        }
        publishLocked()
    }

    private fun snapshotLocked(): WifiSyncUiState {
        val active = listener
        val running = active?.isRunning == true
        val code = window.code
        val expires = if (code != null) pairingExpiresAt else null
        return WifiSyncUiState(
            enabled = phones.isEnabled(),
            firewallNoticeSeen = phones.firewallNoticeSeen(),
            firewallPromptOpen = firewallPromptOpen,
            deviceName = phones.identity().name,
            running = running,
            boundAddresses = if (running) active.boundAddresses() else emptyList(),
            connectAddresses = if (running) active.connectAddresses() else emptyList(),
            boundPort = if (running) active.boundPort.takeIf { it > 0 } else null,
            announceState = if (running) active.announceState else AnnounceState.Stopped,
            pairingCode = code,
            pairingExpiresAtMs = expires,
            pairedPhones = phones.list(),
            connectedPhoneIds = connectedIds.toSet(),
            lastConnectionResult = lastConnectionResult,
            lastConnectionAtMs = lastConnectionAt,
            statusNotice = statusNotice,
            listenerError = listenerError,
        )
    }

    private fun publishLocked() {
        mutableState.value = snapshotLocked()
    }
}

/** Formats Diagnostics rows for Wi-Fi sync (PLAN.md Task 14.4). */
internal fun wifiSyncDiagnosticsFacts(state: WifiSyncUiState): List<Pair<String, String>> = buildList {
    add(
        "Listener" to when {
            state.running && state.boundPort != null -> {
                val addrs = state.boundAddresses.joinToString(", ").ifBlank { "local" }
                "Listening on $addrs (port ${state.boundPort})"
            }
            state.listenerError != null -> "Error: ${state.listenerError}"
            state.enabled -> "Starting…"
            else -> "Off"
        },
    )
    add(
        "Announcement" to when (val a = state.announceState) {
            is AnnounceState.Active -> "Up (${a.instanceName}._riff._tcp, port ${a.port})"
            is AnnounceState.Failed -> "Failed (${a.reason})"
            AnnounceState.Stopped -> "Off"
        },
    )
    add("Paired phones" to if (state.pairedPhones.isEmpty()) "None" else "${state.pairedPhones.size}")
    add("Last connection" to (state.lastConnectionResult ?: "None yet"))
}
