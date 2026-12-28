package com.musicglass.personal.watch

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import com.musicglass.personal.string
import com.musicglass.personal.R
import com.metrolist.innertubex.models.YouTubeClient
import com.musicglass.personal.artworkHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** SponsorBlock answers for every video whose name begins alike, so it never learns which one plays. The rest is dropped here. */
internal fun readParts(json: JsonElement, videoId: String): List<VideoPart> = json.jsonArray.map { it.jsonObject }.filter { it["videoID"]?.jsonPrimitive?.contentOrNull == videoId }
    .flatMap { it["segments"]?.jsonArray.orEmpty() }.mapNotNull { entry ->
        val part = entry.jsonObject; val kind = PartKind.entries.firstOrNull { it.key == part["category"]?.jsonPrimitive?.contentOrNull } ?: return@mapNotNull null
        val times = part["segment"]?.jsonArray?.mapNotNull { it.jsonPrimitive.doubleOrNull } ?: return@mapNotNull null
        if (times.size < 2 || times[0] < 0 || times[1] < times[0] || kind != PartKind.Best && times[1] - times[0] < SHORTEST_S) return@mapNotNull null
        VideoPart(part["UUID"]?.jsonPrimitive?.contentOrNull ?: "${kind.key}:${times[0]}", kind, (times[0] * 1000).toLong(), (times[1] * 1000).toLong())
    }.sortedBy { it.startMs }
private const val SHORTEST_S = .5

internal class VideoVotes(val likes: Long, val dislikes: Long)
/** The name viewers gave a video at DeArrow; "" keeps its own. A ">" there only keeps a word's capitals. */
internal fun readTitle(json: JsonElement, videoId: String): String { val best = json.jsonObject[videoId]?.jsonObject?.get("titles")?.jsonArray?.firstOrNull()?.jsonObject ?: return ""
    fun yes(name: String) = best[name]?.jsonPrimitive?.contentOrNull == "true"
    if (yes("original") || !yes("locked") && (best["votes"]?.jsonPrimitive?.longOrNull ?: -1) < 0) return ""
    return best["title"]?.jsonPrimitive?.contentOrNull.orEmpty().replace(KEPT_WORD, "$1").trim() }
private val KEPT_WORD = Regex("(^|\\s)>(?=\\S)")
private val PART_ID = Regex("[0-9a-fA-F-]{16,80}")

/** Titles by viewers for the videos on the screen, asked for once each while Riff runs. */
internal class ViewerTitles(private val extras: WatchExtras) {
    private val known = mutableStateMapOf<String, String>(); private val few = Semaphore(4)
    fun of(id: String): String? = known[id]?.ifEmpty { null }
    suspend fun learn(id: String) { if (id in known) return; few.withPermit { if (id in known) return; extras.title(id)?.let { if (known.size > MOST) known.clear(); known[id] = it } } }
    companion object { private const val MOST = 2_000; val shared by lazy { ViewerTitles(WatchExtras.shared) } }
}

/** Whose the videos of a list are that came without it, as Shorts do in the history; asked for once each while Riff runs. */
internal object MakerNames { private val known = mutableStateMapOf<String, String>(); private val few = Semaphore(2); private const val MOST = 500
    fun of(id: String): String? = known[id]?.ifEmpty { null }
    suspend fun learn(id: String, extras: WatchExtras) { if (id in known) return; few.withPermit { if (id in known) return; extras.maker(id)?.let { if (known.size > MOST) known.clear(); known[id] = it } } } }

/** An answer of another shape than these services give counts as none. */
private inline fun <T> orNull(read: () -> T): T? = try { read() } catch (_: IllegalArgumentException) { null }

/** Two public services that know more of a video than YouTube tells. No sign-in, no cookies, nothing about the user; without them the video just plays. */
internal class WatchExtras(private val sponsorBlock: HttpUrl = "https://sponsor.ajay.app/".toHttpUrl(), private val dislikes: HttpUrl = "https://returnyoutubedislikeapi.com/".toHttpUrl(), private val youTube: HttpUrl = "https://www.youtube.com/".toHttpUrl(),
    private val client: OkHttpClient = artworkHttpClient.newBuilder().apply { interceptors().clear() }.cookieJar(CookieJar.NO_COOKIES).followRedirects(false).callTimeout(8, TimeUnit.SECONDS).build()) {
    fun partsAddress(videoId: String): HttpUrl = sponsorBlock.newBuilder().addPathSegments("api/skipSegments/${prefixOf(videoId)}")
        .addQueryParameter("categories", PartKind.entries.joinToString(",", "[", "]") { "\"${it.key}\"" }).addQueryParameter("actionTypes", "[\"skip\",\"poi\"]").build()
    /** Null when the service did not answer. */
    suspend fun parts(videoId: String): List<VideoPart>? = ask(partsAddress(videoId))?.let { said -> orNull { readParts(said, videoId) } }
    /** Thanks whoever marked [part]: SponsorBlock counts how often a part was passed over. It hears of no video and no user. */
    suspend fun passed(part: VideoPart) { if (!PART_ID.matches(part.id)) return
        val url = sponsorBlock.newBuilder().addPathSegments("api/viewedVideoSponsorTime").addQueryParameter("UUID", part.id).build()
        try { runInterruptible(Dispatchers.IO) { client.newCall(Request.Builder().url(url).post(ByteArray(0).toRequestBody()).build()).execute().close() } } catch (e: CancellationException) { throw e } catch (_: IOException) { } }
    /** A title viewers wrote, "" when there is none and null when the service did not answer. */
    suspend fun title(videoId: String): String? = ask(sponsorBlock.newBuilder().addPathSegments("api/branding/${prefixOf(videoId)}").build())?.let { said -> orNull { readTitle(said, videoId) } }
    suspend fun votes(videoId: String): VideoVotes? { val all = ask(dislikes.newBuilder().addPathSegment("votes").addQueryParameter("videoId", videoId).build()) as? JsonObject ?: return null
        fun count(name: String) = (all[name] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0 }
        return VideoVotes(count("likes") ?: 0, count("dislikes") ?: return null) }

    /** Live chat is read without an account. The library has no request for it. */
    suspend fun chat(token: String): Result<ChatPart> = try { runInterruptible(Dispatchers.IO) {
        val web = YouTubeClient.WEB; val body = buildJsonObject { putJsonObject("context") { putJsonObject("client") { put("clientName", web.clientName); put("clientVersion", web.clientVersion); put("hl", "en") } }; put("continuation", token) }
        client.newCall(Request.Builder().url(youTube.newBuilder().addPathSegments("youtubei/v1/live_chat/get_live_chat").addQueryParameter("prettyPrint", "false").build()).header("User-Agent", web.userAgent).post(body.toString().toRequestBody("application/json".toMediaType())).build()).execute().use { answer ->
            if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
            // An answer without a chat in it: the broadcast has ended.
            Result.success(readChat(Json.parseToJsonElement(answer.peekBody(LARGEST).string())) ?: ChatPart(emptyList(), emptySet(), null, 0)) } } }
        catch (e: CancellationException) { throw e } catch (_: IOException) { Result.failure(IOException(string(R.string.youtube_music_could_not_load_this_content))) } catch (e: IllegalArgumentException) { Result.failure(e) }

    /** The summary YouTube shows whoever is not signed in; an account is not always given it. Null when there is none. */
    suspend fun summary(videoId: String): String? = try { runInterruptible(Dispatchers.IO) {
        val web = YouTubeClient.WEB; val body = buildJsonObject { putJsonObject("context") { putJsonObject("client") { put("clientName", web.clientName); put("clientVersion", web.clientVersion); put("hl", java.util.Locale.getDefault().language) } }; put("videoId", videoId) }
        client.newCall(Request.Builder().url(youTube.newBuilder().addPathSegments("youtubei/v1/next").addQueryParameter("prettyPrint", "false").build()).header("User-Agent", web.userAgent).post(body.toString().toRequestBody("application/json".toMediaType())).build()).execute().use { answer ->
            if (answer.isSuccessful) readSummary(Json.parseToJsonElement(answer.peekBody(LARGEST).string())).ifBlank { null } else null } } }
        catch (e: CancellationException) { throw e } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }

    /** What the comments of a video are about. Only YouTube's phone apps are told; [token] is the one that opens the comments. */
    suspend fun topics(token: String, channelId: String, videoId: String): List<CommentTopic> = post("next", "IOS", IOS_VERSION, IOS_AGENT) { put("continuation", token); putJsonObject("formData") { putJsonObject("commentsFilterFormData") { putJsonObject("commentsTopicParams") { put("channelId", channelId); put("videoId", videoId) } } } }?.let(::readTalkTopics).orEmpty()
    /** The comments of a video that name a moment of it. Only the phone apps are told of these, too. Null when no answer came. */
    suspend fun timed(token: String): List<WatchComment>? = post("next", "IOS", IOS_VERSION, IOS_AGENT) { put("continuation", token); putJsonObject("formData") { putJsonObject("commentsFilterFormData") { putJsonObject("commentsFilter") { put("sortBy", "SORT_BY_TIMED") } } } }?.let(::readTimed)
    suspend fun hype(params: String): HypePanel? = YouTubeClient.WEB.let { web -> post("get_panel", web.clientName, web.clientVersion, web.userAgent) { put("panelId", HYPE_PANEL); put("params", params) } }?.let(::readHype)
    /**
     * The newest videos of a channel, from the list YouTube makes for news readers. It answers "nothing new" when it is asked with the marks of
     * the last time. That list is at times not there for anyone; then the channel's own list of videos is read, which tells no times.
     */
    suspend fun uploads(bell: Bell): Look = try { val url = youTube.newBuilder().addPathSegments("feeds/videos.xml").addQueryParameter("channel_id", bell.id).build(); var gone = false
        val said = runInterruptible(Dispatchers.IO) { client.newCall(Request.Builder().url(url).header("User-Agent", YouTubeClient.WEB.userAgent).apply { bell.tag?.let { header("If-None-Match", it) }; bell.changed?.let { header("If-Modified-Since", it) } }.build()).execute().use { answer -> when {
            answer.code == 304 -> Look.Same; answer.code == 403 || answer.code == 429 -> Look.Refused; answer.isSuccessful -> Look.Found(readUploads(answer.peekBody(DRAWING_LARGEST).string()), answer.header("ETag"), answer.header("Last-Modified")); else -> { gone = true; Look.Missed } } } }
        if (gone || said is Look.Found && said.uploads.isEmpty()) listed(bell) else said } catch (e: CancellationException) { throw e } catch (_: IOException) { Look.Missed }
    private suspend fun listed(bell: Bell): Look = YouTubeClient.WEB.let { web -> post("browse", web.clientName, web.clientVersion, web.userAgent) { put("browseId", "VLUULF" + bell.id.removePrefix("UC")) } }?.let(::readPage)?.videos.orEmpty().filter { !it.upcoming }.take(LISTED).map { Upload(it.id, it.title, 0L, it.short) }.let { if (it.isEmpty()) Look.Missed else Look.Found(it, null, null) }
    /** Whether a new video is there to be watched, live now, or still to begin. What is not told counts as there. */
    suspend fun kindOf(videoId: String): UploadKind { val root = YouTubeClient.WEB.let { web -> post("player", web.clientName, web.clientVersion, web.userAgent) { put("videoId", videoId) } }; val video = root["videoDetails"]
        return if (video["isUpcoming"].string == "true" || root.at("playabilityStatus", "status").string == "LIVE_STREAM_OFFLINE") UploadKind.Waits else if (video["isLive"].string == "true" || root.first("liveBroadcastDetails")["isLiveNow"].string == "true") UploadKind.Live else UploadKind.Video }
    /** Whether a video is still there for everyone; null when nobody answered. One that may not be shown elsewhere (401) is there. */
    suspend fun there(videoId: String): Boolean? = try { runInterruptible(Dispatchers.IO) { client.newCall(Request.Builder().url(youTube.newBuilder().addPathSegment("oembed").addQueryParameter("url", "https://www.youtube.com/watch?v=$videoId").addQueryParameter("format", "json").build()).header("User-Agent", YouTubeClient.WEB.userAgent).build()).execute().use { when (it.code) { in 200..299, 401 -> true; 400, 403, 404 -> false; else -> null } } } }
        catch (e: CancellationException) { throw e } catch (_: IOException) { null }
    /** What the channel of a video is called; null when nobody answered. */
    suspend fun maker(videoId: String): String? = ask(youTube.newBuilder().addPathSegment("oembed").addQueryParameter("url", "https://www.youtube.com/watch?v=$videoId").addQueryParameter("format", "json").build())?.let { it["author_name"].string.orEmpty() }
    /** The channel a handle belongs to. */
    suspend fun channelOf(handle: String): String? = channelAt("@" + handle.removePrefix("@"))
    /** The channel whose page is at [path] of YouTube. */
    suspend fun channelAt(path: String): String? { if (path.startsWith("@")) KnownHandles.of(path)?.let { return it }
        // A handle can stand for an address with a name of its own: YouTube then answers with that address, which has to be asked in turn (owner, 28 December: "couldn't be found").
        var at = "https://www.youtube.com/$path"; repeat(WAYS_MOST) { val said = web("navigation/resolve_url") { put("url", at) } ?: return null
            said.first("browseEndpoint")["browseId"].string?.takeIf { it.startsWith("UC") }?.let { return it }
            val next = said.first("urlEndpoint")["url"].string?.toHttpUrlOrNull()?.takeIf { it.isHttps && (it.host == "youtube.com" || it.host.endsWith(".youtube.com")) }?.toString(); if (next == null || next == at) return null; at = next }
        return null }
    /** One of YouTube's drawings that move, as text; from its own place for them and nowhere else. */
    suspend fun drawing(address: String): String? { val url = address.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host == DRAWINGS && it.encodedPath.endsWith(".json") } ?: return null
        return try { runInterruptible(Dispatchers.IO) { client.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.peekBody(DRAWING_LARGEST).string() else null } } } catch (e: CancellationException) { throw e } catch (_: IOException) { null } }
    /** Asks YouTube's site without anyone's name. Null when it does not answer. */
    internal suspend fun web(path: String, fill: JsonObjectBuilder.() -> Unit): JsonElement? = YouTubeClient.WEB.let { web -> post(path, web.clientName, web.clientVersion, web.userAgent, fill) }
    /** The form for reporting a video. It comes with the whole page for YouTube's phone app, which is long: only the form is read out of it. */
    suspend fun reportForm(videoId: String): JsonElement? = said("next", "IOS", IOS_VERSION, IOS_AGENT, PHONE_LARGEST, client.newBuilder().callTimeout(25, TimeUnit.SECONDS).build()) { put("videoId", videoId) }?.let { cutOut(it, "reportFormModalRenderer") }?.let { try { Json.parseToJsonElement(it) } catch (_: IllegalArgumentException) { null } }
    private suspend fun post(path: String, name: String, version: String, agent: String, fill: JsonObjectBuilder.() -> Unit): JsonElement? = said(path, name, version, agent, LARGEST, client, fill)?.let { try { Json.parseToJsonElement(it) } catch (_: IllegalArgumentException) { null } }
    private suspend fun said(path: String, name: String, version: String, agent: String, most: Long, by: OkHttpClient, fill: JsonObjectBuilder.() -> Unit): String? = try { runInterruptible(Dispatchers.IO) {
        val body = buildJsonObject { putJsonObject("context") { putJsonObject("client") { put("clientName", name); put("clientVersion", version); put("hl", java.util.Locale.getDefault().language) } }; fill() }
        by.newCall(Request.Builder().url(youTube.newBuilder().addPathSegments("youtubei/v1/$path").addQueryParameter("prettyPrint", "false").build()).header("User-Agent", agent).post(body.toString().toRequestBody("application/json".toMediaType())).build()).execute().use { answer ->
            if (answer.isSuccessful) answer.peekBody(most).string() else null } } }
        catch (e: CancellationException) { throw e } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }

    private suspend fun ask(url: HttpUrl): JsonElement? = try { runInterruptible(Dispatchers.IO) { client.newCall(Request.Builder().url(url).build()).execute().use { answer ->
        if (answer.isSuccessful) Json.parseToJsonElement(answer.peekBody(LARGEST).string()) else null } } }
        catch (e: CancellationException) { throw e } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    companion object { private const val LARGEST = 4L * 1024 * 1024; private const val PHONE_LARGEST = 16L * 1024 * 1024; private const val DRAWING_LARGEST = 1024L * 1024; private const val LISTED = 15; private const val WAYS_MOST = 3; private const val DRAWINGS = "www.gstatic.com"; private const val IOS_VERSION = "20.51.3"; private const val IOS_AGENT = "com.google.ios.youtube/20.51.3 (iPhone16,2; U; CPU iOS 18_1 like Mac OS X;)"; val shared by lazy { WatchExtras() } }
}
internal fun prefixOf(videoId: String) = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray()).take(2).joinToString("") { "%02x".format(it) }
