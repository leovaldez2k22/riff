package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.screenGain
import com.musicglass.personal.string
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class WatchRoot { Home, Shorts, Subs, You, Search }

/** A page over one of the tabs. */
internal sealed interface WatchRoute {
    data class Channel(val id: String, val name: String) : WatchRoute
    data class Playlist(val id: String, val title: String) : WatchRoute
    data object History : WatchRoute
    data object Settings : WatchRoute
    data object Playlists : WatchRoute
}
private const val PART = "\u0001"
private fun WatchRoute.saved() = when (this) { is WatchRoute.Channel -> "c$PART$id$PART$name"; is WatchRoute.Playlist -> "p$PART$id$PART$title"; WatchRoute.History -> "h"; WatchRoute.Settings -> "s"; WatchRoute.Playlists -> "l" }
private fun routeOf(saved: String): WatchRoute? = saved.split(PART).let { p -> when { p[0] == "h" -> WatchRoute.History; p[0] == "s" -> WatchRoute.Settings; p[0] == "l" -> WatchRoute.Playlists; p.size < 3 -> null; p[0] == "c" -> WatchRoute.Channel(p[1], p[2]); p[0] == "p" -> WatchRoute.Playlist(p[1], p[2]); else -> null } }

/** Where the user is in Watch: the tab, and the pages opened over each tab. */
@Stable internal class WatchNav(root: WatchRoot = WatchRoot.Home, stacks: Map<WatchRoot, List<WatchRoute>> = emptyMap()) {
    var root by mutableStateOf(root); private set
    private var stacks by mutableStateOf(stacks)
    val stack: List<WatchRoute> get() = stacks[root].orEmpty()
    val route: WatchRoute? get() = stack.lastOrNull()
    /** Rises when the tab that is open is tapped again at its root: its list goes to the top, and from there it loads anew. */
    var again by mutableStateOf(0); private set
    fun choose(to: WatchRoot) { if (to != root) root = to else if (stack.isNotEmpty()) stacks = stacks - to else again++ }
    fun open(route: WatchRoute) { if (this.route != route) stacks = stacks + (root to (stack + route).takeLast(DEEPEST)) }
    val canGoBack get() = stack.isNotEmpty() || root != WatchRoot.Home
    fun back() { if (stack.isNotEmpty()) stacks = stacks + (root to stack.dropLast(1)) else root = WatchRoot.Home }

    companion object {
        private const val DEEPEST = 20
        val Saver = listSaver<WatchNav, String>(save = { nav -> listOf(nav.root.name) + nav.stacks.flatMap { (root, routes) -> routes.map { root.name + PART + it.saved() } } },
            restore = { list -> WatchNav(WatchRoot.valueOf(list[0]), list.drop(1).mapNotNull { line -> routeOf(line.substringAfter(PART))?.let { WatchRoot.valueOf(line.substringBefore(PART)) to it } }.groupBy({ it.first }, { it.second })) })
    }
}

/** What Watch holds for one account while it is open: its lists, what plays, and what the phone keeps. */
@Stable internal class WatchModel(private val context: Context, val provider: YouTubeMusicProvider, val playback: PlaybackGateway, val store: WatchStore,
    private val scope: CoroutineScope, internal val extras: WatchExtras = WatchExtras.shared, val notice: (String) -> Unit) {
    val catalog = WatchCatalog(provider.sessionManager)
    val signedIn = provider.signedIn
    val owner: String = provider.storageScopeKey()
    val choices = WatchChoices(context)
    private val feeds = HashMap<String, WatchFeed>()
    fun feed(key: String, load: suspend (String?) -> Result<WatchPage>): WatchFeed = feeds.getOrPut(key) { WatchFeed(scope, load) }

    /** The video opened last; it stays while it is shrunk to the bar. */
    var video by mutableStateOf<WatchVideo?>(null); private set
    var open by mutableStateOf(false)
    var full by mutableStateOf(false)
    var starting by mutableStateOf(false); private set
    /** Why the video did not start; the play button tries again. */
    var failed by mutableStateOf(false); private set
    private var job: Job? = null

    /** What comes after the video: the rest of the list it was opened from, and what YouTube suggests. */
    private var line = emptyList<WatchVideo>(); var suggested by mutableStateOf<List<WatchVideo>>(emptyList())
    fun playLine(videos: List<WatchVideo>, first: WatchVideo) { play(first); line = videos }
    /** The video is over. True when another begins. */
    fun goOn(): Boolean {
        val now = video ?: return false; val rest = line; val at = rest.indexOfFirst { it.id == now.id }
        val after = rest.getOrNull(at + 1)?.takeIf { at >= 0 && choices.on(WatchSwitch.ListsGoOn) }
        val next = after ?: suggested.firstOrNull { !it.live && !it.upcoming && it.id != now.id }?.takeIf { choices.on(WatchSwitch.Autoplay) } ?: return false
        val shown = open; play(next); open = shown; if (after != null) line = rest
        return true
    }

    fun play(asked: WatchVideo, startMs: Long = 0L) {
        // The same one again, after it could not be played for instance, keeps its name too.
        open = true; val chosen = video?.takeIf { it.id == asked.id } ?: asked
        // The one that plays goes on, and keeps what is known of it: a link names no title. A time asked for is still gone to.
        if (video?.id == chosen.id && playback.state.mediaId == "yt:${chosen.id}") { if (startMs > 0) playback.seekTo(startMs); playback.resume(); return }
        if (chosen.upcoming) { open = video != null; notice(string(R.string.watch_not_started)); return }
        line = emptyList(); suggested = emptyList(); video = chosen; starting = true; failed = false; playback.pause(); job?.cancel()
        PlaybackModes.watch = true
        job = scope.launch {
            val from = if (chosen.live) 0L else if (startMs > 0) startMs else withContext(Dispatchers.IO) { runCatching { store.place(owner, chosen.id) }.getOrDefault(0L) }
            val stream = provider.resolve(chosen.id, chosen.live, video = true)
            if (video?.id != chosen.id) return@launch
            starting = false
            stream.fold({ playback.playProvider(watchTrack(chosen), it, from) }, { failed = true })
        }
    }
    /** A Short plays round until another takes its place, and takes the place of a shrunk video. */
    fun playShort(short: WatchShort) {
        if (playback.state.mediaId == "yt:${short.id}" && shortId == short.id) { playback.resume(); return }
        shortId = short.id; video = null; open = false; failed = false; screenGain.value = 1f; job?.cancel(); playback.pause(); PlaybackModes.watch = true
        job = scope.launch {
            val stream = provider.resolve(short.id, false, video = true)
            if (shortId != short.id) return@launch
            stream.fold({ playback.playProvider(watchTrack(short.asVideo()), it, 0L)
                if (!choices.on(WatchSwitch.ShortsGoOn) && playback.state.repeat == Player.REPEAT_MODE_OFF) { rounds = true; playback.cycleRepeat() } }, { notice(it.message ?: string(R.string.watch_could_not_play)) })
        }
    }
    private var shortId: String? = null; private var rounds = false
    /** A Short's name comes with its page, often after it began. */
    fun named(details: WatchDetails) = store.learn(details.video)
    fun leaveShorts() {
        if (shortId == null) return
        if (video == null) { job?.cancel(); playback.pause(); if (playback.state.watch) playback.clearProviderPlayback() }
        shortId = null; if (rounds) { rounds = false; repeat(2) { playback.cycleRepeat() } }
    }

    /** A video that already plays when Watch comes back, for instance after the app was closed, is in the bar again. */
    fun adopt() { val state = playback.state; val id = state.mediaId.removePrefix("yt:")
        if (state.watch && video == null && shortId == null && isVideoId(id)) video = WatchVideo(id, state.title, state.artist, live = state.live) }

    /** The rest of what is known about the video once its page has come. */
    fun learned(details: WatchDetails) { store.learn(details.video); if (video?.id == details.video.id) video = details.video.copy(live = video?.live == true || details.video.live, seconds = maxOf(details.video.seconds, video?.seconds ?: 0)) }
    fun close() { job?.cancel(); starting = false; failed = false; screenGain.value = 1f; playback.pause(); if (playback.state.watch) playback.clearProviderPlayback(); video = null; open = false; full = false }

    /** The marked parts of the video, and how many disliked it: both an outside guess, both there only when they answer. */
    var skipper by mutableStateOf<WatchSkipper?>(null); private set
    var dislikes by mutableStateOf<Long?>(null); private set
    suspend fun askAround(chosen: WatchVideo) = coroutineScope {
        skipper = null; dislikes = null
        if (chosen.live) return@coroutineScope
        if (choices.on(WatchSwitch.Dislikes)) launch { dislikes = extras.dislikes(chosen.id) }
        if (choices.on(WatchSwitch.Parts)) launch { extras.parts(chosen.id).takeIf { it.isNotEmpty() }?.let { found -> skipper = WatchSkipper(found.filter { it.kind == PartKind.Best || it.endMs - it.startMs >= choices.pick(WatchPick.ShortParts) * 1000L }, brief = choices.on(WatchSwitch.PartsBrief), told = choices.on(WatchSwitch.PartsTold)) { choices.way(it) } } }
        Unit
    }

    fun change(what: WatchStore.() -> Unit) { scope.launch(Dispatchers.IO) { runCatching { store.what() } } }

    // ---- Home for someone signed out

    /** Rises when the topics change, so Home is made again. */
    var topicsChosen by mutableStateOf(chosenTopics(context)); private set
    fun chooseTopics(topics: Set<WatchSubject>) { saveTopics(context, topics); topicsChosen = topics; pages.clear(); feeds.keys.removeAll { it.startsWith("home") } }
    private val pages = HashMap<WatchSubject, String?>()

    fun home(): WatchFeed = feed("home") { token -> if (signedIn) catalog.list(WatchList.Home, token) else made(token != null) }
    /** Signed out: the newest of the channels followed, and a page of each chosen subject, one of each in turn. */
    private suspend fun made(more: Boolean): Result<WatchPage> = coroutineScope {
        val followed = if (more) emptyList() else withContext(Dispatchers.IO) { runCatching { store.followed(owner) }.getOrDefault(emptyList()) }.takeLast(FOLLOWED_ASKED)
        val asked = topicsChosen.filter { !more || pages[it] != null }
        val channels = followed.map { channel -> async { catalog.channel(channel.id).map { it.page.videos.take(EACH_CHANNEL) } } }
        val subjects = asked.map { subject -> async { catalog.search(subject.words, WatchFilter.Videos, pages[subject].takeIf { more }).map { pages[subject] = it.page.next; it.page.videos } } }
        val answers = (channels + subjects).awaitAll()
        if (answers.isNotEmpty() && answers.all { it.isFailure }) Result.failure(answers.first().exceptionOrNull()!!)
        else Result.success(WatchPage(listOf(WatchShelf("", interleaved(answers.map { it.getOrDefault(emptyList()) }))), "more".takeIf { pages.values.any { it != null } }))
    }
    private companion object { const val FOLLOWED_ASKED = 8; const val EACH_CHANNEL = 5 }
}

internal fun watchTrack(video: WatchVideo) = ProviderTrack(video.id, video.title, video.channel, watchPicture(video.id, large = false), video.channelId, isLive = video.live, isMusic = false,
    durationMs = (video.seconds * 1000L).takeIf { it > 0 }, watch = true)

/** What someone signed out can start from; [words] are what YouTube is asked for. */
internal enum class WatchSubject(val label: Int, val words: String) {
    Travel(R.string.watch_topic_travel, "travel documentary"), Science(R.string.watch_topic_science, "science explained"), Gaming(R.string.watch_topic_gaming, "gaming"),
    Cooking(R.string.watch_topic_cooking, "cooking recipe"), Technology(R.string.watch_topic_technology, "technology review"), Nature(R.string.watch_topic_nature, "nature wildlife"),
    Space(R.string.watch_topic_space, "space astronomy"), History(R.string.watch_topic_history, "history documentary"), Sport(R.string.watch_topic_sport, "sport highlights"),
    Comedy(R.string.watch_topic_comedy, "comedy sketch"), Film(R.string.watch_topic_film, "film making"), Art(R.string.watch_topic_art, "painting drawing art"),
    Cars(R.string.watch_topic_cars, "cars review"), Animals(R.string.watch_topic_animals, "animals"), Making(R.string.watch_topic_making, "diy build"), News(R.string.watch_topic_news, "world news")
}
internal const val LEAST_TOPICS = 3
private fun prefs(context: Context) = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
internal fun chosenTopics(context: Context): Set<WatchSubject> = prefs(context).getStringSet("topics", null).orEmpty().let { names -> WatchSubject.entries.filterTo(LinkedHashSet()) { it.name in names } }
private fun saveTopics(context: Context, topics: Set<WatchSubject>) = prefs(context).edit().putStringSet("topics", topics.mapTo(HashSet()) { it.name }).apply()
