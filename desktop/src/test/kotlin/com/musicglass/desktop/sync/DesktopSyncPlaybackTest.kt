package com.musicglass.desktop.sync

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.musicglass.desktop.ActionContext
import com.musicglass.desktop.DesktopCommand
import com.musicglass.desktop.DesktopHostTestFixture
import com.musicglass.desktop.EmptyDesktopTrack
import com.musicglass.desktop.FullPlayerRedesignControlsColumn
import com.musicglass.desktop.FullPlayerState
import com.musicglass.desktop.HostSnapshot
import com.musicglass.desktop.fullPlayerState
import com.musicglass.desktop.LyricLine
import com.musicglass.desktop.LyricsDocument
import com.musicglass.desktop.PhoneLyricsStage
import com.musicglass.desktop.QueueEntry as DesktopQueueEntry
import com.musicglass.desktop.RepeatMode
import com.musicglass.desktop.RiffColors
import com.musicglass.desktop.RiffTheme
import com.musicglass.desktop.SleepMode
import com.musicglass.desktop.SongItem
import com.musicglass.desktop.phoneLyricsActiveLine
import com.musicglass.desktop.phoneLyricsPositionMs
import com.musicglass.desktop.renderedText
import com.musicglass.desktop.songActions
import com.musicglass.desktop.withOffscreenUi
import com.musicglass.sync.FrameLink
import com.musicglass.sync.HandoffState
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.QueuedFrameLink
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncSession
import com.musicglass.sync.SyncSong
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** PLAN.md Tasks 14.9–14.12: handoff both ways, every remote command both ways, phone lyrics screen, and touch remote (off & on + concurrent edit). */
class DesktopSyncPlaybackTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule internal val hosts = DesktopHostTestFixture()

    private fun song(videoId: String, title: String = "Song $videoId") = SongItem(
        id = "youtube:$videoId",
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 200_000L,
        dominantColor = RiffColors.raised,
        deckMesh = EmptyDesktopTrack.deckMesh,
        lyrics = emptyList(),
        scope = "guest",
        artworkKey = null,
        available = true,
        artworkUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
    )

    private fun openLoopbackLink(port: Int, host: String = "127.0.0.1"): FrameLink {
        val client = HttpClient.newHttpClient()
        lateinit var link: QueuedFrameLink
        val wsRef = arrayOfNulls<WebSocket>(1)
        link = QueuedFrameLink(
            sender = { frame ->
                val ws = wsRef[0] ?: throw SyncFailure.Closed()
                try {
                    ws.sendBinary(ByteBuffer.wrap(frame), true).get(10, TimeUnit.SECONDS)
                } catch (_: Throwable) {
                    throw SyncFailure.Closed()
                }
            },
            closer = {
                wsRef[0]?.let { runCatching { it.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS) } }
                wsRef[0]?.abort()
            },
        )
        val buffer = java.io.ByteArrayOutputStream()
        val ws = client.newWebSocketBuilder()
            .buildAsync(
                URI("ws://$host:$port$SYNC_PATH"),
                object : WebSocket.Listener {
                    override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*> {
                        val chunk = ByteArray(data.remaining())
                        data.get(chunk)
                        buffer.write(chunk)
                        if (last) {
                            link.deliver(buffer.toByteArray())
                            buffer.reset()
                        }
                        webSocket.request(1)
                        return CompletableFuture.completedFuture(null)
                    }

                    override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String?): CompletionStage<*> {
                        link.closed()
                        return CompletableFuture.completedFuture(null)
                    }

                    override fun onError(webSocket: WebSocket, error: Throwable?) {
                        link.closed()
                    }
                },
            )
            .get(10, TimeUnit.SECONDS)
        wsRef[0] = ws
        return link
    }

    private fun noopAnnouncer(): SyncAnnouncer = object : SyncAnnouncer {
        override fun start(name: String, id: String, port: Int): Result<String> = Result.success("Desk")
        override fun stop() {}
    }

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(20L)
        }
        assertTrue(predicate(), "Condition timed out after $timeoutMs ms")
    }

    @Test fun handoffAndEveryRemoteCommandWorkBothWays() {
        val dir = folder.newFolder("sync-playback")
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        val desktopCommands = LinkedBlockingQueue<DesktopCommand>()
        var currentSnap = HostSnapshot(
            queueEntries = listOf(DesktopQueueEntry("e1", song("11111111111", "Track One"))),
            currentEntryId = "e1",
            currentTrack = song("11111111111", "Track One"),
            isPlaying = true,
            playWhenReady = true,
            repeatMode = RepeatMode.All,
            isShuffle = true,
        )
        val phoneEvents = LinkedBlockingQueue<Any>()
        val controller = DesktopWifiSyncController(
            directory = dir,
            port = 0,
            addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
            announcerFactory = ::noopAnnouncer,
        )
        val coordinator = DesktopSyncPlaybackCoordinator(controller, scheduler)
        controller.handoffBuilder = { handoffFromDesktop(currentSnap, 42_000L, "guest") }
        controller.playbackPeerHandler = { peer, session ->
            DesktopPlaybackSyncHandler(
                peer = peer,
                session = session,
                snapshotProvider = { currentSnap },
                dispatch = { cmd -> desktopCommands.put(cmd) },
                dispatchSync = { cmd -> desktopCommands.put(cmd); currentSnap },
                isTouchRemoteEnabled = { controller.phones.isTouchRemoteEnabled() },
                watchers = coordinator.queueWatchers,
                onSleepTimerFromPeer = { coordinator.lastSleepEndsAt = it },
                onRequestHandoff = { controller.handOffToPhone(peer.id) },
            )
        }
        try {
            controller.confirmFirewallAndEnable()
            val port = assertNotNull(controller.state.value.boundPort)
            val code = assertNotNull(controller.openPairing())
            val phoneId = SyncIdentity("phone-rc", "Pixel 9")
            val key = PhoneSync.pair(openLoopbackLink(port), phoneId, code)

            val link = openLoopbackLink(port)
            val (ch, _) = PhoneSync.connect(link, phoneId, key)
            val phoneSession = SyncSession(
                key.id,
                ch,
                link,
                store = null,
                handler = object : SyncPeerHandler {
                    override fun onHandoff(state: HandoffState): Boolean { phoneEvents.put(state); return true }
                    override fun onHandedOff() { phoneEvents.put("phone_handed_off") }
                    override fun onRemote(command: RemoteCommand) { phoneEvents.put(command) }
                    override fun onNowPlaying(now: NowPlaying?) { phoneEvents.put(now ?: "stopped") }
                    override fun onOtherPlaying() { phoneEvents.put("desktop_playing") }
                },
            )
            val reader = thread { phoneSession.run() }
            awaitCondition { controller.activeSession(phoneId.id) != null }

            // 1. Handoff Phone -> Desktop (replaces desktop queue + replies handoff_taken so phone pauses)
            val handoffSongs = listOf(SyncSong("22222222222", "From Phone", "Artist", durationMs = 180_000L))
            phoneSession.handoff(HandoffState(handoffSongs, 0, 15_000L, shuffle = true, repeat = HandoffState.REPEAT_ONE, account = "guest"))
            val applied = desktopCommands.poll(5, TimeUnit.SECONDS) as? DesktopCommand.ApplySyncHandoff
            assertNotNull(applied)
            assertEquals(15_000L, applied.positionMs)
            assertEquals(RepeatMode.One, applied.repeat)
            assertTrue(applied.shuffle)
            assertEquals("phone_handed_off", phoneEvents.poll(5, TimeUnit.SECONDS))
            desktopCommands.clear()

            // 2. Handoff Desktop -> Phone (phone accepts -> desktop receives onHandedOff and pauses)
            phoneSession.remote(RemoteCommand.RequestHandoff)
            val gotOnPhone = phoneEvents.poll(5, TimeUnit.SECONDS) as? HandoffState
            assertNotNull(gotOnPhone)
            assertEquals("11111111111", gotOnPhone.song.id)
            assertEquals(42_000L, gotOnPhone.positionMs)
            val pauseAfterHandoff = desktopCommands.poll(5, TimeUnit.SECONDS)
            assertEquals(DesktopCommand.SetPlaying(false), pauseAfterHandoff)
            desktopCommands.clear()

            // 3. Every RemoteCommand Phone -> Desktop
            val nowMs = System.currentTimeMillis()
            val sleepEnd = nowMs + 600_000L
            val allPhoneToDesktop = listOf(
                RemoteCommand.Play,
                RemoteCommand.Pause,
                RemoteCommand.Next,
                RemoteCommand.Previous,
                RemoteCommand.Seek(33_000L),
                RemoteCommand.SetVolume(0.35f),
                RemoteCommand.ToggleShuffle,
                RemoteCommand.CycleRepeat,
                RemoteCommand.PlayOn(handoffSongs),
                RemoteCommand.AddToQueue(handoffSongs),
                RemoteCommand.SleepTimer(sleepEnd),
                RemoteCommand.SleepTimer(0L),
                RemoteCommand.CallStarted(resumeAfter = true),
                RemoteCommand.CallEnded,
            )
            allPhoneToDesktop.forEach(phoneSession::remote)
            val received = mutableListOf<DesktopCommand>()
            awaitCondition {
                while (true) {
                    val next = desktopCommands.poll() ?: break
                    received += next
                }
                received.count { it == DesktopCommand.SetPlaying(true) } >= 2 &&
                    received.any { it is DesktopCommand.SetSleepTimer && it.plan.mode == SleepMode.Off }
            }
            assertTrue(received.contains(DesktopCommand.SetPlaying(false)))
            assertTrue(received.contains(DesktopCommand.NextTrack))
            assertTrue(received.contains(DesktopCommand.PreviousTrack))
            assertTrue(received.contains(DesktopCommand.SeekTo(33_000L)))
            assertTrue(received.contains(DesktopCommand.SetVolume(0.35f)))
            assertTrue(received.contains(DesktopCommand.ToggleShuffle))
            assertTrue(received.contains(DesktopCommand.ToggleRepeat))
            assertTrue(received.any { it is DesktopCommand.PlayCollection })
            assertTrue(received.any { it is DesktopCommand.AddTracksToQueue })
            assertTrue(received.any { it is DesktopCommand.SetSleepTimer && it.plan.mode == SleepMode.Deadline })

            // Owner, 24 November 2026: independent simultaneous playback — phone starting does NOT pause desktop.
            desktopCommands.clear()
            phoneSession.playing()
            assertEquals(null, desktopCommands.poll(250, TimeUnit.MILLISECONDS), "phone playing must not pause desktop")

            // 4. Every RemoteCommand Desktop -> Phone + NowPlaying + Playing
            val allDesktopToPhone = listOf(
                RemoteCommand.Play,
                RemoteCommand.Pause,
                RemoteCommand.Next,
                RemoteCommand.Previous,
                RemoteCommand.Seek(12_000L),
                RemoteCommand.RequestHandoff,
                RemoteCommand.SetVolume(0.65f),
                RemoteCommand.ToggleShuffle,
                RemoteCommand.CycleRepeat,
                RemoteCommand.ProjectLyrics,
                RemoteCommand.PlayOn(handoffSongs),
                RemoteCommand.AddToQueue(handoffSongs),
                RemoteCommand.SleepTimer(sleepEnd),
                RemoteCommand.CallStarted(false),
                RemoteCommand.CallEnded,
            )
            allDesktopToPhone.forEach { assertTrue(controller.sendRemote(phoneId.id, it)) }
            controller.notifyDesktopPlaying()
            controller.broadcastNowPlaying(nowPlayingFromDesktop(currentSnap, 5_000L, nowMs))
            val arrivedOnPhone = mutableListOf<Any>()
            awaitCondition {
                while (true) {
                    val next = phoneEvents.poll() ?: break
                    arrivedOnPhone += next
                }
                arrivedOnPhone.size >= allDesktopToPhone.size + 2
            }
            allDesktopToPhone.forEach { expected -> assertTrue(arrivedOnPhone.contains(expected), "Missing $expected") }
            assertTrue(arrivedOnPhone.contains("desktop_playing"))
            val advertised = assertNotNull(arrivedOnPhone.filterIsInstance<NowPlaying>().singleOrNull())
            assertEquals("11111111111", advertised.songId)
            assertTrue(advertised.shuffle)
            assertEquals(HandoffState.REPEAT_ALL, advertised.repeat)
            assertEquals(currentSnap.volume, advertised.volume)

            // 5. Menu actions include Play on <phone> and Add to <phone>'s queue when linked.
            val actions = songActions(
                song("11111111111", "Track One"),
                ActionContext(
                    dispatch = {},
                    connectedPhones = listOf(PairedPhoneRecord(phoneId.id, "Pixel 9", 1L)),
                ),
            )
            assertTrue(actions.any { it.label == "Play on Pixel 9" })
            assertTrue(actions.any { it.label == "Add to Pixel 9's queue" })

            phoneSession.close()
            reader.join(3_000)
        } finally {
            controller.close()
            scheduler.shutdownNow()
        }
    }

    @Test fun phoneLyricsScreenFollowsMessageAgeWithoutPlayingAudio() = withOffscreenUi { ui ->
        val sentAt = 1_700_000_000_000L
        val nowPlaying = NowPlaying(
            songId = "33333333333",
            title = "Midnight Lyrics",
            artist = "Singer",
            artworkUrl = "https://i.ytimg.com/vi/33333333333/hqdefault.jpg",
            positionMs = 10_000L,
            durationMs = 180_000L,
            playing = true,
            sentAt = sentAt,
        )
        val doc = LyricsDocument(
            source = "LRCLIB",
            sourceUrl = "https://lrclib.net",
            lines = listOf(
                LyricLine(0L, 9_999L, "Line zero"),
                LyricLine(10_000L, 14_999L, "Line ten"),
                LyricLine(15_000L, 24_999L, "Line fifteen"),
                LyricLine(25_000L, 35_000L, "Line twenty five"),
            ),
        )
        // Age-corrected position: +6.5 s after sentAt -> 16.5 s -> active line index 2 ("Line fifteen").
        assertEquals(16_500L, phoneLyricsPositionMs(nowPlaying, sentAt + 6_500L))
        assertEquals(2, phoneLyricsActiveLine(doc, nowPlaying, sentAt + 6_500L))
        // Paused does not advance with wall clock.
        assertEquals(10_000L, phoneLyricsPositionMs(nowPlaying.copy(playing = false), sentAt + 20_000L))
        assertEquals(1, phoneLyricsActiveLine(doc, nowPlaying.copy(playing = false), sentAt + 20_000L))

        val scene = ImageComposeScene(1000, 800, Density(1f), ui) {
            RiffTheme(true) {
                PhoneLyricsStage(
                    nowPlaying = nowPlaying,
                    peerName = "Pixel 9",
                    loadLyrics = { doc },
                    onClose = {},
                    nowProvider = { sentAt + 6_500L },
                    preloadedDocument = doc,
                )
            }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            val text = scene.renderedText().joinToString("\n")
            assertTrue(text.contains("Midnight Lyrics"))
            assertTrue(text.contains("Playing on Pixel 9"))
            assertTrue(text.contains("Line fifteen"))
            assertTrue(java.awt.Window.getWindows().isEmpty())
        } finally {
            scene.close()
        }
    }

    @Test fun touchRemoteIsInactiveByDefaultAndHandlesEditsAndConcurrentRemovalsWhenEnabled() {
        val dir = folder.newFolder("touch-remote")
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        hosts.create(folder.newFolder("touch-host")).use { host ->
            val trackA = song("aaaaaaaaaaa", "Track A")
            val trackB = song("bbbbbbbbbbb", "Track B")
            val trackC = song("ccccccccccc", "Track C")
            host.dispatch(DesktopCommand.PlayCollection(listOf(trackA, trackB, trackC), 0))
            host.awaitActor().get(5, TimeUnit.SECONDS)

            val controller = DesktopWifiSyncController(
                directory = dir,
                port = 0,
                addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
                announcerFactory = ::noopAnnouncer,
            )
            // Verify default is OFF (D39).
            assertFalse(controller.phones.isTouchRemoteEnabled())

            val coordinator = DesktopSyncPlaybackCoordinator(controller, scheduler, debounceMs = 50L)
            controller.playbackPeerHandler = { peer, session ->
                DesktopPlaybackSyncHandler(
                    peer = peer,
                    session = session,
                    snapshotProvider = { host.snapshot },
                    dispatch = { cmd -> host.dispatch(cmd) },
                    dispatchSync = { cmd -> host.dispatch(cmd) },
                    isTouchRemoteEnabled = { controller.phones.isTouchRemoteEnabled() },
                    watchers = coordinator.queueWatchers,
                )
            }
            try {
                controller.confirmFirewallAndEnable()
                val port = assertNotNull(controller.state.value.boundPort)
                val code = assertNotNull(controller.openPairing())
                val phoneId = SyncIdentity("phone-tr", "Pixel Touch")
                val key = PhoneSync.pair(openLoopbackLink(port), phoneId, code)

                val events = LinkedBlockingQueue<Any>()
                val link = openLoopbackLink(port)
                val (ch, _) = PhoneSync.connect(link, phoneId, key)
                val phoneSession = SyncSession(
                    key.id,
                    ch,
                    link,
                    store = null,
                    handler = object : SyncPeerHandler {
                        override fun onQueueUnavailable() { events.put("unavailable") }
                        override fun onQueue(snapshot: QueueSnapshot) { events.put(snapshot) }
                        override fun onQueueEditResult(result: QueueEditResult) { events.put(result) }
                    },
                )
                val reader = thread { phoneSession.run() }
                awaitCondition { controller.activeSession(phoneId.id) != null }

                // 1. Switch OFF (0.40.0 default): watch returns queue_unavailable, edit returns OFF.
                phoneSession.watchQueue(true)
                assertEquals("unavailable", events.poll(5, TimeUnit.SECONDS))
                phoneSession.editQueue(QueueEdit.Remove("req-off", 0L, host.snapshot.queueEntries[1].queueId))
                val offResult = events.poll(5, TimeUnit.SECONDS) as QueueEditResult
                assertEquals(QueueEditResult.Status.OFF, offResult.status)

                // 2. Switch ON: watch receives full QueueSnapshot with occurrence ids.
                controller.phones.setTouchRemoteEnabled(true)
                phoneSession.watchQueue(true)
                val initialSnap = events.poll(5, TimeUnit.SECONDS) as QueueSnapshot
                assertEquals(3, initialSnap.entries.size)
                val entryA = initialSnap.entries[0].entryId
                val entryB = initialSnap.entries[1].entryId
                val entryC = initialSnap.entries[2].entryId

                // Move C to after A -> order becomes A, C, B.
                phoneSession.editQueue(QueueEdit.Move("req-move", initialSnap.revision, entryC, entryA))
                val moveRes = events.poll(5, TimeUnit.SECONDS)
                val editResult = if (moveRes is QueueEditResult) moveRes else events.poll(5, TimeUnit.SECONDS) as QueueEditResult
                assertEquals(QueueEditResult.Status.OK, editResult.status)
                assertEquals(listOf("Track A", "Track C", "Track B"), host.snapshot.queueEntries.map { it.song.title })

                // 3. Concurrent laptop + phone edit: laptop removes entry B while phone tries to move B and remove C!
                host.dispatch(DesktopCommand.RemoveQueueEntry(entryB))
                host.awaitActor().get(5, TimeUnit.SECONDS)
                events.clear()

                phoneSession.editQueue(QueueEdit.Move("req-stale", initialSnap.revision, entryB, entryA))
                var staleRes: QueueEditResult? = null
                awaitCondition {
                    val next = events.poll()
                    if (next is QueueEditResult && next.requestId == "req-stale") staleRes = next
                    staleRes != null
                }
                assertEquals(QueueEditResult.Status.GONE, staleRes?.status)

                phoneSession.editQueue(QueueEdit.Remove("req-rem-c", initialSnap.revision, entryC))
                var remCRes: QueueEditResult? = null
                awaitCondition {
                    val next = events.poll()
                    if (next is QueueEditResult && next.requestId == "req-rem-c") remCRes = next
                    remCRes != null
                }
                assertEquals(QueueEditResult.Status.OK, remCRes?.status)
                assertEquals(listOf("Track A"), host.snapshot.queueEntries.map { it.song.title })

                // 4. Live stream / active blend tail refuses edits cleanly.
                val refused = applyDesktopQueueEdit(
                    HostSnapshot(
                        queueEntries = listOf(DesktopQueueEntry("e-live", trackA.copy(isLive = true))),
                        currentEntryId = "e-live",
                        currentTrack = trackA.copy(isLive = true),
                    ),
                    QueueEdit.Remove("req-live", 1L, "e-live"),
                ) { error("Must not dispatch on live stream") }
                assertEquals(QueueEditResult.Status.REFUSED, refused.status)

                val blendRefused = applyDesktopQueueEdit(
                    HostSnapshot(
                        queueEntries = listOf(DesktopQueueEntry("e1", trackA), DesktopQueueEntry("e2", trackB)),
                        currentEntryId = "e1",
                        secondaryEntryId = "e2",
                        currentTrack = trackA,
                    ),
                    QueueEdit.Remove("req-blend", 1L, "e2"),
                ) { error("Must not dispatch during blend tail") }
                assertEquals(QueueEditResult.Status.REFUSED, blendRefused.status)

                phoneSession.close()
                reader.join(3_000)
            } finally {
                controller.close()
            }
        }
        scheduler.shutdownNow()
    }

    @Test fun desktopPlayerVolumeDragSendsLiveAndFinalSetVolumeToTargetedPhone() {
        hosts.create(folder.newFolder("remote-vol-host")).use { host ->
            val initialDesktopVolume = host.snapshot.volume
            host.dispatch(DesktopCommand.WifiSync(WifiSyncAction.ConfirmFirewallAndEnable))
            host.dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing))
            awaitCondition(timeoutMs = 5_000L) {
                host.snapshot.wifiSync.boundPort != null &&
                    host.snapshot.wifiSync.boundAddresses.isNotEmpty() &&
                    host.snapshot.wifiSync.pairingCode != null
            }
            val bindHost = host.snapshot.wifiSync.boundAddresses.first()
            val port = assertNotNull(host.snapshot.wifiSync.boundPort)
            val code = assertNotNull(host.snapshot.wifiSync.pairingCode)

            val phoneId = SyncIdentity("phone-vol", "Pixel Vol")
            val key = PhoneSync.pair(openLoopbackLink(port, bindHost), phoneId, code)
            val receivedVolumes = LinkedBlockingQueue<Float>()
            val link = openLoopbackLink(port, bindHost)
            val (ch, _) = PhoneSync.connect(link, phoneId, key)
            val phoneSession = SyncSession(
                key.id,
                ch,
                link,
                store = null,
                handler = object : SyncPeerHandler {
                    override fun onRemote(command: RemoteCommand) {
                        if (command is RemoteCommand.SetVolume) receivedVolumes.put(command.volume)
                    }
                },
            )
            val reader = thread { phoneSession.run() }
            try {
                awaitCondition(timeoutMs = 5_000L) { phoneId.id in host.snapshot.wifiSync.connectedPhoneIds }
                // Phone reports negative/unknown initial volume; targeting & remote volume must still work.
                phoneSession.nowPlaying(
                    NowPlaying(
                        songId = "aaaaaaaaaaa",
                        title = "Phone Track",
                        artist = "Phone Artist",
                        artworkUrl = "",
                        positionMs = 15_000L,
                        durationMs = 180_000L,
                        playing = true,
                        sentAt = System.currentTimeMillis(),
                        volume = -1f,
                    ),
                )
                awaitCondition(timeoutMs = 5_000L) { host.snapshot.wifiSync.nowPlayingFor(phoneId.id) != null }

                host.dispatch(DesktopCommand.OpenRemotePlayer(phoneId.id))
                awaitCondition(timeoutMs = 5_000L) { host.snapshot.remoteTargetPeerId == phoneId.id }
                val playerState = fullPlayerState(host.snapshot, null)
                assertEquals("Pixel Vol", playerState.remoteName)
                assertEquals(-1f, playerState.volume)

                // Simulate a rapid continuous drag: leading edge sends immediately, trailing edge delivers final value.
                host.dispatch(DesktopCommand.SetVolume(0.25f))
                val first = assertNotNull(receivedVolumes.poll(2, TimeUnit.SECONDS), "leading SetVolume must send immediately")
                assertEquals(0.25f, first, 0.001f)

                host.dispatch(DesktopCommand.SetVolume(0.45f))
                host.dispatch(DesktopCommand.SetVolume(0.65f))
                host.dispatch(DesktopCommand.SetVolume(0.85f))
                val collected = mutableListOf<Float>()
                awaitCondition(timeoutMs = 3_000L) {
                    receivedVolumes.drainTo(collected)
                    collected.any { kotlin.math.abs(it - 0.85f) < 0.001f }
                }
                assertEquals(0.85f, collected.last(), 0.001f)
                assertEquals(initialDesktopVolume, host.snapshot.volume, 0.001f)
            } finally {
                phoneSession.close()
                reader.join(3_000)
            }
        }
    }

    @Test fun fullPlayerShowsPhoneVolumeRowWhenPhoneVolumeIsUnreported() = withOffscreenUi { ui ->
        val state = FullPlayerState(
            track = song("aaaaaaaaaaa", "Remote Song"),
            playing = true,
            buffering = false,
            volume = -1f,
            shuffle = false,
            repeatMode = RepeatMode.Off,
            sing = false,
            saved = false,
            visualizerShown = false,
            sleepText = null,
            outputName = "Pixel Vol",
            lyricLine = null,
            remoteName = "Pixel Vol",
        )
        val pos = androidx.compose.runtime.mutableStateOf(12_000L)
        val scene = ImageComposeScene(600, 900, Density(1f), ui) {
            RiffTheme(true) {
                FullPlayerRedesignControlsColumn(
                    state = state,
                    position = pos,
                    dispatch = {},
                    onSeek = {},
                    onTogglePlay = {},
                    onNext = {},
                    onPrevious = {},
                    onToggleShuffle = {},
                    onToggleRepeat = {},
                    onVolume = {},
                    onLike = {},
                    onLyrics = {},
                    onQueue = {},
                    onMore = {},
                    onClose = {},
                    settled = true,
                    compact = false,
                )
            }
        }
        try {
            repeat(3) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            val text = scene.renderedText().joinToString("\n")
            assertTrue(text.contains("Phone volume"), "Expected Phone volume row even when state.volume == -1f, got:\n$text")
        } finally {
            scene.close()
        }
    }

    @Test fun projectLyricsToPhoneFlipsSwitchStateAndClearsOnStopOrDisconnect() {
        hosts.create(folder.newFolder("project-lyrics-host")).use { host ->
            host.dispatch(DesktopCommand.PlayCollection(listOf(song("aaaaaaaaaaa", "Desktop Song")), 0))
            host.awaitActor().get(5, TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.WifiSync(WifiSyncAction.ConfirmFirewallAndEnable))
            host.dispatch(DesktopCommand.WifiSync(WifiSyncAction.OpenPairing))
            awaitCondition(timeoutMs = 5_000L) {
                host.snapshot.wifiSync.boundPort != null &&
                    host.snapshot.wifiSync.boundAddresses.isNotEmpty() &&
                    host.snapshot.wifiSync.pairingCode != null
            }
            val bindHost = host.snapshot.wifiSync.boundAddresses.first()
            val port = assertNotNull(host.snapshot.wifiSync.boundPort)
            val code = assertNotNull(host.snapshot.wifiSync.pairingCode)

            val phoneId = SyncIdentity("phone-lyr", "Pixel Lyrics")
            val key = PhoneSync.pair(openLoopbackLink(port, bindHost), phoneId, code)
            val receivedCommands = LinkedBlockingQueue<RemoteCommand>()
            val link = openLoopbackLink(port, bindHost)
            val (ch, _) = PhoneSync.connect(link, phoneId, key)
            val phoneSession = SyncSession(
                key.id,
                ch,
                link,
                store = null,
                handler = object : SyncPeerHandler {
                    override fun onRemote(command: RemoteCommand) {
                        receivedCommands.put(command)
                    }
                },
            )
            val reader = thread { phoneSession.run() }
            try {
                awaitCondition(timeoutMs = 5_000L) { phoneId.id in host.snapshot.wifiSync.connectedPhoneIds }
                assertEquals(null, host.snapshot.projectingLyricsToPeerId)

                host.dispatch(DesktopCommand.WifiSync(WifiSyncAction.ProjectLyricsToPhone(phoneId.id)))
                val cmd = assertNotNull(receivedCommands.poll(3, TimeUnit.SECONDS))
                assertEquals(RemoteCommand.ProjectLyrics, cmd)
                awaitCondition(timeoutMs = 5_000L) { host.snapshot.projectingLyricsToPeerId == phoneId.id }

                host.dispatch(DesktopCommand.WifiSync(WifiSyncAction.StopProjectingLyricsToPhone(phoneId.id)))
                awaitCondition(timeoutMs = 5_000L) { host.snapshot.projectingLyricsToPeerId == null }

                // Re-enable and confirm phone disconnect clears the switch state automatically.
                host.dispatch(DesktopCommand.WifiSync(WifiSyncAction.ProjectLyricsToPhone(phoneId.id)))
                awaitCondition(timeoutMs = 5_000L) { host.snapshot.projectingLyricsToPeerId == phoneId.id }
                phoneSession.close()
                reader.join(3_000)
                awaitCondition(timeoutMs = 5_000L) { host.snapshot.projectingLyricsToPeerId == null }
            } finally {
                phoneSession.close()
                reader.join(3_000)
            }
        }
    }
}
