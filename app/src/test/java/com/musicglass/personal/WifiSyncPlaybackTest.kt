package com.musicglass.personal

import androidx.media3.common.Player
import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.HandoffState
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SyncSong
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Wi-Fi sync Phases 3 and 4 on the phone: handoff both ways and what each remote command does to the player. */
@RunWith(RobolectricTestRunner::class)
class WifiSyncPlaybackTest {
    private var state = PlaybackUiState()
    private val calls = mutableListOf<String>()
    private val gateway = Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { _, method, args ->
        when (method.name) {
            "getState" -> state
            "playHandoff" -> { @Suppress("UNCHECKED_CAST") val t = args[0] as List<ProviderTrack>
                calls += "handoff ${t.joinToString(",") { it.videoId }} at=${args[1]} pos=${args[3]} shuffle=${args[4]} repeat=${args[5]} title=${(t[args[1] as Int]).title}"; null }
            "playCollection" -> { @Suppress("UNCHECKED_CAST") val t = args[0] as List<ProviderTrack>; calls += "play ${t.joinToString(",") { it.videoId }}"; null }
            "seekTo" -> { calls += "seek ${args[0]}"; null }
            "setSleepTimer" -> { calls += "sleep ${args[0]}"; null }
            "pause", "resume", "next", "previous", "toggleShuffle", "cycleRepeat" -> { calls += method.name; null }
            "hashCode" -> 0; "equals" -> false; "toString" -> "gateway"
            else -> null
        }
    } as PlaybackGateway
    private val notices = mutableListOf<String>(); private val backgrounds = mutableListOf<String>(); private val sleeps = mutableListOf<Long>()
    private val handler = PhoneSyncHandler({ gateway }, { it() }, { "Desk" }, notices::add, onBackground = backgrounds::add,
        onSleepTimer = sleeps::add, clock = { 1_000_000L }, onRequestHandoff = { calls += "handoff requested" },
        onSetVolume = { calls += "volume $it" }, onProjectLyrics = { calls += "project lyrics" })

    private fun song(n: Int) = SyncSong("song0000${n}aa".take(11), "Song $n", "Artist $n", "https://img/$n", 200_000L)
    private fun entry(id: String, title: String = id) = QueueEntry(id, title, "Artist", null, durationMs = 180_000)

    @Test fun `a handoff plays the laptop's queue from its song and place, then says so`() {
        val queue = listOf(song(1), song(2), song(3))
        assertTrue(handler.onHandoff(HandoffState(queue, 1, 61_500, shuffle = true, repeat = HandoffState.REPEAT_ONE)))
        assertEquals(listOf("handoff ${queue.joinToString(",") { it.id }} at=1 pos=61500 shuffle=true repeat=${Player.REPEAT_MODE_ONE} title=Song 2"), calls)
        assertEquals(listOf("Continued from Desk"), notices)
        // A queue whose song cannot be played here is refused, and the laptop keeps playing.
        assertFalse(handler.onHandoff(HandoffState(listOf(SyncSong("not-an-id", "x", "y")), 0, 0)))
        handler.onHandedOff()
        assertEquals("pause", calls.last()); assertEquals("Playing on Desk", notices.last())
    }

    @Test fun `this phone's queue travels without its own files or live streams`() {
        state = PlaybackUiState(index = 2, positionMs = 42_000, shuffle = false, repeat = Player.REPEAT_MODE_ALL, mediaId = "yt:fxsong00003",
            queue = listOf(entry("yt:fxsong00001"), entry("local:12"), entry("yt:fxsong00003", "Third"), entry("yt:fxsong00004")))
        val out = handoffFrom(state, "acc")!!
        assertEquals(listOf("fxsong00001", "fxsong00003", "fxsong00004"), out.queue.map { it.id })
        assertEquals(1, out.index); assertEquals("Third", out.song.title); assertEquals(42_000, out.positionMs)
        assertEquals(HandoffState.REPEAT_ALL, out.repeat); assertEquals(180_000, out.song.durationMs)
        assertNull(handoffFrom(state.copy(index = 1), "acc"))
        assertNull(handoffFrom(state.copy(live = true), "acc"))
        val now = nowPlayingFrom(state.copy(title = "Third", playing = true, durationMs = 200_000), 5_000)!!
        assertEquals(NowPlaying("fxsong00003", "Third", "", "", 42_000, 200_000, true, 5_000, repeat = HandoffState.REPEAT_ALL), now)
        assertNull(nowPlayingFrom(state.copy(mediaId = "local:12"), 0))
    }

    @Test fun `remote commands drive the player, and independent playback on the other device does not pause here`() {
        state = PlaybackUiState(playing = true)
        listOf(RemoteCommand.Play, RemoteCommand.Pause, RemoteCommand.Next, RemoteCommand.Previous, RemoteCommand.Seek(9_000)).forEach(handler::onRemote)
        assertEquals(listOf("resume", "pause", "next", "previous", "seek 9000"), calls)
        calls.clear()
        handler.onRemote(RemoteCommand.PlayOn(listOf(song(5), SyncSong("bad", "x", "y"))))
        assertEquals(listOf("play ${song(5).id}"), calls)
        calls.clear()
        handler.onOtherPlaying()
        assertTrue("independent playback on the other device must not pause this phone", calls.isEmpty())
    }

    @Test fun playerOutputControlsReachThePhone() {
        listOf(RemoteCommand.SetVolume(0.4f), RemoteCommand.ToggleShuffle, RemoteCommand.CycleRepeat,
            RemoteCommand.RequestHandoff, RemoteCommand.ProjectLyrics).forEach(handler::onRemote)
        assertEquals(listOf("volume 0.4", "toggleShuffle", "cycleRepeat", "handoff requested", "project lyrics"), calls)
    }

    @Test fun `the shared sleep timer, a call, and the background copied once`() {
        handler.onRemote(RemoteCommand.SleepTimer(1_000_000L + 30 * 60_000L - 10_000L))
        handler.onRemote(RemoteCommand.SleepTimer(0))
        handler.onRemote(RemoteCommand.SleepTimer(500_000L)) // already over: not set
        assertEquals(listOf("sleep 30", "sleep 0"), calls)
        assertEquals(3, sleeps.size)
        calls.clear(); state = PlaybackUiState(playing = true)
        handler.onRemote(RemoteCommand.CallStarted(resumeAfter = true)); state = PlaybackUiState(playing = false)
        handler.onRemote(RemoteCommand.CallEnded)
        assertEquals(listOf("pause", "resume"), calls)
        calls.clear()
        handler.onRemote(RemoteCommand.CallEnded)
        assertTrue("resumes only after a call it paused for", calls.isEmpty())
        handler.onSettingsCopied(mapOf(CopiedSettings.BACKGROUND to "lagoon", CopiedSettings.EQUALIZER to "{}"))
        assertEquals(listOf("lagoon"), backgrounds)
        handler.onNowPlaying(NowPlaying("fxsong00009", "There", "Them", "", 0, 1, true, 0))
        assertEquals("There", handler.laptopPlaying?.title)
        handler.onClosed(null); assertNull(handler.laptopPlaying)
    }

    @Test fun `reconnect falls back to mDNS when saved laptop IP changes`() = kotlinx.coroutines.runBlocking {
        val laptop = PairedLaptop("lap-1", "Desk", "192.168.1.10", 48231, 0L, 0L, 0L)
        val attempts = mutableListOf<Pair<String?, Int?>>()
        var discovered = 0
        val ok = connectWithMdnsFallback(
            laptop = laptop,
            onWifi = true,
            tryConnect = { host, port ->
                attempts += host to port
                host == "10.0.0.42" && port == 48232
            },
            discover = {
                discovered++
                FoundLaptop("Riff-Desk", "lap-1", "Desk", "10.0.0.42", 48232)
            },
        )
        assertTrue(ok)
        assertEquals(1, discovered)
        assertEquals(listOf(null to null, "10.0.0.42" to 48232), attempts)
        // Does not run mDNS when saved address succeeds.
        discovered = 0
        assertTrue(connectWithMdnsFallback(laptop, onWifi = true, tryConnect = { _, _ -> true }, discover = { discovered++; null }))
        assertEquals(0, discovered)
        // Does not run mDNS when off Wi-Fi.
        assertFalse(connectWithMdnsFallback(laptop, onWifi = false, tryConnect = { _, _ -> false }, discover = { discovered++; null }))
        assertEquals(0, discovered)
    }
}
