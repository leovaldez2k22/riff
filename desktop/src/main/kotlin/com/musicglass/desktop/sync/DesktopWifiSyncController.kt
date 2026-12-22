package com.musicglass.desktop.sync

import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.FrameLink
import com.musicglass.sync.HandoffState
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.OneTapRequest
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SYNC_DEFAULT_PORT
import com.musicglass.sync.SYNC_MIN_VERSION
import com.musicglass.sync.SYNC_STEP_TIMEOUT_MS
import com.musicglass.sync.SecureChannel
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSession
import com.musicglass.sync.deletionsSeenBy
import java.io.File
import java.net.InetAddress
import java.time.LocalDate
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal const val PAIRING_WINDOW_LIFETIME_MS = 5 * 60_000L
/** NET-01: the dated backup is a whole-change-log serialization; the ack callbacks write it at most this often. */
private const val BACKUP_WRITE_INTERVAL_MS = 5 * 60_000L
/** NET-02: a directory listing for the UI's backup list is reused this long, or until this controller changes backups. */
private const val BACKUP_LIST_CACHE_MS = 2_000L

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

/** Pending one-tap pairing prompt waiting for explicit Allow/Decline on the desktop. */
internal data class PendingOneTapPair(
    val requestId: String,
    val phoneId: String,
    val phoneName: String,
    val code: String,
    val expiresAtMs: Long,
)

/** UI and diagnostics view of desktop Wi-Fi sync. Redacts [pairingCode] in [toString] so it is never logged. */
internal data class WifiSyncUiState(
    val enabled: Boolean = true,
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
    val pendingOneTapPair: PendingOneTapPair? = null,
    val pairedPhones: List<PairedPhoneRecord> = emptyList(),
    val connectedPhoneIds: Set<String> = emptySet(),
    val backupsByPhone: Map<String, List<SyncBackupEntry>> = emptyMap(),
    val phoneNowPlaying: NowPlaying? = null,
    val phoneNowPlayingPeerId: String? = null,
    val lastConnectionResult: String? = null,
    val lastConnectionAtMs: Long = 0L,
    val statusNotice: String? = null,
    val listenerError: String? = null,
    val playingByPhone: Map<String, NowPlaying> = emptyMap(),
    val playingReceivedAtNanos: Map<String, Long> = emptyMap(),
    val phoneQueues: Map<String, QueueSnapshot> = emptyMap(),
    val phoneQueueUnavailable: Set<String> = emptySet(),
    val phoneQueueNotice: String? = null,
) {
    fun nowPlayingFor(id: String): NowPlaying? =
        playingByPhone[id] ?: phoneNowPlaying.takeIf { phoneNowPlayingPeerId == id }
    fun nowPlayingReceivedAtNanos(id: String): Long = playingReceivedAtNanos[id] ?: 0L
    fun queueForPhone(id: String): QueueSnapshot? = phoneQueues[id]
    override fun toString(): String =
        "WifiSyncUiState(enabled=$enabled, running=$running, port=$boundPort, announce=$announceState, " +
            "pairingActive=${pairingCode != null}, phones=${pairedPhones.size}, connected=${connectedPhoneIds.size})"
}

/** Actions dispatched from Settings → Wi-Fi sync, Diagnostics, menus, or remote controls. */
internal sealed interface WifiSyncAction {
    data class SetEnabled(val enabled: Boolean) : WifiSyncAction
    data object ConfirmFirewallAndEnable : WifiSyncAction
    data object DismissFirewallPrompt : WifiSyncAction
    data object OpenPairing : WifiSyncAction
    data object ClosePairing : WifiSyncAction
    data object RefreshPairing : WifiSyncAction
    data class RespondOneTapPair(val requestId: String, val allow: Boolean) : WifiSyncAction
    data object RefreshNetwork : WifiSyncAction
    data class ForgetPhone(val phoneId: String) : WifiSyncAction
    data class SetPhoneSyncEnabled(val phoneId: String, val enabled: Boolean) : WifiSyncAction
    data class SyncNow(val phoneId: String) : WifiSyncAction
    data class RestoreBackup(val phoneId: String, val date: LocalDate) : WifiSyncAction
    data class CopySettingsToPhone(val phoneId: String, val choices: Set<String> = CopiedSettings.names) : WifiSyncAction
    data class HandOffToPhone(val phoneId: String) : WifiSyncAction
    data class ProjectLyricsToPhone(val phoneId: String) : WifiSyncAction
    data class StopProjectingLyricsToPhone(val phoneId: String) : WifiSyncAction
    data class SendRemote(val phoneId: String, val command: RemoteCommand) : WifiSyncAction
    data class WatchPhoneQueue(val phoneId: String, val on: Boolean) : WifiSyncAction
    data class EditPhoneQueue(val phoneId: String, val edit: QueueEdit) : WifiSyncAction
    data object DismissNotice : WifiSyncAction
}

/**
 * PLAN.md Tasks 14.3–14.12: owns the desktop's [DesktopPairedPhones], [PairingWindow], [SyncListener],
 * [SyncAnnouncer], [SyncBackups], and live [SyncSession]s for each connected phone.
 * The listener runs only while Wi-Fi sync is enabled and closes cleanly on [close].
 */
internal class DesktopWifiSyncController(
    directory: File,
    internal val phones: DesktopPairedPhones = DesktopPairedPhones(File(directory, "wifi-sync")),
    internal val backups: SyncBackups = SyncBackups(File(directory, "wifi-sync/backups")),
    private val port: Int = SYNC_DEFAULT_PORT,
    private val addressProvider: () -> List<InetAddress> = ::localSyncBindAddresses,
    private val announcerFactory: () -> SyncAnnouncer = { WindowsSyncAnnouncer() },
    private val clock: () -> Long = System::currentTimeMillis,
    private val todayProvider: () -> LocalDate = LocalDate::now,
    private val stepTimeoutMs: Long = SYNC_STEP_TIMEOUT_MS,
    private val customSessionHandler: ((PairedPeer, SecureChannel, FrameLink) -> Unit)? = null,
) : AutoCloseable {
    private val lock = Any()
    private val window = PairingWindow(clock = clock, lifetimeMs = PAIRING_WINDOW_LIFETIME_MS)
    private val connectedIds = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val activeSessions = ConcurrentHashMap<String, SyncSession>()
    private var listener: SyncListener? = null
    private var pendingOneTap: Pair<PendingOneTapPair, java.util.concurrent.CompletableFuture<Boolean>>? = null
    private var pairingExpiresAt: Long? = null
    private var firewallPromptOpen: Boolean = false
    private var lastConnectionResult: String? = null
    private var lastConnectionAt: Long = 0L
    private var statusNotice: String? = null
    private var listenerError: String? = null
    private val playingByPhone = linkedMapOf<String, NowPlaying>()
    private val playingReceivedNanos = linkedMapOf<String, Long>()
    private val phoneQueues = linkedMapOf<String, QueueSnapshot>()
    private val phoneQueueUnavailable = linkedSetOf<String>()
    private var phoneQueueNotice: String? = null
    /** NET-02: per-phone backup listing cache (time and entries); invalidated by [writeBackupNow] and [forgetPhone]. */
    private data class CachedBackups(val atMs: Long, val entries: List<SyncBackupEntry>)
    private val backupCache = ConcurrentHashMap<String, CachedBackups>()
    /** NET-01: when each phone's dated backup was last written by a sync callback. */
    private val lastBackupAt = ConcurrentHashMap<String, Long>()

    @Volatile var syncStore: DesktopSyncStore? = null
    @Volatile var settingsCopyProvider: ((Set<String>) -> Map<String, String>)? = null
    @Volatile var onIncomingSettingsCopied: ((PairedPeer, Map<String, String>) -> Unit)? = null
    @Volatile var handoffBuilder: (() -> HandoffState?)? = null
    @Volatile var playbackPeerHandler: ((PairedPeer, SyncSession) -> SyncPeerHandler)? = null

    private val mutableState = MutableStateFlow(snapshotLocked())
    val state: StateFlow<WifiSyncUiState> = mutableState

    /** Starts the listener when Wi-Fi sync is enabled. */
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
            is WifiSyncAction.RespondOneTapPair -> respondOneTapPair(action.requestId, action.allow)
            WifiSyncAction.RefreshNetwork -> { refreshNetworkBinding() }
            is WifiSyncAction.ForgetPhone -> forgetPhone(action.phoneId)
            is WifiSyncAction.SetPhoneSyncEnabled -> setPhoneSyncEnabled(action.phoneId, action.enabled)
            is WifiSyncAction.SyncNow -> syncNow(action.phoneId)
            is WifiSyncAction.RestoreBackup -> restoreBackup(action.phoneId, action.date)
            is WifiSyncAction.CopySettingsToPhone -> copySettingsToPhone(action.phoneId, action.choices)
            is WifiSyncAction.HandOffToPhone -> handOffToPhone(action.phoneId)
            is WifiSyncAction.ProjectLyricsToPhone -> sendRemote(action.phoneId, RemoteCommand.ProjectLyrics)
            is WifiSyncAction.StopProjectingLyricsToPhone -> Unit
            is WifiSyncAction.SendRemote -> sendRemote(action.phoneId, action.command)
            is WifiSyncAction.WatchPhoneQueue -> watchPhoneQueue(action.phoneId, action.on)
            is WifiSyncAction.EditPhoneQueue -> editPhoneQueue(action.phoneId, action.edit)
            WifiSyncAction.DismissNotice -> synchronized(lock) {
                statusNotice = null
                phoneQueueNotice = null
                publishLocked()
            }
        }
    }

    /**
     * Turns Wi-Fi sync on at once. The firewall explanation is shown under the switch while it is still off, so it is
     * read before Windows' prompt; turning on marks it seen (owner, 23 November 2026: a switch that stayed off behind
     * a second confirmation looked broken).
     */
    fun requestEnable() {
        synchronized(lock) {
            if (phones.isEnabled() && listener?.isRunning == true) return
            if (!phones.firewallNoticeSeen()) phones.markFirewallNoticeSeen()
            firewallPromptOpen = false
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
        if (phones.isEnabled()) refreshNetworkBindingLocked()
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

    /**
     * Re-binds [SyncListener] whenever the PC's local Wi-Fi/LAN IP addresses change (e.g. switching networks
     * or hotspot ↔ router) so the listener never stays orphaned on a stale IP.
     */
    fun refreshNetworkBinding(): Boolean = synchronized(lock) {
        refreshNetworkBindingLocked()
    }

    private fun refreshNetworkBindingLocked(): Boolean {
        if (!phones.isEnabled()) return false
        val desired = runCatching {
            addressProvider()
                .filterNot { it.isAnyLocalAddress || it.isMulticastAddress }
                .mapNotNull { it.hostAddress?.substringBefore('%') }
                .toSet()
        }.getOrDefault(emptySet())
        val active = listener
        val current = active?.takeIf { it.isRunning }?.boundAddresses()?.toSet().orEmpty()
        if (active?.isRunning == true && desired == current) return false
        if (desired.isEmpty() && active?.isRunning != true) return false
        startListenerLocked()
        publishLocked()
        return true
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

    fun forgetPhone(phoneId: String) {
        val removedSession: SyncSession?
        val activeListener: SyncListener?
        synchronized(lock) {
            removedSession = activeSessions.remove(phoneId)
            activeListener = listener
            connectedIds.remove(phoneId)
            playingByPhone.remove(phoneId)
            playingReceivedNanos.remove(phoneId)
            phoneQueues.remove(phoneId)
            phoneQueueUnavailable.remove(phoneId)
            syncStore?.forgetPeer(phoneId)
            backups.deletePhoneBackups(phoneId)
            backupCache.remove(phoneId)
            lastBackupAt.remove(phoneId)
            val name = phones.list().firstOrNull { it.id == phoneId }?.name
            if (phones.forget(phoneId)) {
                statusNotice = name?.let { "Forgot $it" } ?: "Forgot device"
            }
            publishLocked()
        }
        // DESK-SYNC-04: close network sockets outside the controller state lock.
        removedSession?.let { runCatching { it.close() } }
        activeListener?.disconnectPeer(phoneId)
    }

    /**
     * A connection decides once, as it opens, whether it carries data. So the switch closes the phone's open connection:
     * the phone connects again within a few seconds, and that one follows the new choice.
     */
    fun setPhoneSyncEnabled(phoneId: String, enabled: Boolean) {
        val open = synchronized(lock) {
            val changed = phones.canSync(phoneId) != enabled
            phones.setPhoneSyncEnabled(phoneId, enabled)
            publishLocked()
            activeSessions[phoneId].takeIf { changed }
        } ?: return
        // DESK-SYNC-04: close network sockets outside the controller state lock.
        runCatching { open.close() }
        synchronized(lock) { listener }?.disconnectPeer(phoneId)
    }

    /** Triggers an immediate sync push to [phoneId] if connected and allowed (PLAN.md Task 14.6). */
    fun syncNow(phoneId: String): Boolean {
        if (!phones.canSync(phoneId)) {
            synchronized(lock) { statusNotice = "Sync is turned off for this phone."; publishLocked() }
            return false
        }
        val session = activeSessions[phoneId]
        if (session == null || !session.open) {
            synchronized(lock) { statusNotice = "Connect this phone on Wi-Fi to sync now."; publishLocked() }
            return false
        }
        val store = syncStore
        if (store != null) {
            store.refresh(clock())
            val beforeCursor = store.cursor(phoneId)
            val pending = store.changesSince(beforeCursor, 1).records
            val pushed = runCatching { session.push(); true }.getOrElse { error ->
                phones.recordError(phoneId, wifiSyncProblemText(error))
                synchronized(lock) { publishLocked() }
                return false
            }
            if (!pushed) return false
            if (pending.isEmpty()) {
                phones.recordSynced(phoneId, 0, 0, desktopSyncChangeSummary(0, 0))
                // NET-03: this runs on the single Wi-Fi sync executor. It used to sleep up to 5 s waiting for acks,
                // which kept every other sync action behind it. `push` already put the first batch on the wire; later
                // acks drive `push` again and record their exact counts through SyncPeerHandler.onSent.
            }
            val activeRecords = store.allActiveRecords()
            if (activeRecords.isNotEmpty()) {
                runCatching { writeBackupNow(phoneId, activeRecords, todayProvider()) }
            }
        }
        synchronized(lock) { publishLocked() }
        return true
    }

    /** Pushes local desktop data changes to every currently connected phone allowed to sync (Task 14.6). */
    fun notifyLocalDataChanged() {
        val store = syncStore ?: return
        if (!phones.isEnabled()) return
        // A reconnect or an incoming merge can already have logged the edit. Each peer's cursor
        // determines whether there is still something to send.
        store.refresh(clock())
        for ((peerId, session) in activeSessions) {
            if (session.open && phones.canSync(peerId)) {
                runCatching { session.push() }.onFailure { error ->
                    phones.recordError(peerId, wifiSyncProblemText(error))
                }
            }
        }
        synchronized(lock) { publishLocked() }
    }

    /** Restores a dated backup's records into the sync log and pushes them to [phoneId] via sync (Task 14.7). */
    fun restoreBackup(phoneId: String, date: LocalDate): Int {
        val store = syncStore ?: return 0
        val entry = backups.listBackups(phoneId).firstOrNull { it.date == date } ?: return 0
        val records = backups.readRestoreRecords(entry.file, phones.identity().id, clock())
        if (records.isEmpty()) return 0
        store.apply(records)
        activeSessions[phoneId]?.takeIf { it.open }?.let { runCatching { it.push() } }
        synchronized(lock) {
            statusNotice = "Queued ${records.size} records from $date backup to restore to phone."
            publishLocked()
        }
        return records.size
    }

    /** Sends a one-time settings copy to a connected phone (Task 14.8). */
    fun copySettingsToPhone(phoneId: String, choices: Set<String> = CopiedSettings.names): Boolean {
        val session = activeSessions[phoneId]?.takeIf { it.open }
        if (session == null) {
            synchronized(lock) { statusNotice = "Connect this phone on Wi-Fi to copy settings."; publishLocked() }
            return false
        }
        val values = settingsCopyProvider?.invoke(choices).orEmpty()
        if (values.isEmpty()) return false
        return runCatching {
            session.copySettings(values)
            val name = phones.list().firstOrNull { it.id == phoneId }?.name ?: "phone"
            synchronized(lock) { statusNotice = "Copied settings to $name"; publishLocked() }
            true
        }.getOrElse { error ->
            phones.recordError(phoneId, wifiSyncProblemText(error))
            synchronized(lock) { publishLocked() }
            false
        }
    }

    /** Hands desktop's current playback queue off to [phoneId] (Task 14.9). */
    fun handOffToPhone(phoneId: String): Boolean {
        val session = activeSessions[phoneId]?.takeIf { it.open } ?: return false
        val state = handoffBuilder?.invoke() ?: return false
        return runCatching {
            session.handoff(state)
            true
        }.getOrDefault(false)
    }

    /** Sends a [RemoteCommand] to [phoneId] (Task 14.10). */
    fun sendRemote(phoneId: String, command: RemoteCommand): Boolean {
        val session = activeSessions[phoneId]?.takeIf { it.open } ?: return false
        return runCatching {
            session.remote(command)
            true
        }.getOrDefault(false)
    }

    /** Broadcasts desktop's `playing` signal to connected phones so latest-to-play wins (Task 14.10). */
    fun notifyDesktopPlaying() {
        for ((_, session) in activeSessions) {
            if (session.open) runCatching { session.playing() }
        }
    }

    /** Broadcasts desktop's current [NowPlaying] to connected phones (Task 14.10). */
    fun broadcastNowPlaying(now: NowPlaying?) {
        for ((_, session) in activeSessions) {
            if (session.open) runCatching { session.nowPlaying(now) }
        }
    }

    /** Sends desktop's current [NowPlaying] and opens synced lyrics on [phoneId] without pausing or transferring control. */
    fun projectLyricsToPhone(phoneId: String, now: NowPlaying): Boolean {
        val session = activeSessions[phoneId]?.takeIf { it.open } ?: return false
        return runCatching {
            session.nowPlaying(now)
            session.remote(RemoteCommand.ProjectLyrics)
            true
        }.getOrDefault(false)
    }

    /** Asks [phoneId] to start or stop streaming its live queue snapshot (Task 15.10). */
    fun watchPhoneQueue(phoneId: String, on: Boolean): Boolean {
        val session = activeSessions[phoneId]?.takeIf { it.open } ?: return false
        if (!on) {
            synchronized(lock) {
                phoneQueues.remove(phoneId)
                phoneQueueUnavailable.remove(phoneId)
                publishLocked()
            }
        }
        return runCatching {
            session.watchQueue(on)
            true
        }.getOrDefault(false)
    }

    /** Sends a remote queue edit (Move, Remove, Jump, PlayNext) to [phoneId] (Task 15.10). */
    fun editPhoneQueue(phoneId: String, edit: QueueEdit): Boolean {
        val session = activeSessions[phoneId]?.takeIf { it.open } ?: return false
        return runCatching {
            session.editQueue(edit)
            true
        }.getOrDefault(false)
    }

    /** Broadcasts desktop's [QueueSnapshot] to connected phones watching it (Task 14.12). */
    fun sendQueueToPeer(phoneId: String, snapshot: QueueSnapshot): Boolean {
        val session = activeSessions[phoneId]?.takeIf { it.open } ?: return false
        return runCatching { session.sendQueue(snapshot); true }.getOrDefault(false)
    }

    /** Active session lookup for tests and remote helpers. */
    fun activeSession(phoneId: String): SyncSession? = activeSessions[phoneId]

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
            approveOneTap = ::awaitOneTapApproval,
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
        pendingOneTap?.second?.complete(false)
        pendingOneTap = null
        activeSessions.values.forEach { runCatching { it.close() } }
        activeSessions.clear()
        connectedIds.clear()
        playingByPhone.clear()
        playingReceivedNanos.clear()
        phoneQueues.clear()
        phoneQueueUnavailable.clear()
        phoneQueueNotice = null
        runCatching { current?.stop() }
    }

    /**
     * NET-02: the UI reads `backupsByPhone` on every state publish. A directory listing each time was visible churn
     * under the controller lock; this reuses a listing for [BACKUP_LIST_CACHE_MS], and every backup write or delete
     * made here invalidates it, so the list a person sees still reflects the latest write immediately.
     */
    private fun backupsFor(phoneId: String): List<SyncBackupEntry> {
        val now = clock()
        val cached = backupCache[phoneId]
        if (cached != null && now - cached.atMs in 0 until BACKUP_LIST_CACHE_MS) return cached.entries
        val fresh = backups.listBackups(phoneId)
        backupCache[phoneId] = CachedBackups(now, fresh)
        return fresh
    }

    /** NET-01: writes today's backup through one path, so the list cache and the write throttle stay in step. */
    private fun writeBackupNow(phoneId: String, records: List<SyncRecord>, date: LocalDate) {
        backups.writeBackup(phoneId, records, date)
        backupCache.remove(phoneId)
        lastBackupAt[phoneId] = clock()
    }

    /**
     * NET-01: the ack callbacks used to serialize the whole change log and write it to disk on every batch (up to 400
     * per sync). They now write at most once per [BACKUP_WRITE_INTERVAL_MS]; a failed write is retried on the next
     * batch. The session start and Sync now still force a fresh backup.
     */
    private fun maybeWriteBackup(phoneId: String, store: DesktopSyncStore) {
        val now = clock()
        val last = lastBackupAt[phoneId]
        if (last != null && now - last < BACKUP_WRITE_INTERVAL_MS) return
        runCatching {
            val records = store.allActiveRecords()
            if (records.isNotEmpty()) writeBackupNow(phoneId, records, todayProvider())
        }
    }

    private fun runPeerSession(peer: PairedPeer, channel: SecureChannel, link: FrameLink) {
        phones.recordConnected(peer.id, peer.name)
        fun publishConnected() = synchronized(lock) {
            connectedIds += peer.id
            lastConnectionResult = "Connected (${peer.name})"
            lastConnectionAt = clock()
            publishLocked()
        }
        var session: SyncSession? = null
        var delegate: SyncPeerHandler? = null
        try {
            val custom = customSessionHandler
            if (custom != null) {
                publishConnected()
                custom(peer, channel, link)
                return
            }
            val canSync = phones.canSync(peer.id)
            val activeStore = if (canSync) syncStore?.also { it.refresh(clock()) } else null
            val sessionSent = java.util.concurrent.atomic.AtomicInteger(0)
            val sessionTaken = java.util.concurrent.atomic.AtomicInteger(0)
            val sessionKinds = Collections.synchronizedList(mutableListOf<String>())
            val handler = object : SyncPeerHandler {
                override fun onSent(count: Int, kinds: List<String>) {
                    val sentNow = sessionSent.addAndGet(count)
                    val takenNow = sessionTaken.get()
                    sessionKinds.addAll(kinds)
                    phones.recordSynced(
                        peer.id,
                        sent = sentNow,
                        taken = takenNow,
                        summary = desktopSyncChangeSummary(sentNow, takenNow, ArrayList(sessionKinds)),
                    )
                    if (activeStore != null) {
                        val seen = deletionsSeenBy(activeStore, phones.list().map { it.id })
                        if (seen > 0L) activeStore.pruneDeleted(seen)
                        maybeWriteBackup(peer.id, activeStore)
                    }
                    delegate?.onSent(count, kinds)
                    synchronized(lock) { publishLocked() }
                }

                override fun onSynced(applied: List<SyncRecord>) {
                    val sentNow = sessionSent.get()
                    val takenNow = sessionTaken.addAndGet(applied.size)
                    sessionKinds.addAll(applied.map { it.kind })
                    phones.recordSynced(
                        peer.id,
                        sent = sentNow,
                        taken = takenNow,
                        summary = desktopSyncChangeSummary(sentNow, takenNow, ArrayList(sessionKinds)),
                    )
                    if (activeStore != null) {
                        val seen = deletionsSeenBy(activeStore, phones.list().map { it.id })
                        if (seen > 0L) activeStore.pruneDeleted(seen)
                        maybeWriteBackup(peer.id, activeStore)
                    }
                    delegate?.onSynced(applied)
                    synchronized(lock) { publishLocked() }
                }

                override fun onSettingsCopied(values: Map<String, String>) {
                    onIncomingSettingsCopied?.invoke(peer, values)
                    delegate?.onSettingsCopied(values)
                    synchronized(lock) {
                        statusNotice = "Applied copied settings from ${peer.name}"
                        publishLocked()
                    }
                }

                override fun onHandoff(state: HandoffState, onTaken: () -> Unit) {
                    delegate?.onHandoff(state, onTaken)
                }

                override fun onHandedOff() {
                    delegate?.onHandedOff()
                }

                override fun onRemote(command: RemoteCommand) {
                    delegate?.onRemote(command)
                }

                override fun onNowPlaying(now: NowPlaying?) {
                    val receivedNanos = if (now != null) System.nanoTime() else 0L
                    delegate?.onNowPlaying(now)
                    synchronized(lock) {
                        if (activeSessions[peer.id] === session) {
                            if (now == null) {
                                playingByPhone.remove(peer.id)
                                playingReceivedNanos.remove(peer.id)
                            } else {
                                playingByPhone[peer.id] = now
                                playingReceivedNanos[peer.id] = receivedNanos
                            }
                            publishLocked()
                        }
                    }
                }

                override fun onOtherPlaying() {
                    delegate?.onOtherPlaying()
                }

                override fun onQueueWatch(on: Boolean): Boolean =
                    delegate?.onQueueWatch(on) ?: false

                override fun onQueue(snapshot: QueueSnapshot) {
                    synchronized(lock) {
                        if (activeSessions[peer.id] === session) {
                            phoneQueues[peer.id] = snapshot
                            phoneQueueUnavailable.remove(peer.id)
                            publishLocked()
                        }
                    }
                    delegate?.onQueue(snapshot)
                }

                override fun onQueueUnavailable() {
                    synchronized(lock) {
                        if (activeSessions[peer.id] === session) {
                            phoneQueues.remove(peer.id)
                            phoneQueueUnavailable += peer.id
                            publishLocked()
                        }
                    }
                    delegate?.onQueueUnavailable()
                }

                override fun onQueueEdit(edit: QueueEdit): QueueEditResult =
                    delegate?.onQueueEdit(edit) ?: QueueEditResult.off(edit)

                override fun onQueueEditResult(result: QueueEditResult) {
                    val notice = when (result.status) {
                        QueueEditResult.Status.OK -> null
                        QueueEditResult.Status.GONE -> "That song already left ${peer.name}'s queue — refreshed."
                        QueueEditResult.Status.REFUSED -> "${peer.name} couldn't edit the queue right now — refreshed."
                        QueueEditResult.Status.OFF -> "Queue editing is off on ${peer.name}."
                    }
                    synchronized(lock) {
                        if (activeSessions[peer.id] === session) {
                            if (result.status == QueueEditResult.Status.OFF) {
                                phoneQueues.remove(peer.id)
                                phoneQueueUnavailable += peer.id
                            }
                            if (notice != null) {
                                phoneQueueNotice = notice
                                statusNotice = notice
                            }
                            publishLocked()
                        }
                    }
                    if (result.status == QueueEditResult.Status.GONE || result.status == QueueEditResult.Status.REFUSED) {
                        runCatching { session?.watchQueue(true) }
                    }
                    delegate?.onQueueEditResult(result)
                }

                override fun onClosed(failure: SyncFailure?) {
                    if (failure != null) {
                        phones.recordError(peer.id, wifiSyncProblemText(failure))
                    }
                    delegate?.onClosed(failure)
                }
            }
            val current = SyncSession(peer.id, channel, link, activeStore, handler)
            session = current
            delegate = playbackPeerHandler?.invoke(peer, current)
            activeSessions[peer.id] = current
            publishConnected()
            if (activeStore != null) {
                val today = todayProvider()
                if (backups.listBackups(peer.id).none { it.date == today }) {
                    val records = activeStore.allActiveRecords()
                    if (records.isNotEmpty()) {
                        runCatching { writeBackupNow(peer.id, records, today) }
                        synchronized(lock) { publishLocked() }
                    }
                }
            }
            current.run()
        } finally {
            // DESK-SYNC-03: only the session that is still this peer's own may tear it down. A reconnect that installed
            // its replacement before this `finally` ran had the replacement removed and the phone marked disconnected
            // while its socket was alive.
            val mine = session
            // A custom handler's connection has no session of ours to compare, so it tears down as it always did; ours
            // goes only if it is still the one registered for this peer.
            if (mine == null) { activeSessions.remove(peer.id); connectedIds -= peer.id }
            else if (activeSessions.remove(peer.id, mine)) connectedIds -= peer.id
            synchronized(lock) {
                if (activeSessions[peer.id] == null) {
                    playingByPhone.remove(peer.id)
                    playingReceivedNanos.remove(peer.id)
                    phoneQueues.remove(peer.id)
                    phoneQueueUnavailable.remove(peer.id)
                }
                publishLocked()
            }
        }
    }

    /** Blocks the pairing worker thread until the user clicks Allow or Decline (or 60s expires). Only 1 prompt at a time. */
    private fun awaitOneTapApproval(request: OneTapRequest): Boolean {
        val id = java.util.UUID.randomUUID().toString()
        val future = java.util.concurrent.CompletableFuture<Boolean>()
        val pending = PendingOneTapPair(
            requestId = id,
            phoneId = request.phoneId,
            phoneName = request.phoneName,
            code = request.sasCode,
            expiresAtMs = clock() + 60_000L,
        )
        synchronized(lock) {
            if (pendingOneTap != null) return false
            pendingOneTap = pending to future
            publishLocked()
        }
        return try {
            future.get(60_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            false
        } finally {
            synchronized(lock) {
                if (pendingOneTap?.first?.requestId == id) {
                    pendingOneTap = null
                    publishLocked()
                }
            }
        }
    }

    fun respondOneTapPair(requestId: String, allow: Boolean) = synchronized(lock) {
        val active = pendingOneTap
        if (active != null && active.first.requestId == requestId) {
            pendingOneTap = null
            active.second.complete(allow)
            publishLocked()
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
                    event.peer != null && (event.kind == "pair_start" || event.kind == "pair_request") -> {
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
        val phoneList = phones.list()
        val backupMap = phoneList.associate { it.id to backupsFor(it.id) }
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
            pendingOneTapPair = pendingOneTap?.first,
            pairedPhones = phoneList,
            connectedPhoneIds = connectedIds.toSet(),
            backupsByPhone = backupMap,
            phoneNowPlaying = playingByPhone.values.maxByOrNull { it.sentAt },
            phoneNowPlayingPeerId = playingByPhone.maxByOrNull { it.value.sentAt }?.key,
            playingByPhone = playingByPhone.toMap(),
            playingReceivedAtNanos = playingReceivedNanos.toMap(),
            phoneQueues = phoneQueues.toMap(),
            phoneQueueUnavailable = phoneQueueUnavailable.toSet(),
            phoneQueueNotice = phoneQueueNotice,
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
