package com.musicglass.personal.watch

import com.musicglass.personal.PictureStill
import com.musicglass.personal.ShortVideoWarm
import com.musicglass.personal.SoundTracks
import com.musicglass.personal.FullScreenLock
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.Deferred
import com.musicglass.personal.PictureSizes
import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.Player
import com.musicglass.personal.MeteredNetwork
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.PlaybackStatus
import com.musicglass.personal.ProviderStream
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.VideoQuality
import com.musicglass.personal.jellyfin.GroupPlayer
import com.musicglass.personal.jellyfin.JellyfinAccounts
import com.musicglass.personal.jellyfin.JellyfinId
import com.musicglass.personal.jellyfin.JellyfinTogether
import com.musicglass.personal.jellyfin.JellyfinVideos
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.mediaOnBluetooth
import com.musicglass.personal.ownServer
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.screenGain
import com.musicglass.personal.string
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import android.os.SystemClock

internal enum class WatchRoot { Home, Shorts, Subs, You, Search }

/** A page over one of the tabs. */
internal sealed interface WatchRoute {
    /** [tab]: the one it opens on, by YouTube's name for it; empty for the first. */
    data class Channel(val id: String, val name: String, val tab: String = "") : WatchRoute
    /** [start]: the video a mix begins with ([MixStart.saved]). */
    data class Playlist(val id: String, val title: String, val start: String = "") : WatchRoute
    data object History : WatchRoute
    /** The settings, or one page of them; [found] is the setting a search came for. */
    data class Settings(val group: WatchGroup? = null, val found: String = "") : WatchRoute
    data object Playlists : WatchRoute
    /** Everyone who is followed. */
    data object Channels : WatchRoute
    /** Shorts, beginning with the one that was tapped. */
    data class Short(val id: String, val title: String) : WatchRoute
    /** The films and series of the user's own server, or one of them; [kind] is empty for the first page. */
    data class Server(val kind: String = "", val id: String = "", val title: String = "") : WatchRoute
    /** One of the smaller pages; what [id] names depends on which. */
    data class More(val page: WatchPageKind, val id: String = "", val title: String = "") : WatchRoute
}
private const val PART = "\u0001"
private fun WatchRoute.saved() = when (this) { is WatchRoute.Channel -> "c$PART$id$PART$name$PART$tab"; WatchRoute.Channels -> "a"; is WatchRoute.Playlist -> "p$PART$id$PART$title$PART$start"; WatchRoute.History -> "h"; is WatchRoute.Settings -> "s$PART${group?.name.orEmpty()}"; WatchRoute.Playlists -> "l"; is WatchRoute.Short -> "v$PART$id$PART$title"; is WatchRoute.Server -> "o$PART$kind$PART$id$PART$title"; is WatchRoute.More -> "m$PART${page.name}$PART$id$PART$title" }
private fun routeOf(saved: String): WatchRoute? = saved.split(PART).let { p -> when { p[0] == "h" -> WatchRoute.History; p[0] == "s" -> WatchRoute.Settings(WatchGroup.entries.firstOrNull { it.name == p.getOrNull(1) }); p[0] == "l" -> WatchRoute.Playlists; p[0] == "a" -> WatchRoute.Channels; p[0] == "v" && p.size > 2 -> WatchRoute.Short(p[1], p[2]); p.size < 3 -> null; p[0] == "c" -> WatchRoute.Channel(p[1], p[2], p.getOrNull(3).orEmpty()); p[0] == "p" -> WatchRoute.Playlist(p[1], p[2], p.getOrNull(3).orEmpty()); p[0] == "o" && p.size > 3 -> WatchRoute.Server(p[1], p[2], p[3]); p[0] == "m" && p.size > 3 -> WatchPageKind.entries.firstOrNull { it.name == p[1] }?.let { WatchRoute.More(it, p[2], p[3]) }; else -> null } }

/** What lies over the pages of Watch. */
internal interface WatchOver {
    /** A page is opened: all of it goes. The video that was open, which goes on in the bar; null when none was. */
    fun leaves(): String?
    /** The page is left again that was opened from the video [id]. */
    fun returns(id: String)
}
/** Where the user is in Watch: the tab, and the pages opened over each tab. */
@Stable internal class WatchNav(root: WatchRoot = WatchRoot.Home, stacks: Map<WatchRoot, List<WatchRoute>> = emptyMap()) {
    var root by mutableStateOf(root); private set
    private var stacks by mutableStateOf(stacks)
    val stack: List<WatchRoute> get() = stacks[root].orEmpty()
    val route: WatchRoute? get() = stack.lastOrNull()
    val onShorts: Boolean get() = route is WatchRoute.Short || route == null && root == WatchRoot.Shorts
    fun openShort(short: WatchShort) = open(WatchRoute.Short(short.id, short.title))
    /** Rises when the tab that is open is tapped again at its root: its list goes to the top, and from there it loads anew. */
    var again by mutableStateOf(0); private set
    /** What lies over the pages: a video that is open, pictures, comments. It goes out of the way of every page that is opened, whatever led there. */
    var over: WatchOver? = null
    /** The pages that were opened from an open video, by the tab and how deep they lie, with that video. */
    private val left = HashMap<Pair<WatchRoot, Int>, String>()
    fun choose(to: WatchRoot) { if (to != root) root = to else if (stack.isNotEmpty()) { stacks = stacks - to; left.keys.removeAll { it.first == to } } else again++ }
    fun open(route: WatchRoute) { val video = over?.leaves(); if (this.route == route) return
        stacks = stacks + (root to (stack + route).takeLast(DEEPEST)); val here = root to stack.size
        // Shorts take the player, so there is no video to come back to.
        if (video != null && route !is WatchRoute.Short) left[here] = video else left.remove(here) }
    /** Words that are to be searched for as soon as the search page shows; it takes them from here. */
    var seeks by mutableStateOf<String?>(null)
    fun seek(words: String) { seeks = words; stacks = stacks - WatchRoot.Search; if (root != WatchRoot.Search) { over?.leaves(); root = WatchRoot.Search } }
    /** The account pages lie over everything while this is set, and it is what they were opened for. */
    var account by mutableStateOf<com.musicglass.personal.SignInAsk?>(null)
    /** Watch from its beginning, after somebody signed in. */
    fun home() { root = WatchRoot.Home; stacks = stacks - WatchRoot.Home; left.keys.removeAll { it.first == WatchRoot.Home } }
    val canGoBack get() = stack.isNotEmpty() || root != WatchRoot.Home
    /** Back from a page that was opened from an open video is back to that video. */
    fun back() { if (stack.isNotEmpty()) { val video = left.remove(root to stack.size); stacks = stacks + (root to stack.dropLast(1)); if (video != null) over?.returns(video) } else root = WatchRoot.Home }

    companion object {
        private const val DEEPEST = 20; private const val ACCOUNT = "account"
        val Saver = listSaver<WatchNav, String>(save = { nav -> listOf(nav.root.name) + nav.stacks.flatMap { (root, routes) -> routes.map { root.name + PART + it.saved() } } + listOfNotNull(ACCOUNT.takeIf { nav.account != null }) },
            restore = { list -> WatchNav(WatchRoot.valueOf(list[0]), list.drop(1).mapNotNull { line -> routeOf(line.substringAfter(PART))?.let { WatchRoot.valueOf(line.substringBefore(PART)) to it } }.groupBy({ it.first }, { it.second })).also { nav -> if (ACCOUNT in list) nav.account = com.musicglass.personal.SignInAsk() } })
    }
}

/** What Watch holds for one account while it is open: its lists, what plays, and what the phone keeps. */
@Stable internal class WatchModel(internal val appContext: Context, val provider: YouTubeMusicProvider, val playback: PlaybackGateway, val store: WatchStore,
    private val scope: CoroutineScope, internal val extras: WatchExtras = WatchExtras.shared, val notice: (String) -> Unit) {
    private val context get() = appContext; val catalog = WatchCatalog(provider.sessionManager)
    /** What can be done with a video beyond watching it, and a second one beside it. */
    val tools by lazy { WatchTools(context, this, scope) }; val twin by lazy { WatchTwin(context, this, scope) }
    private var seeking: Job? = null
    /** Asks for the searches the account made before. It belongs to Watch and not to the search page: leaving that one must not call it off. */
    fun asksSearched(again: Boolean = false) { if (signedIn && !choices.on(WatchSwitch.Private) && seeking?.isActive != true) seeking = scope.launch { catalog.searched(again) } }
    /** What the phone kept of them is there at once; a moment after Watch opened, when its first page has come, they are read anew. */
    suspend fun readiesSearched() { if (!signedIn) return; withContext(Dispatchers.IO) { catalog.past.recall() }; delay(SEARCHED_MS); if (seeking == null) asksSearched() }
    val acts = WatchActs(provider.sessionManager); val mine = WatchMine(acts, scope, notice); val inLists = HeldIn(acts::lists); val music = ToMusic(scope, catalog::musicKind, catalog::albumSong)
    val signedIn = provider.signedIn
    /** The video being put in a list. */
    var saving by mutableStateOf<WatchVideo?>(null)
    /** What is being reported, and the video to be reminded of once the phone allows it. */
    var reporting by mutableStateOf<Reporting?>(null)
    var reminding by mutableStateOf<WatchVideo?>(null)
    /** Reminders set or taken back just now, by video: the lists were read before that. */
    val reminded = mutableStateMapOf<String, Boolean>()
    /** What the account was told and has not seen, by YouTube's count. */
    val inbox = ToldCount()
    /** The comments are wanted as soon as the video's page has them. */
    var asksTalk by mutableStateOf(false)
    /** Work that goes on when the page it was begun on is left. */
    fun inBackground(work: suspend () -> Unit) { scope.launch { work() } }
    /** The video whose quality is asked for before it is downloaded. */
    var keeping by mutableStateOf<WatchVideo?>(null)
    /** The video being shared that plays, and the second it was at. */
    var sharing by mutableStateOf<Pair<WatchVideo, Int>?>(null)
    /** The screen is locked while this video is watched over all of it; that ends with full screen. */
    val lock = FullScreenLock()
    /** The options of the video that plays, open at one of their pages. */
    var options by mutableStateOf<WatchOption?>(null)
    /** The few large buttons for listening on the way lie over the video's page. */
    var listening by mutableStateOf(false)
    /** The channels followed on this phone, as last read, so that a button need not wait for them again. */
    var followedLast: Pair<String, Set<String>>? = null
    /** The first comments of a video, by what opens them. */
    val firstTalk = HashMap<String, WatchComments>()
    val talk = TalkHeld(playback) { extras.timed(it) }
    /** The Short whose quality and speed are being chosen. */
    /** The player's chapter was tapped: its page shows them. */
    var asksParts by mutableStateOf(false)
    var tuned by mutableStateOf<WatchVideo?>(null)
    /** Whose daily limit is being set, by id and name; and whether the choice between Homes is open. */
    var limits by mutableStateOf<Pair<String, String>?>(null); var picksHome by mutableStateOf(false); var why by mutableStateOf<WatchVideo?>(null)
    private val born = provider.authRevision
    @Volatile private var ownerLast = provider.storageScopeKey()
    /** Whose entries on this phone are shown and changed: the key the player writes them under, which may be known only a moment after the sign-in. Once another account is signed in this one no longer follows. */
    val owner: String get() { provider.storageRevision; provider.sessionState; provider.accountProfile; if (provider.authRevision == born) ownerLast = provider.storageScopeKey(); return ownerLast }
    /** What the account watched, as YouTube has it, and what was looked for in it. */
    val past = PastFeed(scope) { token -> catalog.history(token) }
    var sought by mutableStateOf<PastFeed?>(null)
    fun pastOf(seek: PastSeek, words: String) = PastFeed(scope) { token -> catalog.historyOf(seek, words, token) }
    /** How long was watched, as last found out and when. */
    var spent: Pair<Long, TimeSpent>? = null
    val choices = WatchChoices(context)
    /** The feeds the user described themself. */
    val ownFeeds = OwnFeeds(context, owner)
    val words = WatchWords(context, catalog, choices, { id -> store.thing(owner, ThingKind.Words, id)?.let { wordsIn(it.body) } }) { playback.state.mediaId to playback.currentPositionMs() }
    /** The lists that were opened, the one used last at the end. Those of the tabs stay; of the others only the last ones. */
    private val feeds = LinkedHashMap<String, WatchFeed>(16, .75f, true)
    fun feed(key: String, memory: FeedMemory? = null, load: suspend (String?) -> Result<WatchPage>): WatchFeed = feeds.getOrPut(key) { WatchFeed(scope, memory, mixes = key.startsWith("home"), load = load) }
        .also { if (feeds.size > FEEDS_MOST) feeds.keys.firstOrNull { it != key && it !in FEEDS_STAY && !it.startsWith("subs:") }?.let(feeds::remove) }
    /** What there is already of a list that is made from many answers. */
    fun showsEarly(key: String, some: WatchPage) { feeds[key]?.before(some) }
    /** What a tab showed last, on this phone; nothing of it is read or written while Watch is private. */
    private val firsts = FirstPages(context)
    fun remembers(key: String): FeedMemory { fun may() = !choices.on(WatchSwitch.Private)
        return FeedMemory({ if (may()) withContext(Dispatchers.IO) { firsts.read(owner, key) } else null }) { if (may()) { val whose = owner; withContext(Dispatchers.IO) { firsts.keep(whose, key, it) } } } }

    /** The video, and what else covers the pages, makes room for a page and comes back after it. With nothing playing there is nothing to do. */
    val over = object : WatchOver {
        override fun leaves(): String? { val was = video?.id?.takeIf { open }; album.shown = null; full = false; open = false; shortTalk = null; listening = false; return was }
        override fun returns(id: String) { if (video?.id == id && !shortPlays) open = true }
    }
    /** The video opened last; it stays while it is shrunk to the bar. */
    var video by mutableStateOf<WatchVideo?>(null); private set
    /** What Watch is shown in, for what only a page in front may ask of the phone. */
    var front: Context? = null
    /** Rises when a remote control asks for the controls of full screen. */
    var asksControls by mutableIntStateOf(0)
    var open by mutableStateOf(false)
    private var fills by mutableStateOf(false)
    /** Whether it should fill the screen: the picture is on its way there before [full] says so ([Widens]), if there is a page for it to come from ([staged]). */
    var wide by mutableStateOf(false); private set
    var staged = false
    /** Full screen stays upright, for the page was pulled down into it; it turns only with the phone. */
    var stands by mutableStateOf(false)
    fun fillUpright() { stands = true; wide = true; if (!staged) swaps() }
    /** Full screen takes over from the page, or gives back to it. */
    fun swaps() {
        if (wide == fills) return
        if (wide && staged && PictureStill.moves && playback.state.playing && PlaybackModes.watch && tools.look == null && !tools.round) { hands = true; fills = true }
        else if (hands) { hands = false; retaken++; fills = false }
        else PictureStill.keep(playback.state.mediaId) { fills = wide }
    }
    /** Full screen is made ready under the page's picture, which plays on until the other surface has one of its own ([HandsOver]). */
    var hands by mutableStateOf(false); private set
    /** Rises when the page has to take its picture back from a surface that was about to have it. */
    var retaken by mutableIntStateOf(0); private set
    fun handed() { hands = false }
    /** Whether it fills the screen. What it shows as that changes is kept until the other surface shows it too. */
    var full: Boolean get() = fills
        set(value) { if (!value) lock.open() else if (!wide) stands = false; wide = value; if (!value || !staged) swaps() }
    /** The finger that holds a picture, on its page, in full screen or in Shorts. */
    val fast = FastHold()
    private val prefs = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
    /** Where the shrunk video was put last. */
    var miniCorner: MiniCorner get() = MiniCorner.entries.firstOrNull { it.name == prefs.getString("mini_corner", null) } ?: MiniCorner.BottomEnd
        set(value) { prefs.edit().putString("mini_corner", value.name).apply() }
    /** Full screen came by turning the phone, so turning it back ends it. */
    var turned = false
    /** What YouTube says about the video, once its page has asked. */
    var known by mutableStateOf<WatchDetails?>(null)
    private var asking: VideoAsk? = null
    /** The overview of [details]' video and what was asked about it; it lasts until another video's is wanted. */
    fun ask(details: WatchDetails): VideoAsk = asking?.takeIf { it.videoId == details.video.id } ?: VideoAsk(details.video.id, details.summary, scope, extras::summary, if (signedIn && watchActs) acts::ask else null).also { asking = it }
    /** Everything over a Short is out of sight until it is asked for again. */
    var shortClear by mutableStateOf(false)
    var shortsDay by mutableStateOf(false)
    /** Shorts play without sound until it is wanted again; nothing else is silent for it. */
    var shortMuted by mutableStateOf(false)
    /** The face of whoever wrote the post whose comments show; a post has no details of its own. */
    var shortMaker by mutableStateOf<WatchChannel?>(null)
    /** The pictures of a post that are seen large. */
    val album = WatchAlbum()
    /** The comments of the Short that shows, while they are read. */
    var shortTalk by mutableStateOf<String?>(null)
    /** The Short whose comments are open. */
    var shortNow by mutableStateOf<WatchDetails?>(null)
    var shortAbout by mutableStateOf<WatchDetails?>(null)
    /** The Short whose own page is open over it (a tap on its title): what YouTube says of it, its numbers and how it was made. */
    var shortInfo by mutableStateOf<WatchDetails?>(null)
    /** How much of the screen a Short's comments cover now, in pixels. */
    var shortTalkHigh by mutableFloatStateOf(0f)
    /** How many pixels of the screen the page of the Short covers right now. */
    var shortInfoHigh by mutableFloatStateOf(0f)
    var starting by mutableStateOf(false); private set
    /** Why the video did not start; the play button tries again. */
    var failed by mutableStateOf(false); private set
    private var job: Job? = null

    /** What comes after the video: the rest of the list it was opened from, and what YouTube suggests. */
    var line by mutableStateOf<List<WatchVideo>>(emptyList()); private set
    var suggested by mutableStateOf<List<WatchVideo>>(emptyList())
    /** What the list is called that the video was opened from. */
    var lineName by mutableStateOf(""); private set
    /** What was watched before this one, for the way back. */
    private val before = ArrayDeque<Pair<WatchVideo, Pair<List<WatchVideo>, String>>>(); var canGoBack by mutableStateOf(false); private set
    /** What comes after the video that plays, for one that began without. */
    fun follow(videos: List<WatchVideo>) { if (line.isEmpty()) line = videos }
    /** [more] is what YouTube wants back for the rest of the list, where only its beginning is known. */
    fun playLine(videos: List<WatchVideo>, first: WatchVideo, name: String = "", more: String? = null) { val same = videos === line; val on = if (same) lineOn else more; play(first); if (video?.id == first.id) { line = videos; lineName = name; lineOn = on; if (!same) queued = emptySet(); stretch() } }
    private var lineOn: String? = null; private var stretching: Job? = null
    /** A mix has no end and a long list comes in parts: the next part is asked for before the last video of this one plays. */
    private fun stretch() { val token = lineOn ?: return; val at = line.indexOfFirst { it.id == video?.id }; if (at < line.size - LINE_AHEAD || stretching?.isActive == true) return
        stretching = scope.launch { val page = catalog.more(token).getOrNull() ?: return@launch; if (lineOn != token) return@launch
            val known = line.mapTo(HashSet()) { it.id }; val new = page.videos.filter { !it.upcoming && known.add(it.id) }; lineOn = page.next?.takeIf { it != token && new.isNotEmpty() }; if (new.isNotEmpty()) line = line + new } }
    /** What the user put in the line themself: it plays whatever the settings say about lists, and opening another video does not end it. */
    var queued by mutableStateOf<Set<String>>(emptySet()); private set
    /** Puts [added] right after the video that plays, or at the end. With nothing playing it begins, in the bar. */
    fun queue(added: WatchVideo, next: Boolean) {
        val now = video ?: run { play(added); open = false; return }; if (added.id == now.id) return
        val rest = line.ifEmpty { listOf(now) }.let { if (it.any { one -> one.id == now.id }) it else listOf(now) }.filter { it.id != added.id }; val at = rest.indexOfFirst { it.id == now.id }
        line = if (next) rest.take(at + 1) + added + rest.drop(at + 1) else rest + added; queued = queued + added.id
        notice(string(if (next) R.string.watch_queued_next else R.string.watch_queued))
    }
    /** A whole list behind the video that plays, or at the end; with nothing playing it begins. */
    fun queue(added: List<WatchVideo>, next: Boolean) { if (added.isEmpty()) return
        val now = video ?: run { playLine(added, added.first()); open = false; return }; val names = added.mapTo(HashSet()) { it.id }; val new = added.filter { it.id != now.id }
        val rest = line.ifEmpty { listOf(now) }.let { if (it.any { one -> one.id == now.id }) it else listOf(now) }.filter { it.id == now.id || it.id !in names }; val at = rest.indexOfFirst { it.id == now.id }
        line = if (next) rest.take(at + 1) + new + rest.drop(at + 1) else rest + new; queued = queued + new.map { it.id }; notice(string(if (next) R.string.watch_queued_next else R.string.watch_queued)) }
    /** A list this phone keeps itself. */
    suspend fun stored(list: String): List<WatchVideo> = withContext(Dispatchers.IO) { runCatching { store.inList(owner, list) }.getOrDefault(emptyList()) }
    private val written = mutableStateMapOf<String, List<WatchPost>>(); private val writing = kotlinx.coroutines.sync.Semaphore(POSTS_AT_ONCE)
    /** Rises when what the channels wrote is to be read anew. */
    var postsTurn by mutableIntStateOf(0); private set
    fun forgetPosts() { written.clear(); postsTurn++ }
    fun postsOf(channel: String): List<WatchPost> = written[channel].orEmpty()
    /** The latest posts of [channels], each asked once while Watch is open. */
    suspend fun learnPosts(channels: List<String>) = coroutineScope { channels.filter { it !in written }.forEach { id -> launch { writing.acquire(); try { if (id !in written) catalog.channel(id, POSTS_TAB).onSuccess { page -> written[id] = page.page.items.filterIsInstance<WatchPost>().take(POSTS_EACH) } } finally { writing.release() } } } }
    /** Another order of what plays now; [key] right behind [after], or first without one. */
    fun moveInLine(key: String, after: String?) { val one = line.firstOrNull { it.key == key } ?: return; val rest = line.filter { it.key != key }; val at = if (after == null) -1 else rest.indexOfFirst { it.key == after }.also { if (it < 0) return }; line = rest.take(at + 1) + one + rest.drop(at + 1); lineOn = null }
    /** What is still to come, in no order. */
    fun mixLine() { val at = line.indexOfFirst { it.id == video?.id }; line = line.take(at + 1) + line.drop(at + 1).shuffled() }
    fun clearLine() { line = emptyList(); lineName = ""; lineOn = null; queued = emptySet() }
    fun unqueue(gone: WatchVideo) { if (gone.id == video?.id) return; queued = queued - gone.id; line = line.filter { it.id != gone.id }.let { if (it.size > 1) it else emptyList() } }
    /** What the next button brings: the rest of the list, or the first suggestion. */
    val following: WatchVideo? get() { val now = video ?: return null; val at = line.indexOfFirst { it.id == now.id }; return line.getOrNull(at + 1)?.takeIf { at >= 0 } ?: suggested.firstOrNull { !it.live && !it.upcoming && it.id != now.id } }
    /** What is offered once a video is over, and in how many seconds it begins by itself: 0 when it waits for the user. */
    var coming by mutableStateOf<Pair<WatchVideo, Int>?>(null); private set
    private var counting: Job? = null
    fun callOff() { counting?.cancel(); counting = null; coming = null; owes = null }
    private fun begin(next: WatchVideo) { callOff(); val shown = open; play(next); open = shown }
    fun beginNow() { val to = coming?.first ?: return; callOff(); val shown = open; if (line.any { it.id == to.id }) playLine(line, to, lineName) else play(to); open = shown }
    /** Shown over the video that is over, and nothing more. Children are offered nothing beyond what they chose. */
    private fun offer(): Boolean { if (!choices.kids) { coming = following?.let { it to 0 }; owes = if (coming == null) video?.id else null }; return false }
    /** The video that was over before anything to follow it was known. */
    private var owes: String? = null
    /** What to offer has come: if a video is over and waits for that, it is offered now. */
    fun suggests(videos: List<WatchVideo>) { suggested = videos; if (owes != null && owes == video?.id && coming == null && playback.state.playback.status == PlaybackStatus.Ended) offer() }
    private fun announce(next: WatchVideo) { callOff(); counting = scope.launch { for (left in choices.pick(WatchPick.NextWait) downTo 1) { coming = next to left; delay(1_000) }; begin(next) } }
    fun next() { val to = following ?: return; if (line.any { it.id == to.id }) playLine(line, to, lineName) else play(to) }
    /** Back to the one before in the list, or else to what was watched before. */
    fun previous() { val now = video ?: return; val at = line.indexOfFirst { it.id == now.id }; if (at > 0) { going = true; playLine(line, line[at - 1], lineName); going = false; return }
        val (to, list) = before.removeLastOrNull() ?: return; going = true; if (list.first.isEmpty()) play(to) else playLine(list.first, to, list.second); going = false; canGoBack = before.isNotEmpty() }
    val hasPrevious: Boolean get() = canGoBack || line.indexOfFirst { it.id == video?.id } > 0
    private var going = false
    /** The video is over. True when another begins. */
    fun goOn(): Boolean { callOff()
        val now = video?.takeIf { !shortPlays } ?: return false; val last = tools.over(); if (choices.on(WatchSwitch.KeepUntilSeen)) KeepStore.get(context).let { if (it.of(mediaIdOf(now.id)) != null) it.remove(listOf(mediaIdOf(now.id))) }; if (last) return false; val rest = line; val at = rest.indexOfFirst { it.id == now.id }
        val after = rest.getOrNull(at + 1)?.takeIf { at >= 0 && (it.id in queued || choices.on(WatchSwitch.ListsGoOn)) }
        val next = after ?: suggested.firstOrNull { !it.live && !it.upcoming && it.id != now.id }?.takeIf { choices.on(WatchSwitch.Autoplay) } ?: return offer()
        // Watched on the page itself, a suggestion says first what it is; in the bar, in a list or with the screen off it just begins.
        if (after == null && open && PlaybackModes.seen) { announce(next); return true }
        val shown = open; val name = lineName; val on = lineOn; play(next); open = shown; if (after != null) { line = rest; lineName = name; lineOn = on; stretch() }
        return true
    }

    /** The clip that goes round now; a search of the user's own out of it, or another video, ends it. */
    var clip by mutableStateOf<ClipPart?>(null); private set
    private var turning: Job? = null
    suspend fun playClip(id: String, title: String) { val part = extras.clip(id) ?: run { notice(string(R.string.watch_clip_none)); return }; play(WatchVideo(part.videoId, title.ifBlank { string(R.string.watch_video) }), part.fromMs.coerceAtLeast(1)); clip = part
        val mine = mediaIdOf(part.videoId); turning = scope.launch { var inside = false; while (true) { delay(CLIP_LOOKS_MS); if (playback.state.mediaId != mine) continue; val at = playback.positionMs
            if (at in part.fromMs - CLIP_SLACK_MS until part.toMs) inside = true else if (inside && at < part.toMs + CLIP_SLACK_MS && at >= part.toMs) playback.seekTo(part.fromMs) else if (inside) { clip = null; break } } } }
    /** All of its video, from where it is. */
    fun wholeVideo() { turning?.cancel(); clip = null }

    fun play(asked: WatchVideo, startMs: Long = 0L) { wholeVideo(); callOff()
        // The same one again, after it could not be played for instance, keeps its name too.
        callOff(); open = true; val chosen = video?.takeIf { it.id == asked.id } ?: asked
        // The one that plays goes on, and keeps what is known of it: a link names no title. A time asked for is still gone to.
        if (video?.id == chosen.id && playback.state.mediaId == mediaIdOf(chosen.id)) { if (startMs > 0) playback.seekTo(startMs); playback.resume(); return }
        if (chosen.upcoming) { open = video != null; notice(if (chosen.startsAt > 0) ageOrStart(chosen) else string(R.string.watch_not_started)); return }
        val same = video?.id == chosen.id; shortPlays = false
        if (!going && !same) video?.let { before.addLast(it to (line to lineName)); if (before.size > BACK_KEPT) before.removeFirst(); canGoBack = true }
        if (!same) { val old = video; line = if (queued.isEmpty()) emptyList() else line.filter { it.id != chosen.id }.let { rest -> val at = rest.indexOfFirst { it.id == old?.id }; rest.take(at + 1) + chosen + rest.drop(at + 1) }; if (queued.isEmpty()) lineName = ""; lineOn = null; suggested = emptyList(); endsHidden = null }
        val waited = held?.takeIf { it.first == chosen.id }?.second; held = null; video = chosen; starting = true; failed = false; val clock = StartClock(); playback.pause(); job?.cancel()
        leaves(mediaIdOf(chosen.id)); PlaybackModes.watch = true; ready(chosen, short = false); if (!ownServer(chosen.id)) choices.open()
        job = scope.launch {
            if (ownServer(chosen.id)) {
                val place = if (chosen.live) 0L else if (startMs > 0) startMs else waited ?: if (!choices.on(WatchSwitch.PlaceKept)) 0L else left[chosen.id] ?: serverPlace(context, chosen.id)
                if (video?.id != chosen.id) return@launch
                starting = false; left.remove(chosen.id)
                // In a group everyone gets it, and it begins here with all the others.
                if (chosen.live || !together.share(JellyfinId.of(chosen.id)?.item.orEmpty(), place)) handOver(chosen, place)
                return@launch
            }
            // YouTube is asked at once, while the phone looks where the video was left. One that is kept here needs no asking.
            var early: Deferred<Result<ProviderStream>>? = if (KeepStore.get(context).of(mediaIdOf(chosen.id)) != null) null else async { provider.resolve(chosen.id, chosen.live, video = true) }
            val from = if (chosen.live) 0L else if (startMs > 0) startMs else waited ?: if (!choices.on(WatchSwitch.PlaceKept)) 0L else withContext(Dispatchers.IO) { runCatching { sharedPlace(context, store, owner, chosen.id) }.getOrDefault(0L) }
            if (!chosen.live && withContext(Dispatchers.IO) { KeepStore.get(context).media(mediaIdOf(chosen.id)) != null }) { early?.cancel(); if (video?.id == chosen.id) { starting = false; handOver(chosen, from) }; return@launch }
            clock.at("looked")
            val stream = found { val first = early; early = null; first?.await() ?: provider.resolve(chosen.id, chosen.live, video = true) }
            if (video?.id != chosen.id) return@launch
            clock.at("resolved"); starting = false; if (stream.isFailure) PlaybackModes.leaving = null else scope.launch { clock.follow(playback, mediaIdOf(chosen.id)) }
            stream.fold({ playback.playProvider(watchTrack(chosen), it, from); if (choices.on(WatchSwitch.RepeatAll)) keepsRound(chosen.id) else rounding?.cancel() }, { failed = true })
        }
    }
    /** The video that would come next is looked up while this one plays, so that going on does not wait. */
    suspend fun readiesNext() = snapshotFlow { following?.id?.takeIf { playback.state.watch && playback.state.playing && !shortPlays && isVideoId(it) } }.collectLatest { id -> if (id != null) { delay(NEXT_READY_MS); provider.resolve(id, false, video = true) } }
    private fun handOver(chosen: WatchVideo, place: Long) = playback.playHandoff(listOf(watchTrack(chosen)), 0, chosen.title, place, false, if (choices.on(WatchSwitch.RepeatAll) && !chosen.live) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF)
    /** The player forgets going round with every new video, sometimes a moment after it took it. So it is told again whenever it has. */
    private var rounding: Job? = null
    private fun keepsRound(id: String, short: Boolean = false) { val mine = mediaIdOf(id); rounding?.cancel(); rounding = scope.launch {
        // Looked at anew each time: a player that forgets at once would otherwise look as if nothing had happened.
        launch { while (true) { snapshotFlow { playback.state.mediaId == mine && playback.state.repeat == Player.REPEAT_MODE_OFF }.first { it }; playback.cycleRepeat(); delay(FORGETS_MS) } }
        // It came to its end before it knew: it begins again.
        if (short) while (true) { snapshotFlow { playback.state.mediaId == mine && playback.state.playback.status == PlaybackStatus.Ended }.first { it }; playback.seekTo(0); playback.resume(); delay(2 * FORGETS_MS) }
    } }
    private fun endsRound() { rounding?.cancel(); rounding = null; when (playback.state.repeat) { Player.REPEAT_MODE_ALL -> repeat(2) { playback.cycleRepeat() }; Player.REPEAT_MODE_ONE -> playback.cycleRepeat(); else -> Unit } }
    /** Plays the video that is there again and again, or no longer. */
    fun repeats(on: Boolean) { val id = playback.state.mediaId.removePrefix("yt:"); if (on) keepsRound(id) else endsRound() }

    /** What plays, paused now, goes for [next]: a new quality or the wish for a picture would otherwise ask YouTube for it once more, beside the video that was tapped. */
    private fun leaves(next: String) { PlaybackModes.leaving = playback.state.mediaId.takeIf { it.isNotEmpty() && it != next } }
    /** The quality for this network and the speed for [chosen], before it is asked for. */
    fun ready(chosen: WatchVideo?, short: Boolean) {
        val own = if (short) null else tools.manner(chosen?.channelId); val spared = choices.sparedLines(context, chosen); if (spared != null && !Sparing.on && !short) notice(string(R.string.watch_battery_saves, spared)); Sparing.on = spared != null
        shortQuality = short; set = (own?.quality?.let(::qualityOf) ?: qualityOf(choices.lines(MeteredNetwork.metered(context), short))).let { asked -> if (spared != null && (asked.lines == 0 || asked.lines > spared)) qualityOf(spared) else asked }; PlaybackModes.watchDecides = true; PlaybackModes.quality = set
        wish(); PlaybackModes.watchSpeed = if (short) choices.shortSpeed else if (own?.speed != null && chosen?.live != true) own.speed else if (chosen == null || chosen.live) 1f else choices.speedFor(soundsLikeMusic(chosen)); PlaybackModes.watchSkipsSilence = !short && choices.on(WatchSwitch.NoSilence)
    }
    /** What the settings ask of the next stream and of the player. */
    fun wish() { PlaybackModes.wishes = choices.wishes(SoftKinds.of, context.resources.configuration.isScreenHdr, Locale.getDefault().language, Sparing.on || choices.saves(MeteredNetwork.metered(context))); PlaybackModes.watchEvens = choices.on(WatchSwitch.Evens); PlaybackModes.watchAhead = choices.pick(WatchPick.Ahead) == 1
        PlaybackModes.pictureLateUs = if (choices.pick(WatchPick.Late) > 0 && mediaOnBluetooth(context)) choices.pick(WatchPick.Late) * 1_000L else 0L }
    fun unwish() { PlaybackModes.leaving = null; PlaybackModes.wishes = null; PlaybackModes.watchAhead = false; PlaybackModes.pictureLateUs = 0L }
    private var set = PlaybackModes.quality; private var shortQuality = false
    /** Another quality was picked while something played. */
    fun picked(quality: VideoQuality) { if (quality == set) return; set = quality; if (!shortQuality && tools.noted(quality)) return; if (choices.on(WatchSwitch.KeepsQuality) && quality.lines in WatchPick.QualityWifi.answers) choices.set(qualityPick(MeteredNetwork.metered(context), shortQuality), quality.lines) }
    fun pickSpeed(speed: Float) { fast.leaves(); playback.setPlaybackSpeed(speed); pickedSpeed(speed) }
    /** It stays for as long as this video does, also when that begins again. */
    fun pickedSpeed(speed: Float) { PlaybackModes.watchSpeed = speed; if (shortId == null && tools.noted(speed)) return; if (shortId != null) choices.keptShortSpeed = speed else choices.keptSpeed = speed }

    /** Where films of the user's own server were left just now, until the server says so itself. */
    val left = mutableStateMapOf<String, Long>()
    /** Rises when the server was told, so that what is shown of it can be read anew. */
    var told by mutableStateOf(0); private set
    private fun leftHere() { val now = video?.takeIf { ownServer(it.id) && !it.live && playback.state.mediaId == it.id } ?: return; val long = playback.state.durationMs; val at = playback.currentPositionMs()
        left[now.id] = if (long > 0 && at > long * 95 / 100) 0 else at; scope.launch { delay(TOLD_MS); told++ } }

    /** Watching the same as others on the server. It outlives a page, but not Watch. */
    private val apart = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val together = JellyfinTogether(apart, GroupScreen()) { notice(string(if (it.came) R.string.jf_x_came else R.string.jf_x_left, it.name)) }
    private inner class GroupScreen : GroupPlayer {
        /** Set while a film the group chose is being put on. */
        private var coming = false
        override val item get() = if (coming) null else JellyfinId.of(playback.state.mediaId)?.item
        override val playing get() = playback.state.wantsPlayback
        override val loading get() = playback.state.playback.status.let { it != PlaybackStatus.Playing && it != PlaybackStatus.Paused && it != PlaybackStatus.Ended }
        override val placeMs get() = playback.currentPositionMs()
        override fun play(item: String, placeMs: Long) { val account = JellyfinAccounts.get(context).active ?: return; coming = true; job?.cancel(); job = scope.launch { try {
            val film = withContext(Dispatchers.IO) { runCatching { JellyfinVideos(JellyfinAccounts.api(context), account).one(item) }.getOrNull() } ?: run { notice(string(R.string.watch_could_not_play)); return@launch }
            val chosen = film.asVideo(); open = true; line = emptyList(); suggested = emptyList(); starting = false; failed = false; video = chosen; PlaybackModes.watch = true; handOver(chosen, placeMs)
            // It waits for the others.
            withTimeoutOrNull(10_000) { snapshotFlow { playback.state.mediaId }.first { it == chosen.id } }; playback.pause() } finally { coming = false } } }
        override fun go() = playback.resume(); override fun hold() = playback.pause(); override fun move(placeMs: Long) = playback.seekTo(placeMs)
    }
    fun gone() { twin.close(); together.leave(); apart.launch { delay(3_000) }.invokeOnCompletion { apart.cancel() } }

    /** A Short has the player; the video that was watched waits in the bar, at the place it was left. */
    var shortPlays by mutableStateOf(false); private set
    private var held by mutableStateOf<Pair<String, Long>?>(null)
    /** How far the waiting video was watched. */
    val heldPart: Float get() { val long = (video ?: return 0f).seconds * 1000L; return if (long > 0 && held?.first == video?.id) (held!!.second.toFloat() / long).coerceIn(0f, 1f) else 0f }
    /** The waiting video goes on, where it is shown now. */
    fun wake() { val waiting = video ?: return; val shown = open; play(waiting); open = shown }

    /** A Short plays round until another takes its place. */
    fun playShort(short: WatchShort) {
        if (playback.state.mediaId == "yt:${short.id}" && shortId == short.id) { playback.resume(); return }
        callOff(); leftHere(); video?.let { if (playback.state.mediaId == mediaIdOf(it.id)) held = it.id to if (playback.state.playback.status == PlaybackStatus.Ended) 0L else playback.currentPositionMs() }
        shortId = short.id; shortPlays = true; starting = false; open = false; failed = false; screenGain.value = 1f; job?.cancel(); val clock = StartClock(); playback.pause(); leaves("yt:${short.id}"); PlaybackModes.watch = true; ready(short.asVideo(), short = true)
        job = scope.launch {
            val stream = found { provider.resolve(short.id, false, video = true, maxVideoHeight = shortLines()) }
            if (shortId != short.id) return@launch
            clock.at("resolved"); if (stream.isFailure) PlaybackModes.leaving = null else scope.launch { clock.follow(playback, "yt:${short.id}") }
            stream.fold({ playback.playProvider(watchTrack(short.asVideo(), short = true), it, 0L)
                if (!choices.on(WatchSwitch.ShortsGoOn)) { rounds = true; keepsRound(short.id, short = true) } else rounding?.cancel() }, { notice(it.message ?: string(R.string.watch_could_not_play)) })
        }
    }
    /** What the comments of a video are about, by what opens them; empty once it is known that there are none. */
    private val talkTopics = mutableStateMapOf<String, List<CommentTopic>>()
    fun topicsOf(token: String): List<CommentTopic> = talkTopics[token].orEmpty()
    suspend fun learnTopics(token: String, details: WatchDetails) { val channel = details.channel?.id ?: details.video.channelId ?: return; if (token in talkTopics || details.video.live) return; if (talkTopics.size > PAGES_KEPT) talkTopics.clear(); talkTopics[token] = extras.topics(token, channel, details.video.id) }
    val hypes = WatchHypes(acts, extras) { signedIn }
    private var shortId: String? = null; private var rounds = false
    /** The pages of Shorts, asked for once and mostly before they are reached. */
    private val shortPages = LinkedHashMap<String, Deferred<WatchDetails?>>()
    suspend fun shortPage(id: String): WatchDetails? { val asked = shortPages.getOrPut(id) { scope.async { catalog.details(id).getOrNull() } }; while (shortPages.size > PAGES_KEPT) shortPages.remove(shortPages.keys.first())
        return asked.await().also { if (it == null) shortPages.remove(id) } }
    /**
     * [next] are made ready, one after the other, as soon as [now] has its own stream: then each begins when the finger lets go of it.
     * What an earlier landing set going is left to finish: the lookups join the same flight, and a preview cancelled mid-way would
     * only have to be fetched again when the finger reaches it (owner, 28 December 2026: Shorts took long to begin).
     * Each of [next] is looked up as soon as [now] has its stream (not after the one before it), and its first bytes are fetched
     * while the one before still plays, so that it begins from what the phone already has.
     */
    fun readyShorts(now: WatchShort?, next: List<WatchShort>) { scope.launch {
        if (now != null) { launch { shortPage(now.id) }; warm(now) }
        next.forEach { one -> launch { shortPage(one.id) }; launch { warm(one) } } } }
    private suspend fun warm(one: WatchShort) { val stream = provider.resolve(one.id, false, video = true, maxVideoHeight = shortLines()).getOrNull() ?: return
        ShortVideoWarm.start(stream, one.id) }
    private fun shortLines() = qualityOf(choices.lines(MeteredNetwork.metered(context), short = true)).maxHeight
    /** With the screen off the next Short plays instead of this one again. */
    fun circles(on: Boolean) { if (shortId == null || on == rounds || choices.on(WatchSwitch.ShortsGoOn)) return; rounds = on; if (on) shortId?.let { keepsRound(it, short = true) } else endsRound() }
    /** A Short's name comes with its page, often after it began. */
    fun named(details: WatchDetails) { store.learn(details.video); talks(details) }
    /** What the page of a video already told of its comments: how many, and their orders. By what opens them. */
    private val talkFacts = HashMap<String, Pair<String, List<WatchTopic>>>()
    private fun talks(details: WatchDetails) { details.comments?.let { talkFacts[it] = details.talk to details.talkOrders } }
    fun talkOf(token: String): Pair<String, List<WatchTopic>> = talkFacts[token] ?: ("" to emptyList())
    fun leaveShorts() {
        if (shortId == null) return
        if (shortPlays) { shortPlays = false; job?.cancel(); playback.pause(); if (playback.state.watch) playback.clearProviderPlayback() }
        // The quality of videos holds again: what Home makes ready for a tap has to be what the tap then asks for.
        if (shortQuality) { shortQuality = false; set = qualityOf(choices.lines(MeteredNetwork.metered(context), short = false)); PlaybackModes.leaving = "yt:$shortId"; PlaybackModes.quality = set }
        shortId = null; if (rounds) { rounds = false; endsRound() }
    }

    /** A video that already plays when Watch comes back, for instance after the app was closed, is in the bar again. */
    fun adopt() { val state = playback.state; val id = state.mediaId.removePrefix("yt:")
        if (state.watch && video == null && shortId == null && (isVideoId(id) || ownServer(id))) video = WatchVideo(id, state.title, state.artist, live = state.live) }

    /** Videos whose sizes nobody would tell: every quality can be asked for then, and the nearest one plays. */
    private val untold = mutableStateMapOf<String, Boolean>()
    /** What can be chosen for [video], the largest first, and what each is called; null while it is being asked for. A video on the phone has only itself. */
    fun qualities(video: WatchVideo): List<Pair<VideoQuality, String>>? = if (ownServer(video.id) || KeepStore.get(context).media(mediaIdOf(video.id)) != null) emptyList()
        else PictureSizes.of(video.id)?.let { all -> VideoQuality.entries.mapNotNull { one -> if (one == VideoQuality.Auto) one to string(one.labelRes) else all[one.maxHeight]?.let { one to it } } } ?: if (untold[video.id] == true) VideoQuality.entries.map { it to string(it.labelRes) } else null
    /** The answer a video plays from tells its sizes ([PictureSizes]). Only when none came, as after a restart, are they asked for. */
    suspend fun learnSizes(video: WatchVideo) {
        if (!isVideoId(video.id) || withTimeoutOrNull(SIZES_COME_MS) { snapshotFlow { PictureSizes.of(video.id) }.first { it != null } } != null) return
        PictureSizes.learn(video.id, catalog.heights(video.id).getOrNull().orEmpty()); untold[video.id] = PictureSizes.of(video.id) == null
    }
    /** The quality that plays when [picked] is asked for: a video has no more than it has. */
    fun qualityNow(video: WatchVideo, picked: VideoQuality): VideoQuality = if (picked == VideoQuality.Auto) picked else qualities(video)?.map { it.first }?.filter { it != VideoQuality.Auto }?.let { all -> all.firstOrNull { it.maxHeight <= picked.maxHeight } ?: all.lastOrNull() } ?: picked

    /** The video whose end screen and cards were put away. */
    var endsHidden by mutableStateOf<String?>(null)
    private val endingsAsked = HashSet<String>()
    /** Asked for once, and not where an answer that came anyway has told ([WatchEndings] reads it as it passes). Going into full screen meanwhile does not call the question off. */
    fun learnEnding(video: WatchVideo) { if (WatchEndings.of(video.id) == null && qualities(video)?.isEmpty() != true && endingsAsked.add(video.id)) scope.launch { catalog.ending(video.id) } }

    /** Which language was picked for which video. */
    val sounds = KeptSounds(prefs).also { kept -> kept.all().forEach { (id, pick) -> SoundTracks.remember(id, pick) } }
    private val soundsAsked = HashSet<String>()
    /**
     * One question, and only when the list of languages is opened. [SoundTracks] reads them from the answer as it passes.
     * @return false when nothing could be learned, which does not mean that there is only one.
     */
    suspend fun learnSounds(id: String): Boolean { if (id in soundsAsked) return true
        return (isVideoId(id) && withTimeoutOrNull(SOUNDS_COME_MS) { !catalog.heights(id).getOrNull().isNullOrEmpty() } == true).also { if (it) soundsAsked += id } }

    /** The rest of what is known about the video once its page has come. */
    fun learned(details: WatchDetails) { store.learn(details.video); talks(details); if (video?.id == details.video.id) video = details.video.copy(channel = details.video.channel.ifBlank { video?.channel.orEmpty() }, channelId = details.video.channelId ?: video?.channelId, avatar = details.video.avatar ?: video?.avatar, live = video?.live == true || details.video.live, seconds = maxOf(details.video.seconds, video?.seconds ?: 0)) }
    fun close() { twin.close(); callOff(); fast.leaves(); leftHere(); if (video?.let { ownServer(it.id) } == true) together.leave(); job?.cancel(); starting = false; failed = false; screenGain.value = 1f; playback.pause(); if (playback.state.watch) playback.clearProviderPlayback(); video = null; held = null; line = emptyList(); queued = emptySet(); open = false; full = false }

    /** The marked parts of the video, and how many disliked it: both an outside guess, both there only when they answer. */
    private var parts by mutableStateOf<WatchSkipper?>(null)
    /** Nothing on a channel the user leaves alone. */
    val skipper: WatchSkipper? get() = parts?.takeUnless { video?.channelId in choices.alone }
    var votes by mutableStateOf<VideoVotes?>(null); private set
    private fun skipperOf(found: List<VideoPart>, count: Boolean) = WatchSkipper(found, brief = choices.on(WatchSwitch.PartsBrief), told = choices.on(WatchSwitch.PartsTold), passed = { part -> if (count && choices.on(WatchSwitch.PartsCounted)) scope.launch { extras.passed(part) } }) { choices.way(it) }
    /** What came along with a download, for when there is no internet. */
    private suspend fun keptParts(id: String): List<VideoPart> = withContext(Dispatchers.IO) { try { readParts(kotlinx.serialization.json.Json.parseToJsonElement(java.io.File(KeepStore.get(context).folder(mediaIdOf(id)), PARTS_FILE).readText()), id) } catch (_: java.io.IOException) { emptyList() } catch (_: IllegalArgumentException) { emptyList() } }
    suspend fun askAround(chosen: WatchVideo) = coroutineScope {
        parts = null; votes = null
        if (chosen.live) return@coroutineScope
        if (ownServer(chosen.id)) { if (choices.on(WatchSwitch.Parts)) serverParts(context, chosen.id).takeIf { it.isNotEmpty() }?.let { found -> parts = skipperOf(found, count = false) }; return@coroutineScope }
        if (choices.on(WatchSwitch.Dislikes)) launch { votes = extras.votes(chosen.id) }
        if (choices.on(WatchSwitch.Parts)) launch {
            val here = withContext(Dispatchers.IO) { KeepStore.get(context).media(mediaIdOf(chosen.id)) != null }; if (here && !choices.on(WatchSwitch.PartsKept)) return@launch
            val found = extras.parts(chosen.id) ?: if (here) keptParts(chosen.id) else return@launch
            found.filter { it.kind == PartKind.Best || it.endMs - it.startMs >= choices.pick(WatchPick.ShortParts) * 1000L }.takeIf { it.isNotEmpty() }?.let { parts = skipperOf(it, count = true) } }
        Unit
    }

    fun save(list: String, video: WatchVideo, on: Boolean) { if (signedIn) mine.save(list, video.id, on) { feeds.remove("playlist:$list") } else change { save(owner, list, video, on, System.currentTimeMillis()) } }
    /** What is known of a page that was opened before, and the way to have it read anew the next time. */
    /** Channels looked at a short while ago: coming back to one is not asking for it again. */
    private val channels = LinkedHashMap<String, Pair<Long, WatchChannelPage>>()
    fun channelKept(id: String): WatchChannelPage? = channels[id]?.takeIf { SystemClock.elapsedRealtime() - it.first < CHANNEL_MS }?.second
    fun keepChannel(id: String, page: WatchChannelPage) { channels.remove(id); channels[id] = SystemClock.elapsedRealtime() to page; if (channels.size > CHANNELS_MOST) channels.remove(channels.keys.first()) }
    fun known(key: String): WatchPage? = feeds[key]?.page
    fun forget(vararg keys: String) = keys.forEach { feeds.remove(it) }
    /** Whether [id] is a list of this phone's own, for someone signed out. */
    fun onPhone(id: String) = !signedIn && (id == LATER || id.startsWith(ON_PHONE))
    /** Whether [id] can be changed: a list of this phone, one every account has, or one whose page said that it is the user's. */
    fun changes(id: String, said: ListFacts? = known("playlist:$id")?.own) = onPhone(id) || signedIn && watchActs && (id == LATER || id == LIKED_LIST || said?.mine == true)
    /** Has YouTube keep a list in another order. [then] is told whether it did. */
    fun sortList(id: String, to: ListSort, then: (Boolean) -> Unit) { scope.launch { val answer = acts.obey(id, to.command); answer.onFailure { notice(it.message.orEmpty()) }; then(answer.isSuccess) } }
    /** The videos that were watched to their end on this phone. */
    fun finished(then: (Set<String>) -> Unit) { scope.launch { then(withContext(Dispatchers.IO) { runCatching { store.places(owner) }.getOrDefault(emptyList()) }.filter { it.finished }.mapTo(HashSet()) { it.video.id }) } }
    /** A list to be changed. It belongs to Watch, not to a page: what was asked for is heard out when the page is left. */
    fun edit(id: String, title: String) = ListEdit(if (onPhone(id)) PhoneList(id, store, owner, title, extras::there) else SiteList(id, catalog, acts) { mine.ratings[it] = Rating.None }, scope, { forget("playlist:$id", "playlists") }, notice)
    fun newList(name: String, privacy: String, video: WatchVideo) {
        if (!signedIn) change { val id = ON_PHONE + UUID.randomUUID(); val now = System.currentTimeMillis(); makeList(owner, id, name, now); save(owner, id, video, true, now) }
        else scope.launch { acts.makeList(name, privacy, video.id).onSuccess { feeds.remove("playlists"); notice(string(R.string.watch_list_made_x, name)) }.onFailure { notice(it.message.orEmpty()) } }
    }
    /** Told to YouTube once the way back has gone from the screen; cancelled when it was taken. */
    fun refuse(video: WatchVideo, maker: Boolean = false): Job? = (if (maker) video.refuseMaker else video.refuse)?.takeIf { signedIn && watchActs }?.let { token -> scope.launch { delay(REFUSED_MS); acts.notWanted(token) } }

    /** Tells [WatchTold] every second where the video is while Watch is open; the player's service does it when it is not. What was watched before the account was known is given to it. */
    suspend fun tellHistory() { val report = if (signedIn && watchActs) WatchTold.of(context, provider.sessionManager) else null; var settled: String? = null
        while (true) { val now = owner; if (now != settled && provider.authRevision == born) { settled = now; withContext(Dispatchers.IO) { runCatching { store.settleOwner(prefs, now, signInMark(provider.sessionManager), System.currentTimeMillis()) } }.let { if (com.musicglass.personal.BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "history owner=${ownerKind(now)} moved=${it.getOrNull()}") } }
            if (!playback.state.watch) snapshotFlow { playback.state.watch || owner != settled }.first { it }
            val state = playback.state; val id = state.mediaId.removePrefix("yt:")
            if (report != null && state.watch && !state.live && isVideoId(id)) report.tick(id, playback.currentPositionMs(), state.durationMs, state.playing, state.speed, android.os.SystemClock.elapsedRealtime(), short = id == shortId, why = WatchTold.untold(context, provider.sessionManager))
            // What stands still is looked at again when it goes on, or after a while: the pause itself is told too.
            if (state.playing || !state.watch) delay(1_000) else withTimeoutOrNull(STANDS_MS) { snapshotFlow { playback.state.playing }.first { it } } } }

    fun change(what: WatchStore.() -> Unit) { scope.launch(Dispatchers.IO) { runCatching { store.what() } } }

    // ---- Home for someone signed out

    /** Rises when the topics change, so Home is made again. */
    var topicsChosen by mutableStateOf(chosenTopics(context)); private set
    fun chooseTopics(topics: Set<WatchSubject>) { saveTopics(context, topics); topicsChosen = topics; pages.clear(); feeds.keys.removeAll { it.startsWith("home") }; val whose = owner; scope.launch(Dispatchers.IO) { firsts.drop(whose, "home") } }
    private val pages = HashMap<WatchSubject, String?>()

    /** Shorts as YouTube picks them; the row on Home and the tab are one list. */
    fun shorts(): WatchFeed = feed("shorts") { token -> catalog.shorts(token) }
    /** YouTube gives that list without titles; each says its own once it is seen. */
    private val shortNames = mutableStateMapOf<String, WatchShort>()
    fun named(short: WatchShort): WatchShort = shortNames[short.id] ?: short
    suspend fun learn(short: WatchShort) { if (short.title.isNotBlank() || short.id in shortNames) return; val known = catalog.details(short.id).getOrNull() ?: return; shortNames[short.id] = short.copy(title = known.video.title, views = shortViews(known.video.views), channelId = known.channel?.id) }

    fun home(): WatchFeed = feed("home", remembers("home")) { token -> if (signedIn) catalog.list(WatchList.Home, token) else made(token != null) }
    /** Signed out: the newest of the channels followed, and a page of each chosen subject, one of each in turn. */
    private suspend fun made(more: Boolean): Result<WatchPage> = coroutineScope {
        val followed = if (more) emptyList() else withContext(Dispatchers.IO) { runCatching { store.followed(owner) }.getOrDefault(emptyList()) }.takeLast(FOLLOWED_ASKED)
        val asked = topicsChosen.filter { !more || pages[it] != null }
        val channels = followed.map { channel -> async { catalog.channel(channel.id).map { found -> found.page.copy(shelves = found.page.shelves.filterNot { it.large }).videos.take(EACH_CHANNEL) } } }
        val subjects = asked.map { subject -> async { catalog.search(subject.words, WatchFilter.Videos, pages[subject].takeIf { more }).map { pages[subject] = it.page.next; it.page.videos } } }
        val answers = (channels + subjects).allOrSome { some -> if (!more) showsEarly("home", WatchPage(listOf(WatchShelf("", interleaved(some))))) }
        if (answers.isNotEmpty() && answers.all { it.isFailure }) Result.failure(answers.first().exceptionOrNull()!!)
        else Result.success(WatchPage(listOf(WatchShelf("", interleaved(answers.map { it.getOrDefault(emptyList()) }))), "more".takeIf { pages.values.any { it != null } }))
    }
    private companion object { const val FOLLOWED_ASKED = 8; const val FEEDS_MOST = 30; val FEEDS_STAY = setOf("home", "shorts", "channels", "playlists"); const val STANDS_MS = 5_000L; const val POSTS_AT_ONCE = 3; const val POSTS_EACH = 5; const val POSTS_TAB = "EgVwb3N0c_IGBAoCSgA%3D"; const val SIZES_COME_MS = 4_000L; const val SOUNDS_COME_MS = 8_000L; const val EACH_CHANNEL = 5; const val CHANNELS_MOST = 12; const val CHANNEL_MS = 600_000L; const val TOLD_MS = 6_500L; const val BACK_KEPT = 30; const val FORGETS_MS = 400L; const val CLIP_LOOKS_MS = 200L; const val CLIP_SLACK_MS = 1_500L; const val PAGES_KEPT = 24; const val LINE_AHEAD = 3; const val NEXT_READY_MS = 8_000L; const val SEARCHED_MS = 5_000L; const val REFUSED_MS = 10_000L }
}

/** Waits for all of these lists. Once a third of them have answered, [early] is told what there is: the slowest one must not hold back the others. */
internal suspend fun <T> List<Deferred<Result<List<T>>>>.allOrSome(early: (List<List<T>>) -> Unit): List<Result<List<T>>> = coroutineScope {
    val there = arrayOfNulls<List<T>>(size); var came = 0; val enough = (size + 2) / 3
    forEachIndexed { at, one -> launch { one.await().getOrNull()?.takeIf { it.isNotEmpty() }?.let { there[at] = it; if (++came == enough && enough < size) early(there.filterNotNull()) } } }
    awaitAll() }

/**
 * A stream, asked for again when YouTube gave none: right after Riff opens, or after the network changed, the way in may not be
 * ready yet, which YouTube answers as if the video were gone, and a moment later it is. What it refuses for a reason is not
 * asked for again.
 */
internal suspend fun <T> found(again: List<Long> = listOf(700L, 1_800L), look: suspend () -> Result<T>): Result<T> { var last = look()
    for (wait in again) { if (last.isSuccess || last.exceptionOrNull()?.message.orEmpty().substringAfter("Track unavailable: ", "") in REFUSED) break; delay(wait); last = look() }
    return last }

private val REFUSED = setOf("AGE_RESTRICTED", "EXPLICIT_UNSUPPORTED")

/** How the ids of the phone's own lists begin. */
internal const val ON_PHONE = "phone:"
/** What SponsorBlock said, beside a kept video. */
internal const val PARTS_FILE = "parts.json"

internal fun watchTrack(video: WatchVideo, short: Boolean = false) = ProviderTrack(video.id, video.title, video.channel, watchPicture(video.id, large = false), video.channelId, isLive = video.live, isMusic = false,
    durationMs = (video.seconds * 1000L).takeIf { it > 0 }, watch = true, short = short)

/** What someone signed out can start from; [words] are what YouTube is asked for. */
internal enum class WatchSubject(val label: Int, val words: String) {
    Travel(R.string.watch_topic_travel, "travel documentary"), Science(R.string.watch_topic_science, "science explained"), Gaming(R.string.watch_topic_gaming, "gaming"),
    Cooking(R.string.watch_topic_cooking, "cooking recipe"), Technology(R.string.watch_topic_technology, "technology review"), Nature(R.string.watch_topic_nature, "nature wildlife"),
    Space(R.string.watch_topic_space, "space astronomy"), History(R.string.watch_topic_history, "history documentary"), Sport(R.string.watch_topic_sport, "sport highlights"),
    Comedy(R.string.watch_topic_comedy, "comedy sketch"), Film(R.string.watch_topic_film, "film making"), Art(R.string.watch_topic_art, "painting drawing art"),
    Cars(R.string.watch_topic_cars, "cars review"), Animals(R.string.watch_topic_animals, "animals"), Making(R.string.watch_topic_making, "diy build"), News(R.string.watch_topic_news, "world news")
}
internal const val LEAST_TOPICS = 3
internal fun prefs(context: Context) = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
internal fun chosenTopics(context: Context): Set<WatchSubject> = prefs(context).getStringSet("topics", null).orEmpty().let { names -> WatchSubject.entries.filterTo(LinkedHashSet()) { it.name in names } }
private fun saveTopics(context: Context, topics: Set<WatchSubject>) = prefs(context).edit().putStringSet("topics", topics.mapTo(HashSet()) { it.name }).apply()
