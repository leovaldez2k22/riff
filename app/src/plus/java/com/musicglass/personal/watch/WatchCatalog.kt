package com.musicglass.personal.watch

import kotlinx.serialization.SerializationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import java.io.IOException
import androidx.compose.runtime.mutableStateMapOf
import com.metrolist.innertubex.InnerTubeHttpException
import com.musicglass.personal.BuildConfig
import com.metrolist.innertubex.fetchCaptionText
import com.metrolist.innertubex.models.YouTubeClient
import com.musicglass.personal.ProviderHttpException
import com.musicglass.personal.ProviderSessionManager
import com.musicglass.personal.R
import com.musicglass.personal.providerEnvelopeError
import com.musicglass.personal.string
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/** The account's own lists at YouTube, by the id its site opens them with. */
internal enum class WatchList(val browseId: String) {
    Home("FEwhat_to_watch"), Subscriptions("FEsubscriptions"), Channels("FEchannels"), History("FEhistory"),
    Playlists("FEplaylist_aggregation"), Later("VLWL"), Liked("VLLL")
}

/** What a search is narrowed to, with YouTube's own marks for it. */
/** Videos of the week, the most watched first. */
private val POPULAR_WEEK = SearchSift(mapOf(SiftPart.Type to 1, SiftPart.Date to 3, SiftPart.Order to 3))
internal enum class WatchFilter(val params: String?) {
    All(null), Videos("EgIQAQ%3D%3D"), Shorts("EgIQCQ%3D%3D"), Channels("EgIQAg%3D%3D"), Playlists("EgIQAw%3D%3D"), Live("EgJAAQ%3D%3D"),
    Long("EgIYAg%3D%3D"), Week("EgIIAw%3D%3D"), Captions("EgIoAQ%3D%3D")
}

/**
 * Reads YouTube for Watch, through the session Listen already keeps: the same sign-in, the same guard against changed
 * cookies, and an answer for an account that is no longer the one signed in is dropped. It changes nothing at YouTube.
 */
internal class WatchCatalog(private val session: ProviderSessionManager) {
    private val client = YouTubeClient.WEB
    internal val signedIn get() = session.signedIn
    private val tree = ReplyTree(session).also { it.attach() }

    /** Only reads: an answer that broke off on its way is asked for once more before anyone is told. */
    private suspend fun <T> ask(request: suspend () -> HttpResponse, read: (JsonElement) -> T): Result<T> = session.providerResult {
        val revision = session.authRevision
        suspend fun answer(): JsonElement { val response = request(); if (response.status.value >= 400) throw ProviderHttpException(response.status.value); return session.json.parseToJsonElement(response.bodyAsText()) }
        val root = try { answer() } catch (e: Exception) { if (!brokeOff(e)) throw e; delay(ASKS_AGAIN_MS); answer() }
        providerEnvelopeError(root)?.let { throw it }
        check(revision == session.authRevision) { string(R.string.account_changed_while_loading) }
        read(root)
    }.onWatch()

    /**
     * What the account watched, by day, or what [token] continues. The library asks first, as for every list; when that brings
     * nothing, YouTube's site is asked directly. The log says which of them answered what.
     */
    suspend fun history(token: String? = null): Result<PastPage> {
        fun read(from: String, root: JsonElement) = readPast(root).also { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "history from=$from more=${token != null} ${pastShape(root, it)}") }
        fun Result<PastPage>.told(from: String) = onFailure { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "history from=$from failed ${it.javaClass.simpleName}") }
        val first = ask({ session.innerTube.browse(client, browseId = WatchList.History.browseId.takeIf { token == null }, continuation = token, setLogin = signedIn) }) { read("library", it) }.told("library")
        if (!signedIn || first.getOrNull()?.days?.isNotEmpty() == true) return first
        val second = session.providerResult { read("site", site("browse") { if (token == null) put("browseId", WatchList.History.browseId) else put("continuation", token) }) }.onWatch().told("site")
        return if (first.isFailure || second.getOrNull()?.days?.isNotEmpty() == true) second else first
    }
    /** What YouTube's own search finds in that history. */
    suspend fun historyOf(seek: PastSeek, words: String, token: String? = null): Result<PastPage> = session.providerResult {
        val root = site("browse") { if (token != null) put("continuation", token) else { put("browseId", seek.browseId); seek.params?.let { put("params", it) }; put("query", words.trim().take(100)) } }
        readPast(root).also { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "history searched ${pastShape(root, it)}") } }.onWatch()
    /** YouTube's page of how long was watched. It is made for its apps, so each of them is asked until one is told something. */
    suspend fun timeWatched(): TimeSpent? { if (!signedIn) return null
        for (app in listOf(client, PHONE_SITE, ANDROID_APP)) { val told = session.providerResult { val root = siteAs(app, "browse", true) { put("browseId", TIME_WATCHED) }; readTimeWatched(root).also { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "time from=${app.clientName} read=${it != null} ${timeShape(root)}") } }
                .onFailure { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "time from=${app.clientName} failed ${it.javaClass.simpleName}") }.getOrNull(); if (told != null) return told }
        return null }

    /** One of the account's lists, or what [token] continues. Topics over Home are tokens too. */
    suspend fun list(list: WatchList, token: String? = null): Result<WatchPage> =
        ask({ session.innerTube.browse(client, browseId = list.browseId.takeIf { token == null }, continuation = token, setLogin = signedIn) }, { root -> if (list == WatchList.Home && token == null) places.describes = root.first("feedCustomizationFormViewModel") != null; readPage(root) }).onSuccess { page ->
            // A feed YouTube keeps for the account is a topic with a page in place of a token; one with neither is not shown.
            if (list == WatchList.Home && token == null) placeLog { "home topics=${page.topics.size} pages=${page.topics.count { one -> one.token?.let { PlaceRef.ofToken(it) } != null }} lost=${page.topics.count { it.token == null && !it.selected }}" } }

    suspend fun search(query: String, filter: WatchFilter = WatchFilter.All, token: String? = null, sift: SearchSift = SearchSift(), exact: String? = null): Result<WatchSearch> =
        ask({ session.innerTube.search(client, query = query.trim().take(100).takeIf { token == null }, params = (sift.params ?: filter.params ?: exact)?.takeIf { token == null }, continuation = token, setLogin = signedIn) }, ::readSearch)

    /** A channel, opened on the tab that [params] names, or on its home. */
    suspend fun channel(id: String, params: String? = null): Result<WatchChannelPage> =
        ask({ session.innerTube.browse(client, browseId = id, params = params, setLogin = signedIn) }) { root -> checkNotNull(readChannel(root, id)) { string(R.string.youtube_music_could_not_load_this_content) } }.onSuccess { live[id] = it.channel.live }
    /** Channels that were seen to be live, or no longer to be, by their ids: on their own pages, and in YouTube's list of who is followed. */
    val live = mutableStateMapOf<String, Boolean>()
    /** YouTube's site keeps those who are followed at its side, with a mark on whoever is live now. Without it only the marks are missing. */
    suspend fun learnLive() { if (signedIn) session.providerResult { readLiveNow(site("guide") {}) }.onSuccess { live.putAll(it) } }

    /** How many watch a live video right now: first by its id, and then each time with the [token] of the answer before. */
    suspend fun viewers(videoId: String, token: String?): Result<Viewers> = session.providerResult { readViewers(site("updated_metadata") { if (token == null) put("videoId", videoId) else put("continuation", token) }) }.onWatch()

    /** What a channel tells of itself; [token] came with its page. */
    suspend fun about(token: String): Result<WatchAbout> = ask({ session.innerTube.browse(client, continuation = token, setLogin = signedIn) }) { root -> checkNotNull(readAbout(root)) { string(R.string.youtube_music_could_not_load_this_content) } }

    /** More of a channel's tab, a playlist or an account list. */
    suspend fun more(token: String): Result<WatchPage> = mixOn(token)?.let { (id, from) -> mix(id, from, more = true) } ?: ask({ session.innerTube.browse(client, continuation = token, setLogin = signedIn) }, ::readPage)

    /** A list, with its first videos. A mix has no such page; [start] is where the way to it began ([MixStart.saved]). */
    suspend fun playlist(id: String, start: String = ""): Result<WatchPage> = if (isMix(id)) mix(id, MixStart.of(start)) else
        ask({ session.innerTube.browse(client, browseId = if (id.startsWith("VL")) id else "VL$id", setLogin = signedIn) }, ::readPage)

    /** The same page, or what [token] continues, for whoever wants more of it than its videos. */
    suspend fun <T> playlist(id: String, token: String?, read: (JsonElement) -> T, params: String? = null): Result<T> =
        ask({ session.innerTube.browse(client, browseId = (if (id.startsWith("VL")) id else "VL$id").takeIf { token == null }, params = params.takeIf { token == null }, continuation = token, setLogin = signedIn) }, read)

    /** Everything under a playing video. */
    suspend fun details(videoId: String): Result<WatchDetails> =
        ask({ session.innerTube.next(client, videoId = videoId) }) { root -> if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", partsOf(root)); KnownHandles.learn(root); checkNotNull(readDetails(root, videoId)) { string(R.string.youtube_music_could_not_load_this_content) } }

    suspend fun moreRelated(token: String): Result<WatchPage> = ask({ session.innerTube.next(client, videoId = null, continuation = token) }, ::readPage)

    /** Comments, their other order, more of them, or the replies to one: each is a token of the page before. */
    suspend fun comments(token: String): Result<WatchComments> = if (token.startsWith(POST_TALK)) postTalk(token.removePrefix(POST_TALK)) else ask({
        suspend fun more() = session.innerTube.next(client, videoId = null, continuation = token)
        // Turned down because of the trials it names: once more without them, and so from now on.
        try { more() } catch (e: InnerTubeHttpException) { if (e.status.value != 400 || tree.off) throw e; tree.off = true; more() }
    }, ::readComments)

    /** The comments of a post are asked for where pages are: first its own page, which names them, then each token of theirs. */
    private suspend fun postTalk(what: String): Result<WatchComments> = session.providerResult {
        val token = if (what.startsWith(POST_PAGE)) site("browse") { put("browseId", POST_DETAIL); put("params", what.removePrefix(POST_PAGE)) }.at("contents").every("continuationItemRenderer").firstNotNullOfOrNull { it.first("continuationCommand")["token"].string } else what
        if (token == null) WatchComments(emptyList()) else readComments(site("browse") { put("continuation", token) }).let { said -> fun own(one: String?) = one?.let { POST_TALK + it }
            // How a new comment under a post is sent is not known, so none is offered.
            said.copy(list = said.list.map { it.copy(repliesToken = own(it.repliesToken)) }, next = own(said.next), sorts = said.sorts.map { it.copy(token = own(it.token)) }, write = null) }
    }.onWatch()
    /** What a channel has on [words]. */
    suspend fun searchIn(id: String, words: String): Result<WatchPage> = session.providerResult { readPage(site("browse") { put("browseId", id); put("params", IN_CHANNEL); put("query", words.trim().take(100)) }.at("contents")) }.onWatch()

    /** The most watched of this week to each of [words] as the site of [country] finds it, one of each in turn. It is asked by nobody in particular, so that no account colours it. */
    suspend fun popular(country: String, words: List<String>, token: String?): Result<WatchPage> = session.providerResult { val place = session.innerTube.locale.copy(gl = country)
        suspend fun weekly(fill: JsonObjectBuilder.() -> Unit) = readPage(siteAs(client, "search", false, alone = true, place = place, fill = fill))
        if (token != null) weekly { put("continuation", token) } else coroutineScope { val all = words.map { async { session.providerResult { weekly { put("query", it); put("params", java.net.URLDecoder.decode(POPULAR_WEEK.params, "UTF-8")) } } } }.awaitAll()
            if (all.all { it.isFailure }) throw all.first().exceptionOrNull()!!; val pages = all.mapNotNull { it.getOrNull() }
            WatchPage(listOf(WatchShelf("", interleaved(pages.map { it.videos }).distinctBy { it.id })), pages.singleOrNull()?.next) } }.onWatch()

    /** Asks YouTube's site itself, as the account that is signed in. */
    internal suspend fun site(what: String, fill: JsonObjectBuilder.() -> Unit): JsonElement = siteAs(client, what, false, fill = fill)
    /** The same as one of YouTube's other apps; [english] for an answer whose words are read and not shown. */
    private suspend fun siteAs(client: YouTubeClient, what: String, english: Boolean, alone: Boolean = false, place: com.metrolist.innertubex.models.YouTubeLocale = session.innerTube.locale, fill: JsonObjectBuilder.() -> Unit): JsonElement {
        val revision = session.authRevision; val account = if (signedIn && !alone) session.innerTube.sessionSnapshot().takeIf { !it.cookie.isNullOrBlank() && !it.sapisid.isNullOrBlank() } else null
        val who = session.json.encodeToJsonElement(client.toContext(place, account?.visitorData ?: session.innerTube.visitorData, account?.dataSyncId))
        val body = buildJsonObject { put("context", if (english) who.inEnglish() else who); fill() }
        val response = session.http.post("${hostOf(client)}/youtubei/v1/$what?prettyPrint=false") { if (account != null) signed(account, client); setBody(TextContent(body.toString(), ContentType.Application.Json)) }
        if (response.status.value >= 400) throw ProviderHttpException(response.status.value)
        val root = session.json.parseToJsonElement(response.bodyAsText()); providerEnvelopeError(root)?.let { throw it }
        check(revision == session.authRevision) { string(R.string.account_changed_while_loading) }; return root
    }

    /** What YouTube's site answers to [what], read by [read]. With [none] an answer that there is no such page (400 or 404) counts as that, and not as a failure. */
    internal suspend fun <T : Any> from(what: String, read: (JsonElement) -> T, none: T? = null, fill: JsonObjectBuilder.() -> Unit): Result<T> = session.providerResult {
        val root = try { site(what, fill) } catch (e: ProviderHttpException) { if (none == null || e.status != 400 && e.status != 404) throw e; null }
        if (root == null) none!! else read(root)
    }.onWatch()
    /** What YouTube Music says, asked by nobody in particular: it is the same for everyone. */
    internal suspend fun <T : Any> music(what: String, read: (JsonElement) -> T, fill: JsonObjectBuilder.() -> Unit): Result<T> = session.providerResult { read(siteAs(YouTubeClient.WEB_REMIX, what, false, alone = true, fill = fill)) }.onWatch()
    /** What was learnt of YouTube's own places while Watch is open. */
    val places = PlacesKept()

    /**
     * Shorts one after another, as YouTube picks them for the account that is signed in; [token] asks for what follows.
     * The first is asked for without naming any, as its own site begins, and says where the row goes on.
     */
    suspend fun shorts(token: String? = null): Result<WatchPage> = session.providerResult {
        suspend fun reel(what: String, fill: JsonObjectBuilder.() -> Unit) = site("reel/$what", fill)
        if (token != null) return@providerResult readShorts(reel("reel_watch_sequence") { put("continuation", token) })
        val first = try { readFirstShort(reel("reel_item_watch") { put("disablePlayerResponse", true); put("inputType", "REEL_WATCH_INPUT_TYPE_SEEDLESS"); put("params", FIRST_SHORTS) }) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        val rest = readShorts(reel("reel_watch_sequence") { put("sequenceParams", first?.next ?: FIRST_SHORTS) })
        WatchPage(listOf(WatchShelf("", (first?.items.orEmpty() + rest.items).distinctBy { it.key })).filter { it.items.isNotEmpty() }, rest.next)
    }.onWatch()

    /** The captions of a video. The site itself hides them from others; the client for headsets is still told. It does not know who asks. */
    suspend fun words(videoId: String): Result<List<WordTrack>> = told(videoId, ::readWordTracks)
    /** How tall its pictures are, by number and as YouTube writes them. */
    suspend fun heights(videoId: String): Result<Map<Int, String>> = told(videoId, ::readHeights)
    /** How many bytes a download of it is, by the same numbers; 0 is its sound alone. */
    suspend fun weights(videoId: String): Result<Map<Int, Long>> = told(videoId, ::readWeights)
    private suspend fun <T> told(videoId: String, read: (JsonElement) -> T): Result<T> = ask({ val headset = YouTubeClient.ANDROID_VR_1_65_10
        val body = buildJsonObject { put("context", session.json.encodeToJsonElement(headset.toContext(session.innerTube.locale, session.innerTube.visitorData, null))); put("videoId", videoId); put("contentCheckOk", true); put("racyCheckOk", true) }
        session.http.post("https://www.youtube.com/youtubei/v1/player?prettyPrint=false") { header("User-Agent", headset.userAgent); session.innerTube.visitorData?.let { header("X-Goog-Visitor-Id", it) }; setBody(TextContent(body.toString(), ContentType.Application.Json)) }
    }, read)
    /** Has the site say what lies over the end of a video; [WatchEndings] takes it from the answer as that passes. */
    suspend fun ending(videoId: String): Result<Unit> = session.providerResult { site("player") { put("videoId", videoId); put("contentCheckOk", true); put("racyCheckOk", true) }; Unit }
    suspend fun spoken(track: WordTrack, to: String?): Result<List<SpokenLine>> = session.providerResult { readSpoken(session.json.parseToJsonElement(session.innerTube.fetchCaptionText(track.asked(to)))) }

    /** What YouTube would finish [typed] with. Asked for without any account; nothing is said when it fails. */
    suspend fun suggestions(typed: String): List<String> {
        if (typed.isBlank()) return emptyList()
        return session.providerResult {
            val answer = session.http.get("$SUGGESTS/complete/search") { parameter("client", "youtube"); parameter("ds", "yt"); parameter("q", typed.trim().take(100)) }
            readSuggestions(session.json, answer.bodyAsText())
        }.getOrDefault(emptyList())
    }
    /** What the account searched for before; without it Riff's own earlier searches stand alone. */
    val past = WatchPast(session, PastKeep(session.appContext))
    suspend fun searched(again: Boolean = false): List<AskedBefore> = past.asked(again)
    /** The videos of the week that were hyped the most, a shelf for each kind: YouTube's own list of them. */
    suspend fun hypeBoard(): Result<WatchPage> = ask({ session.innerTube.browse(client, browseId = HYPE_BOARD, setLogin = signedIn) }) { root -> readPage(root).let { page -> page.copy(shelves = page.shelves.filter { it.title.isNotBlank() && it.items.any { one -> one is WatchVideo } }) } }
    private companion object { const val FIRST_SHORTS = "CA8%3D"; const val HYPE_BOARD = "FEhype_leaderboard"; const val TIME_WATCHED = "SPtime_watched" }
}

/** Before a token of a post's comments, which are asked for elsewhere than a video's; and before what only names the post. */
internal const val POST_TALK = "post:"; internal const val POST_PAGE = "page:"
internal const val POST_DETAIL = "FEpost_detail"
private const val ASKS_AGAIN_MS = 400L
/** YouTube said no and the library threw its page away, which leaves only this complaint. Asking again at once would make it worse. */
internal fun refused(e: Throwable): Boolean = e.message.orEmpty().startsWith("Content-Length mismatch")
/** Whether an answer was lost on its way, and not refused: then the same question may well be answered. */
internal fun brokeOff(e: Exception): Boolean = e !is CancellationException && e !is ProviderHttpException && !refused(e) && (e is IOException || e is SerializationException)

/** YouTube's app for Android. It is only asked for pages its sites do not have. */
private val ANDROID_APP: YouTubeClient by lazy { YouTubeClient.WEB.copy(clientName = "ANDROID", clientId = "3", clientVersion = "20.10.38", userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip") }
private fun JsonElement.inEnglish(): JsonElement { val all = this as? JsonObject ?: return this; val app = all["client"] as? JsonObject ?: return this; return JsonObject(all + ("client" to JsonObject(app + ("hl" to JsonPrimitive("en"))))) }

/** Where YouTube's search field gets its words. */
internal const val SUGGESTS = "https://suggestqueries-clients6.youtube.com"
/** YouTube's name for the search inside a channel. */
private const val IN_CHANNEL = "EgZzZWFyY2jyBgQKAloA"
