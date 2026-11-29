package com.musicglass.sync

/** What a device does with what the other one sends after the handshake. Every call comes from the session's reader thread. */
interface SyncPeerHandler {
    /** Records taken from the other device ([applied] of them won the merge). */
    fun onSynced(applied: List<SyncRecord>) {}
    /** Records this device sent that the other device just acknowledged. */
    fun onSent(count: Int, kinds: List<String>) {}
    /**
     * The other device sent changes but has no store to keep them in (per-device sync is off there). Nothing was
     * applied and nothing was acknowledged, so it sends the same batch on the next connection.
     */
    fun onSyncUnavailable() {}
    fun onSettingsCopied(values: Map<String, String>) {}
    /** Start playing [state] here; true when this device took it over, which tells the other one to pause. */
    fun onHandoff(state: HandoffState): Boolean = false
    /** Asynchronous players can acknowledge once the received queue actually starts. */
    fun onHandoff(state: HandoffState, onTaken: () -> Unit) {
        if (onHandoff(state)) onTaken()
    }
    /** The other device took over what this one handed it: pause here (plan item 22). */
    fun onHandedOff() {}
    fun onRemote(command: RemoteCommand) {}
    /** What the other device plays, or null when it stopped. */
    fun onNowPlaying(now: NowPlaying?) {}
    /** The other device started playing: the latest to press play wins (plan item 28). */
    fun onOtherPlaying() {}
    /**
     * Touch remote (plan item 34): the other device asks to watch this one's queue ([on]) or stops watching. Return true
     * to accept, then send [SyncSession.sendQueue] now and after every change; false (the default, the feature off)
     * answers `queue_unavailable`.
     */
    fun onQueueWatch(on: Boolean): Boolean = false
    /** The other device's whole queue, after a watch was accepted. */
    fun onQueue(snapshot: QueueSnapshot) {}
    /** The other device's watch was refused: its touch remote is off. */
    fun onQueueUnavailable() {}
    /** Apply [edit] to this device's queue. The default refuses it: the touch remote is off. */
    fun onQueueEdit(edit: QueueEdit): QueueEditResult = QueueEditResult.off(edit)
    fun onQueueEditResult(result: QueueEditResult) {}
    fun onClosed(failure: SyncFailure?) {}
}

/**
 * One open, authenticated link between two paired devices, the same on both sides. [run] reads until the link closes;
 * the other calls may come from any thread. Data sync is symmetric: each side sends its changes since the other's last
 * acknowledgement, one batch in flight, and acknowledges what it receives after merging it ([mergeRecord]).
 */
class SyncSession(private val peer: String, private val channel: SecureChannel, private val link: FrameLink,
    private val store: SyncStore?, private val handler: SyncPeerHandler, private val batchSize: Int = 400,
    private val idleTimeoutMs: Long = 5 * 60_000L) {
    @Volatile private var inFlight = false
    /** The highest cursor this device has actually put on the wire; a peer may only acknowledge up to it. */
    @Volatile private var sentUpto = 0L
    /** Exact record count and kinds in the currently in-flight batch, reported on ack. */
    private var inFlightCount = 0
    private var inFlightKinds: List<String> = emptyList()
    /** Only the reader thread ([run]) touches it. */
    private val queueParts = QueueAssembler()
    @Volatile var open = true; private set
    /** When the last message was handled, for a sync that closes once both sides have gone quiet ([settled]). */
    @Volatile var lastMessageAt = System.currentTimeMillis(); private set

    /** True when nothing of this device's is on its way and nothing came for [quietMs]. */
    fun settled(quietMs: Long, now: Long = System.currentTimeMillis()) = !inFlight && now - lastMessageAt >= quietMs

    /** Reads and handles messages until the link closes. Blocking: call on its own thread. */
    fun run() {
        var failure: SyncFailure? = null
        try {
            push()
            while (open) { handle(channel.open(link.receive(idleTimeoutMs))); lastMessageAt = System.currentTimeMillis() }
        } catch (e: SyncFailure) { if (e !is SyncFailure.Closed) failure = e }
        finally { open = false; link.close(); handler.onClosed(failure) }
    }

    /** Sends this device's changes the other has not acknowledged yet, unless a batch is already on its way. */
    fun push() {
        val store = store ?: return
        val batch = synchronized(this) {
            if (inFlight || !open) return
            val cursor = store.cursor(peer)
            var limit = batchSize.coerceAtLeast(1)
            var next = store.changesSince(cursor, limit)
            // A batch is bounded by bytes as well as by count: one large playlist used to make the frame too big to
            // encode, which ended the link before the cursor could move, so the same batch failed on every reconnect.
            while (next.records.isNotEmpty() && !changesFit(next.records)) {
                if (limit == 1) {
                    val tooBig = next.records.first()
                    throw SyncFailure.BadMessage(
                        "a change is too large to send (${tooBig.kind}/${tooBig.id}, ${tooBig.body.size} bytes)")
                }
                limit = (limit + 1) / 2
                next = store.changesSince(cursor, limit)
            }
            next.takeIf { it.records.isNotEmpty() }?.also {
                inFlight = true
                sentUpto = it.upto
                inFlightCount = it.records.size
                inFlightKinds = it.records.map { r -> r.kind }
            } ?: return
        }
        try {
            send(SyncMessage("changes", mapOf("records" to SyncCodec.records(batch.records), "upto" to batch.upto.toString().utf8(),
                "more" to batch.more.toString().utf8())))
        } catch (e: Throwable) {
            synchronized(this) {
                inFlight = false
                inFlightCount = 0
                inFlightKinds = emptyList()
            }
            throw e
        }
    }

    fun copySettings(values: Map<String, String>) = send(CopiedSettings.toMessage(values))
    fun handoff(state: HandoffState) = send(state.toMessage())
    fun remote(command: RemoteCommand) = send(command.toMessage())
    fun nowPlaying(now: NowPlaying?) = send(now?.toMessage() ?: SyncMessage.of("now_playing", "stopped" to true))
    fun playing() = send(SyncMessage.of("playing"))
    fun ping() = send(SyncMessage.of("ping"))
    fun watchQueue(on: Boolean) = send(SyncMessage.of("queue_watch", "on" to on))
    fun sendQueue(snapshot: QueueSnapshot) = snapshot.toMessages().forEach(::send)
    fun editQueue(edit: QueueEdit) = send(edit.toMessage())
    fun close() { if (open) runCatching { send(SyncMessage.of("bye")) }; open = false; link.close() }

    fun send(message: SyncMessage) = synchronized(link) { link.send(channel.seal(message)) }

    private fun handle(m: SyncMessage) {
        when (m.type) {
            "changes" -> {
                val incoming = SyncCodec.records(m.bytes("records"))
                val target = store
                if (target == null) {
                    // No store here (a watching or per-device-off peer): acknowledge nothing, so the sender keeps its
                    // cursor and offers this batch again once a store can take it, rather than counting it as applied.
                    send(SyncMessage.of("sync_unavailable"))
                    handler.onSyncUnavailable()
                    return
                }
                val winners = target.merge(incoming)
                if (winners.isNotEmpty()) handler.onSynced(winners)
                send(SyncMessage.of("ack", "upto" to m.long("upto")))
            }
            "ack" -> {
                // SHARED-SYNC-02: only what this device actually sent may be acknowledged. Trusting the number let a
                // stale or hostile peer move the cursor past changes that were never delivered, so they stopped coming.
                val upto = m.long("upto")
                val (ackCount, ackKinds) = synchronized(this) {
                    val accepted = upto in 1..sentUpto
                    val count = if (accepted) inFlightCount else 0
                    val kinds = if (accepted) inFlightKinds else emptyList()
                    inFlight = false
                    inFlightCount = 0
                    inFlightKinds = emptyList()
                    count to kinds
                }
                if (upto in 1..sentUpto) {
                    store?.setCursor(peer, upto)
                    if (ackCount > 0) handler.onSent(ackCount, ackKinds)
                }
                push()
            }
            // The other device has no store to keep our changes in: it acknowledged nothing, so they go again later.
            "sync_unavailable" -> handler.onSyncUnavailable()
            "settings_copy" -> handler.onSettingsCopied(CopiedSettings.from(m))
            "handoff" -> handler.onHandoff(HandoffState.from(m)) {
                if (open) runCatching { send(SyncMessage.of("handoff_taken")) }
            }
            "handoff_taken" -> handler.onHandedOff()
            "remote", "remote_output", "project_lyrics" -> handler.onRemote(RemoteCommand.from(m))
            "now_playing" -> handler.onNowPlaying(if (m.fields.containsKey("stopped")) null else NowPlaying.from(m))
            "playing" -> handler.onOtherPlaying()
            "queue_watch" -> { val on = m.text("on") == "true"; if (!handler.onQueueWatch(on) && on) send(SyncMessage.of("queue_unavailable")) }
            "queue" -> queueParts.add(m)?.let(handler::onQueue)
            "queue_unavailable" -> handler.onQueueUnavailable()
            "queue_edit" -> send(handler.onQueueEdit(QueueEdit.from(m)).toMessage())
            "queue_edit_result" -> handler.onQueueEditResult(QueueEditResult.from(m))
            "ping" -> send(SyncMessage("pong", m.fields))
            "bye" -> open = false
            "error" -> throw SyncFailure.from(m)
            // A newer peer's message this build does not know is skipped, not fatal.
            else -> Unit
        }
    }
}
