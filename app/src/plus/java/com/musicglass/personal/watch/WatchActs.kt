package com.musicglass.personal.watch

import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl
import io.ktor.client.plugins.timeout
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.MutationUnconfirmed
import com.musicglass.personal.ProviderHttpException
import com.musicglass.personal.ProviderSessionManager
import com.musicglass.personal.R
import com.musicglass.personal.providerEnvelopeError
import com.musicglass.personal.string
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Says who asks, as YouTube's own site does. Only ever for YouTube itself. */
internal fun HttpRequestBuilder.signed(account: InnerTube.SessionSnapshot, client: YouTubeClient, page: String? = null) {
    val at = System.currentTimeMillis() / 1000; val site = hostOf(client)
    val hash = MessageDigest.getInstance("SHA-1").digest("$at ${account.sapisid} $site".toByteArray()).joinToString("") { "%02x".format(it) }
    header("User-Agent", client.userAgent); header("X-YouTube-Client-Name", client.clientId); header("X-YouTube-Client-Version", client.clientVersion)
    header("Origin", site); header("X-Origin", site); header("Referer", "$site/"); header("X-Goog-AuthUser", account.authUser)
    // Someone who has several channels says which one is meant, or YouTube takes the first.
    (page ?: account.delegatedSessionId)?.takeIf { it.isNotBlank() }?.let { header("X-Goog-PageId", it) }
    account.visitorData?.let { header("X-Goog-Visitor-Id", it) }; header("Cookie", account.cookie); header("Authorization", "SAPISIDHASH ${at}_$hash")
}

/** The site [client] belongs to: its requests go there, and are signed for it. */
internal fun hostOf(client: YouTubeClient) = when (client.clientName) { "MWEB" -> PHONE_HOST; "WEB_REMIX" -> MUSIC_HOST; else -> SITE }
internal const val MUSIC_HOST = "https://music.youtube.com"
internal const val SITE = "https://www.youtube.com"

/** Whether Watch may change anything at YouTube, always at a tap of the user's. On since 1.0; a build with -PriffWatchActs=false leaves it out. */
internal val watchActs: Boolean get() = BuildConfig.DEBUG || BuildConfig.WATCH_ACTS

/** The words for a failure were written for the music side; here it is YouTube. */
internal fun <T> Result<T>.onWatch(): Result<T> = exceptionOrNull()?.let { e -> val said = e.message; if (refused(e)) Result.failure(IOException(string(R.string.watch_turned_down), e)) else if (e is SerializationException) Result.failure(IOException(string(R.string.youtube_music_could_not_load_this_content).replace("YouTube Music", "YouTube"), e)) else if (said != null && "YouTube Music" in said) Result.failure(IOException(said.replace("YouTube Music", "YouTube"), e)) else null } ?: this

internal enum class Rating { None, Up, Down }
/** A list a video can be put in; [holds] when it is there. */
internal data class SaveList(val id: String, val name: String, val holds: Boolean, val public: Boolean = false)
/** Where YouTube wants to hear that a video is watched, for the sign-in it was given to ([revision]), as the site that asked ([client]) and for the channel YouTube answered as ([page]), when that is not the first one of an account. */
internal class SeenTicket(val began: String, val went: String?, val mark: String, val revision: Int, val client: YouTubeClient, val at: Long, val page: String? = null)

/** The AI thinks its whole answer out before it sends any of it. */
private const val ASKING = "get_panel"
internal const val HYPE_PANEL = "PAhype_info_panel"
private const val ANSWER_MS = 60_000L

/**
 * Changes at YouTube, in the name of the account that is signed in and only when the user asked for exactly that. Nothing
 * is tried twice by itself: when no answer comes, it is said so, for a comment must not be there two times.
 * [allowed]: whether anything may be changed at all; what Listen has always done does not wait for [watchActs].
 */
internal class WatchActs(private val session: ProviderSessionManager, private val allowed: Boolean = watchActs) {
    private val client = YouTubeClient.WEB

    private fun account(): InnerTube.SessionSnapshot {
        check(allowed && session.signedIn) { string(R.string.watch_sign_in_first) }
        return session.innerTube.sessionSnapshot().also { check(!it.cookie.isNullOrBlank() && !it.sapisid.isNullOrBlank()) { string(R.string.sign_in_again) } }
    }
    /** [changes] when something is different at YouTube afterwards: then no answer is not the same as no. */
    internal suspend fun <T> send(path: String, changes: Boolean, fill: JsonObjectBuilder.() -> Unit, client: YouTubeClient = this.client, read: (JsonElement) -> T): Result<T> = session.providerResult {
        val account = account(); val revision = session.authRevision
        val body = buildJsonObject { put("context", session.json.encodeToJsonElement(client.toContext(account.locale, account.visitorData, account.dataSyncId))); fill() }
        val response = try { session.http.post("${hostOf(client)}/youtubei/v1/$path?prettyPrint=false") { signed(account, client); if (path == ASKING) timeout { requestTimeoutMillis = ANSWER_MS; socketTimeoutMillis = ANSWER_MS }; setBody(TextContent(body.toString(), ContentType.Application.Json)) } }
            catch (e: IOException) { throw if (changes) MutationUnconfirmed(string(R.string.watch_not_confirmed)) else e }
        if (response.status.value >= 400) throw ProviderHttpException(response.status.value)
        val root = session.json.parseToJsonElement(response.bodyAsText())
        providerEnvelopeError(root)?.let { throw it }
        check(revision == session.authRevision) { string(R.string.account_changed_while_saving) }
        read(root)
    }.onWatch()
    /** Puts the list [id], which somebody else made, among the account's own ones, or takes it out from there. YouTube does so with its like. */
    suspend fun keepList(id: String, on: Boolean): Result<Unit> = send(if (on) "like/like" else "like/removelike", true, { putJsonObject("target") { put("playlistId", id) } }) { root -> accepted(root.every("status").none { it.string == "STATUS_FAILED" }) }
    internal fun accepted(ok: Boolean) = check(ok) { string(R.string.watch_not_accepted) }

    suspend fun rate(videoId: String, to: Rating): Result<Unit> = send(when (to) { Rating.Up -> "like/like"; Rating.Down -> "like/dislike"; Rating.None -> "like/removelike" }, true, { putJsonObject("target") { put("videoId", videoId) } }) {}
    /** The Hype button of a video as the account sees it: YouTube's large site has none, the one for phones does. Null where there is none. */
    suspend fun hypeOffer(videoId: String): Result<HypeOffer?> = send("next", false, { put("videoId", videoId) }, PHONE_SITE) { root -> readHypeOffer(root).also { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "hype offer=${it != null} open=${it?.open} asks=${it?.ask != null} gives=${it?.give != null} " + hypeShape(root)) } }
    /** A panel about a video's hype, with the way to give points when the account may. */
    suspend fun hypePanel(ask: HypeAsk): Result<HypePanel> = send(ASKING, false, { ask.body.forEach { (name, value) -> put(name, value) } }, if (ask.phone) PHONE_SITE else client) { root ->
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "hype panel phone=${ask.phone} gives=${givesHype(root) != null} asks=${asksHype(root) != null} " + hypeShape(root))
        checkNotNull(readHype(root, ask.phone)) { string(R.string.youtube_music_could_not_load_this_content) } }
    /** Gives a video points: with the command YouTube sent, to the site it came from. */
    suspend fun hype(give: HypeCommand): Result<Unit> = send(give.path, true, { give.body.forEach { (name, value) -> put(name, value) } }, if (give.phone) PHONE_SITE else client) { root ->
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "hype given " + hypeShape(root)); accepted(root.first("actionResult")["status"].string.let { it == null || it == DONE }) }
    suspend fun subscribe(channelId: String, on: Boolean): Result<Unit> = send(if (on) "subscription/subscribe" else "subscription/unsubscribe", true, { putJsonArray("channelIds") { add(channelId) } }) {}

    /** The user's lists, and which of them hold [videoId]. */
    suspend fun lists(videoId: String): Result<List<SaveList>> = send("playlist/get_add_to_playlist", false, { putJsonArray("videoIds") { add(videoId) }; put("excludeWatchLater", false) }, read = ::readSaveLists)
    suspend fun save(listId: String, videoId: String, on: Boolean): Result<Unit> = send("browse/edit_playlist", true, { put("playlistId", listId); putJsonArray("actions") { addJsonObject {
        if (on) { put("action", "ACTION_ADD_VIDEO"); put("addedVideoId", videoId) } else { put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID"); put("removedVideoId", videoId) } } } }) { accepted(it["status"].string == DONE) }
    /** @return the id of the new list. */
    suspend fun makeList(name: String, privacy: String, videoId: String?): Result<String> = makeList(name, privacy, listOfNotNull(videoId))
    suspend fun makeList(name: String, privacy: String, videos: List<String>): Result<String> = send("playlist/create", true, { put("title", name.trim().take(NAME_LONGEST)); put("privacyStatus", privacy); if (videos.isNotEmpty()) putJsonArray("videoIds") { videos.forEach { add(it) } } }) {
        checkNotNull(it["playlistId"].string) { string(R.string.watch_not_accepted) } }

    /** [params] came with the page of comments. The comment as YouTube shows it, when it sends it back. */
    suspend fun comment(params: String, text: String): Result<WatchComment?> = send("comment/create_comment", true, { put("createCommentParams", params); put("commentText", text) }, read = ::written)
    suspend fun reply(params: String, text: String): Result<WatchComment?> = send("comment/create_comment_reply", true, { put("createReplyParams", params); put("commentText", text) }, read = ::written)
    /** Other words for a comment or a reply of one's own. */
    suspend fun reword(comment: WatchComment, text: String): Result<Unit> = comment.editParams.let { params -> if (params == null) Result.failure(IllegalStateException(string(R.string.watch_not_accepted))) else
        send(if (comment.answer) "comment/update_comment_reply" else "comment/update_comment", true, { put(if (comment.answer) "updateReplyParams" else "updateCommentParams", params); put(if (comment.answer) "replyText" else "commentText", text) }) { root -> accepted(root["actionResult"]["status"].string.let { it == null || it == DONE }) } }
    private fun written(root: JsonElement): WatchComment? { accepted(root["actionResult"]["status"].string.let { it == null || it == DONE }); return readComments(root).list.firstOrNull() }
    /** Likes a comment, votes in a poll, or takes that back: [action] is the one that came with the comment or the choice. */
    suspend fun act(action: String): Result<Unit> = send("comment/perform_comment_action", true, { putJsonArray("actions") { add(action) } }) { root -> accepted(root["actionResults"].list.firstOrNull()["status"].string.let { it == null || it == DONE }) }

    /** The post that [params] name, on its own page, as the account sees it: some lists bring it without what a like needs. */
    suspend fun post(params: String): Result<WatchPost?> = send("browse", false, { put("browseId", POST_DETAIL); put("params", params) }) { root -> readPage(root).items.filterIsInstance<WatchPost>().firstOrNull() }

    /** The chat as the account sees it: with it comes what is needed to write in it. */
    suspend fun chat(token: String): Result<ChatPart> = send("live_chat/get_live_chat", false, { put("continuation", token) }) { readChat(it) ?: ChatPart(emptyList(), emptySet(), null, 0) }
    suspend fun say(params: String, text: String, faces: ChatFaces? = null): Result<ChatLine?> = send("live_chat/send_message", true, { put("params", params); put("clientMessageId", UUID.randomUUID().toString()); putJsonObject("richMessage") { putJsonArray("textSegments") { chatSegments(text, faces) } } }) { root ->
        // Slow mode, members only and the like are said in the answer.
        words(root.first("liveChatTextActionsErrorMessageRenderer")["errorMessage"]).takeIf { it.isNotBlank() }?.let { error(it) }
        root["actions"].list.firstNotNullOfOrNull { it["addChatItemAction"]["item"]?.let(::readLine) } }

    /** Asks YouTube's AI [question] about a video. It says nothing until it has thought it all out. */
    suspend fun ask(videoId: String, question: String): Result<String> = send(ASKING, false, { put("continuation", askToken(videoId, question)) }) { root ->
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "ask " + listOf("youChatItemViewModel", "chatItemViewModel", "basicContentViewModel", "youChatErrorViewModel").joinToString { "$it=${root.every(it).size}" } + " words=${readAnswer(root).length}")
        readAnswer(root).ifBlank { error(string(R.string.watch_ask_none)) } }

    suspend fun notWanted(token: String): Result<Unit> = send("feedback", true, { putJsonArray("feedbackTokens") { add(token) }; put("isFeedbackTokenUnencrypted", false); put("shouldMerge", false) }) { root -> accepted(root["feedbackResponses"].list.firstOrNull()["isProcessed"].string != "false") }

    /** Uses one of the commands that came with the account's history: takes an entry out, clears it all, pauses it or lets it go on. Only a clear yes counts. */
    suspend fun past(token: String): Result<Unit> = send("feedback", true, { putJsonArray("feedbackTokens") { add(token) }; put("isFeedbackTokenUnencrypted", false); put("shouldMerge", false) }) { root ->
        val said = root["feedbackResponses"].list.firstOrNull()["isProcessed"].string; if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "history changed answers=${root["feedbackResponses"].list.size} processed=$said"); accepted(said == "true") }

    /**
     * Where the account's history at YouTube wants to hear of a video. YouTube says so only to a player that names its own
     * number ([stamp]); without it the answer is that the page must be loaded again. The phone's site is asked when the large one says nothing.
     */
    suspend fun ticket(videoId: String, stamp: Int): Result<SeenTicket> {
        suspend fun from(site: YouTubeClient): Result<SeenTicket?> = send("player", false, { put("videoId", videoId); put("contentCheckOk", true); put("racyCheckOk", true)
            putJsonObject("playbackContext") { putJsonObject("contentPlaybackContext") { put("html5Preference", "HTML5_PREF_WANTS"); put("signatureTimestamp", stamp) } } }, site) { root ->
            val began = root["playbackTracking"]["videostatsPlaybackUrl"]["baseUrl"].string; val went = root["playbackTracking"]["videostatsWatchtimeUrl"]["baseUrl"].string
            if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "history player site=${site.clientName} says=${root["playabilityStatus"]["status"].string?.take(24)} began=${began != null} went=${went != null}")
            // Someone may have several channels. The answer names whose it is, "channel||person" or "person||": it has to be the one that is signed in here.
            val who = root["responseContext"]["mainAppWebResponseContext"]["datasyncId"].string?.split("||").orEmpty().filter { it.isNotBlank() }; val mine = session.innerTube.sessionSnapshot().dataSyncId?.substringBefore("||")?.takeIf { it.isNotBlank() }
            if (who.isNotEmpty() && mine != null && who.first() != mine) { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "history player answers for another channel"); error(string(R.string.watch_not_accepted)) }
            began?.let { ours(it.toHttpUrlOrNull()); SeenTicket(it, went, String(CharArray(16) { MARKS[Random.nextInt(MARKS.length)] }), session.authRevision, site, System.currentTimeMillis(), who.firstOrNull()?.takeIf { who.size > 1 }) } }
        val first = from(client); if (first.isFailure || first.getOrNull() != null) return first.mapCatching { it!! }
        return from(PHONE_SITE).mapCatching { checkNotNull(it) { string(R.string.watch_not_accepted) } }
    }
    /** The video began: this puts it in the history. */
    suspend fun begun(ticket: SeenTicket, atMs: Long): Result<Unit> = tell(ticket.began, ticket) { setQueryParameter("cmt", seconds(atMs)) }
    /** A [part] of it was seen; [last] when it was left after that. */
    suspend fun went(ticket: SeenTicket, part: SeenPart, lengthMs: Long, last: Boolean): Result<Unit> = tell(ticket.went ?: return Result.success(Unit), ticket) {
        setQueryParameter("st", seconds(part.fromMs)); setQueryParameter("et", seconds(part.toMs)); setQueryParameter("cmt", seconds(part.toMs)); setQueryParameter("len", seconds(lengthMs)); if (last) setQueryParameter("final", "1") }
    private fun seconds(ms: Long) = String.format(java.util.Locale.ROOT, "%.3f", ms / 1000.0)
    /** What is sent there carries the account: nowhere but YouTube. */
    private fun ours(url: HttpUrl?): HttpUrl { check(url != null && url.isHttps && (url.host == "youtube.com" || url.host.endsWith(".youtube.com"))) { "history address" }; return url }
    private suspend fun tell(address: String, ticket: SeenTicket, more: HttpUrl.Builder.() -> Unit): Result<Unit> = session.providerResult {
        val account = account(); val url = ours(address.toHttpUrlOrNull()); check(ticket.revision == session.authRevision) { string(R.string.account_changed_while_saving) }
        // YouTube's own site sends them to itself, not to the place that is named for others.
        val full = url.newBuilder().apply { if (url.host == "s.youtube.com") host("www.youtube.com"); setQueryParameter("ver", "2"); setQueryParameter("cpn", ticket.mark); setQueryParameter("el", "detailpage"); setQueryParameter("c", ticket.client.clientName); setQueryParameter("cver", ticket.client.clientVersion)
            setQueryParameter("rt", seconds((System.currentTimeMillis() - ticket.at).coerceAtLeast(0)))
            // Several accounts share the cookies. YouTube's own player names the one it means in the address of every report; without that the first one gets it.
            setQueryParameter("authuser", account.authUser.ifBlank { "0" }); (ticket.page ?: account.delegatedSessionId)?.takeIf { it.isNotBlank() }?.let { setQueryParameter("pageid", it) }; more() }.build()
        val response = session.http.get(full.toString()) { signed(account, client, ticket.page) }
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "history told ${full.encodedPath.substringAfterLast('/')} status=${response.status.value}")
        if (response.status.value >= 400) throw ProviderHttpException(response.status.value)
    }

    /** Takes one search out of the account's history, with the [address] that stands for it at YouTube's site; [page] is the channel it belongs to, when that is not the first one. */
    suspend fun forgetSearch(address: String, page: String? = null): Result<Unit> = session.providerResult {
        val account = account(); val url = ours(SITE.toHttpUrlOrNull()?.resolve(address))
        val response = try { session.http.get(url.toString()) { signed(account, client, page) } } catch (_: IOException) { throw MutationUnconfirmed(string(R.string.watch_not_confirmed)) }
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "searches forgotten status=${response.status.value}")
        if (response.status.value >= 400) throw ProviderHttpException(response.status.value)
    }.onWatch()

    private companion object { const val DONE = "STATUS_SUCCEEDED"; const val NAME_LONGEST = 150; const val MARKS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_" }
}

internal fun readSaveLists(root: JsonElement): List<SaveList> = root.every("playlistAddToOptionRenderer").mapNotNull { row -> SaveList(row["playlistId"].string ?: return@mapNotNull null, words(row["title"]), row["containsSelectedVideos"].string == "ALL", row["privacy"].string == "PUBLIC") }

/**
 * What the user changed just now, shown at once and taken back when YouTube says no. The pages themselves were read
 * before and know nothing of it.
 */
@Stable internal class WatchMine(private val acts: WatchActs, private val scope: CoroutineScope, private val notice: (String) -> Unit) {
    val ratings = mutableStateMapOf<String, Rating>()
    val follows = mutableStateMapOf<String, Boolean>()
    /** The user's own comments: the new words of one, and those that are gone. */
    val reworded = mutableStateMapOf<String, String>()
    val removed = mutableStateMapOf<String, Boolean>()
    suspend fun reword(comment: WatchComment, text: String): Boolean = gate.withLock { acts.reword(comment, text) }.onSuccess { reworded[comment.id] = text }.onFailure { notice(it.message.orEmpty()) }.isSuccess
    fun remove(comment: WatchComment) { val action = comment.deleteAction ?: return; change(removed, comment.id, true, null) { acts.act(action) } }
    /** Comments, by id. */
    val liked = mutableStateMapOf<String, Boolean>()
    /** "list|video": taken out of a list, or put in it. */
    val saved = mutableStateMapOf<String, Boolean>()
    // One after another, so that a like and its undoing arrive in the order they were tapped.
    private val gate = Mutex()

    private fun <K : Any, V : Any> change(all: MutableMap<K, V>, key: K, to: V, was: V?, done: () -> Unit = {}, ask: suspend () -> Result<Unit>) {
        all[key] = to
        scope.launch { gate.withLock { ask() }.onSuccess { done() }.onFailure { if (all[key] == to) { if (was == null) all.remove(key) else all[key] = was }; notice(it.message.orEmpty()) } }
    }
    fun rating(details: WatchDetails?): Rating = details?.let { ratings[it.video.id] ?: it.rating } ?: Rating.None
    fun rate(details: WatchDetails, to: Rating) = change(ratings, details.video.id, to, rating(details)) { acts.rate(details.video.id, to) }
    /** Whoever is followed anew starts with a bell of YouTube's choosing, so what was known of it no longer counts. */
    fun follow(channel: WatchChannel, on: Boolean) { levels.remove(channel.id); told.remove(channel.id); change(follows, channel.id, on, follows[channel.id] ?: channel.subscribed) { acts.subscribe(channel.id, on) } }
    /** YouTube's bells, by channel: what each was set to here, and what YouTube said of them when it was asked. */
    val levels = mutableStateMapOf<String, BellLevel>()
    val told = mutableStateMapOf<String, YouTubeBell>()
    fun ring(channel: WatchChannel, to: BellLevel) { val way = bellOf(channel)?.ways?.get(to) ?: return; change(levels, channel.id, to, levelOf(channel)) { acts.tellSite(way) } }
    /** Lists of others, by id: whether the account keeps them. */
    val keeps = mutableStateMapOf<String, Boolean>()
    fun keep(id: String, on: Boolean, done: () -> Unit = {}) = change(keeps, id, on, !on, done) { acts.keepList(id, on) }
    fun like(comment: WatchComment) { val on = !(liked[comment.id] ?: comment.liked); val action = (if (on) comment.likeAction else comment.unlikeAction) ?: return; if (on) disliked[comment.id] = false; change(liked, comment.id, on, !on) { acts.act(action) } }
    fun likes(post: WatchPost): Boolean = liked[post.key] ?: post.liked
    /** Likes a post, or takes that back. Where its list did not bring the way to do so, its own page is asked for it first. */
    fun like(post: WatchPost) { val on = !likes(post); fun way(of: WatchPost?) = if (on) of?.likeAction else of?.unlikeAction
        change(liked, post.key, on, !on) { val action = way(post) ?: post.talkToken?.removePrefix(POST_TALK)?.takeIf { it.startsWith(POST_PAGE) }?.let { way(acts.post(it.removePrefix(POST_PAGE)).getOrNull()) }
            if (action == null) Result.failure(IllegalStateException(string(R.string.watch_like_closed))) else acts.act(action) } }
    val disliked = mutableStateMapOf<String, Boolean>()
    fun dislike(comment: WatchComment) { val on = !(disliked[comment.id] ?: comment.disliked); val action = (if (on) comment.dislikeAction else comment.undislikeAction) ?: return; if (on) liked[comment.id] = false; change(disliked, comment.id, on, !on) { acts.act(action) } }
    /** Polls, by the post they hang on: which choice has the vote, -1 for none. */
    val votes = mutableStateMapOf<String, Int>()
    fun poll(post: WatchPost): WatchPoll? = post.poll?.let { poll -> votes[post.id]?.let(poll::chose) ?: poll }
    /** Votes for the choice [at], moves the vote there, or takes it back from there. A quiz takes only a first answer. */
    fun vote(post: WatchPost, at: Int) { val poll = poll(post) ?: return; val one = poll.choices.getOrNull(at) ?: return; if (poll.quiz && poll.voted) return
        val action = (if (one.chosen) one.unvote else one.vote) ?: return; change(votes, post.id, if (one.chosen) -1 else at, poll.chosen) { acts.act(action) } }
    fun save(listId: String, videoId: String, on: Boolean, done: () -> Unit = {}) = change(saved, "$listId|$videoId", on, !on, done) { acts.save(listId, videoId, on) }
}
