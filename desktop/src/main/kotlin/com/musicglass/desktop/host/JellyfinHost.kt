package com.musicglass.desktop

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The user's own servers as the pages see them. Nothing is read from disk or asked of a server until a page or a song needs it. */
internal class JellyfinHost(profile: File, private val scope: CoroutineScope) {
    private val folder = JellyfinServers.folder(profile)
    private val kept = lazy { JellyfinServers(folder) }
    val servers: JellyfinServers get() = kept.value
    private val mutable = MutableStateFlow<JellyfinState?>(null)
    /** Null until the first page that shows it has had it read ([open]). */
    val state: StateFlow<JellyfinState?> = mutable
    private val opened = java.util.concurrent.atomic.AtomicBoolean()
    fun open() { if (!opened.getAndSet(true)) scope.launch(Dispatchers.IO) { servers.state.collect { mutable.value = it } } }

    /** Asks the network at home for servers; tests replace it, so they never do. */
    internal var nearby: () -> List<JellyfinServer> = { jellyfinNearby() }
    /** Whether [url] is a cover on a server signed in to. */
    fun owns(url: String) = "/Items/" in url && servers.owns(url)
    fun mixed() = !File(folder, "servers.json").exists() || servers.state.value.mixed
    /** Asks the server in use; [JellyfinException] says what went wrong. */
    suspend fun <T> ask(what: JellyfinMusic.() -> T): T = withContext(Dispatchers.IO) { runInterruptible {
        JellyfinMusic(servers.api(), servers.state.value.active ?: throw JellyfinException(JellyfinTrouble.SignedOut)).what()
    } }
    /** The server a song is on, which need not be the one in use. */
    fun music(id: JellyfinId): JellyfinMusic? = servers.state.value.all.firstOrNull { it.key == id.server && it.token != null }?.let { JellyfinMusic(servers.api(), it) }
    /** Here the sign-in goes at once, also when the window closes; the server is told after that, if it answers. */
    suspend fun signOut(account: JellyfinAccount) = withContext(NonCancellable + Dispatchers.IO) {
        servers.remove(account.key)
        account.token?.let { token -> try { servers.api().signOut(account.server.url, token) } catch (_: JellyfinException) { } }
    }

    /** While a server's song is the one playing: its place goes to that server. [place] gives where it is, and whether it runs. */
    fun report(current: Flow<String?>, wanted: () -> Boolean, place: () -> Pair<Long, Boolean>) = scope.launch(Dispatchers.IO) {
        val report = JellyfinReport { id, what, at, paused -> if (wanted()) try { music(id)?.tell(what.path, JellyfinReport.said(id.item, at, paused)) } catch (_: JellyfinException) { } }
        current.map { it?.takeIf { id -> JellyfinId.of(id) != null } }.distinctUntilChanged().collectLatest { id ->
            do { val (at, playing) = place(); report.tick(id, at, playing, System.nanoTime() / 1_000_000); delay(REPORT_LOOK_MS) } while (id != null)
        }
    }
    private companion object { const val REPORT_LOOK_MS = 2_000L }
}

/** What a server is told of a song: that it began, how far it is, and where it was left. */
internal class JellyfinReport(private val send: (JellyfinId, What, placeMs: Long, paused: Boolean) -> Unit) {
    enum class What(val path: String) { Began("/Sessions/Playing"), Goes("/Sessions/Playing/Progress"), Over("/Sessions/Playing/Stopped") }
    private var id: JellyfinId? = null; private var began = false; private var place = 0L; private var paused = false; private var told = 0L
    /** Every few seconds: what plays now. [now] is any steady clock. A song that only waits was not begun. */
    fun tick(song: String?, placeMs: Long, playing: Boolean, now: Long) {
        val to = song?.let(JellyfinId::of)
        if (to != id) { val left = id; val was = began; id = to; began = false; if (left != null && was) send(left, What.Over, place, true) }
        if (to == null) return
        if (!began) { if (playing) { began = true; place = placeMs; paused = false; told = now; send(to, What.Began, placeMs, false) }; return }
        place = placeMs
        if (paused == playing || playing && now - told >= EVERY_MS) { paused = !playing; told = now; send(to, What.Goes, placeMs, paused) }
    }
    companion object {
        const val EVERY_MS = 10_000L
        fun said(item: String, placeMs: Long, paused: Boolean): JsonObject = buildJsonObject { put("ItemId", item); put("PositionTicks", placeMs.coerceAtLeast(0) * JellyfinMusic.TICKS_A_MS); put("IsPaused", paused); put("CanSeek", true); put("PlayMethod", "DirectPlay") }
    }
}

/** A server's song has its lyrics from that server first, and from the usual sources when it has none. */
internal class ServerLyricsLookup(private val others: LyricsLookup, private val own: (SongItem) -> LyricsDocument?) : LyricsLookup, AutoCloseable {
    private suspend fun kept(song: SongItem): LyricsLoadState? = if (!song.onJellyfin) null else runInterruptible(Dispatchers.IO) { try { own(song) } catch (_: JellyfinException) { null } }?.let { LyricsLoadState.Loaded(it) }
    override suspend fun load(song: SongItem, repository: SyncedLyricsRepository, force: Boolean) = kept(song) ?: others.load(song, repository, force)
    override fun choose(song: SongItem, repository: SyncedLyricsRepository, source: String) = others.choose(song, repository, source)
    override fun observe(song: SongItem, repository: SyncedLyricsRepository, force: Boolean): Flow<LyricsLoadState> = if (!song.onJellyfin) others.observe(song, repository, force)
        else flow { val found = kept(song); if (found != null) emit(found) else emitAll(others.observe(song, repository, force)) }
    override fun close() { (others as? AutoCloseable)?.close() }
}

/** True, with a word about it, when [songs] may not join the queue because the user keeps their server's songs apart. */
internal fun HostContext.keptApart(songs: List<SongItem>): Boolean {
    if (songs.isEmpty() || snapshot.queueEntries.isEmpty()) return false
    val kinds = (snapshot.queueEntries.map { it.song.onJellyfin } + songs.map { it.onJellyfin }).distinct()
    if (kinds.size < 2 || jellyfin.mixed()) return false
    mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = "Your server's songs keep their own queue. The Jellyfin page can change that")
    return true
}
