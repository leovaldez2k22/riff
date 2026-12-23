package com.musicglass.personal.watch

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

/** Two public services that know more of a video than YouTube tells. No sign-in, no cookies, nothing about the user; without them the video just plays. */
internal class WatchExtras(private val sponsorBlock: HttpUrl = "https://sponsor.ajay.app/".toHttpUrl(), private val dislikes: HttpUrl = "https://returnyoutubedislikeapi.com/".toHttpUrl(), private val youTube: HttpUrl = "https://www.youtube.com/".toHttpUrl(),
    private val client: OkHttpClient = artworkHttpClient.newBuilder().apply { interceptors().clear() }.cookieJar(CookieJar.NO_COOKIES).followRedirects(false).callTimeout(8, TimeUnit.SECONDS).build()) {
    suspend fun parts(videoId: String): List<VideoPart> = ask(sponsorBlock.newBuilder().addPathSegments("api/skipSegments/${prefixOf(videoId)}")
        .addQueryParameter("categories", PartKind.entries.joinToString(",", "[", "]") { "\"${it.key}\"" }).addQueryParameter("actionTypes", "[\"skip\",\"poi\"]").build())?.let { readParts(it, videoId) }.orEmpty()
    suspend fun dislikes(videoId: String): Long? = ask(dislikes.newBuilder().addPathSegment("votes").addQueryParameter("videoId", videoId).build())?.jsonObject?.get("dislikes")?.jsonPrimitive?.longOrNull?.takeIf { it >= 0 }

    /** Live chat is read without an account. The library has no request for it. */
    suspend fun chat(token: String): Result<ChatPart> = try { runInterruptible(Dispatchers.IO) {
        val web = YouTubeClient.WEB; val body = buildJsonObject { putJsonObject("context") { putJsonObject("client") { put("clientName", web.clientName); put("clientVersion", web.clientVersion); put("hl", "en") } }; put("continuation", token) }
        client.newCall(Request.Builder().url(youTube.newBuilder().addPathSegments("youtubei/v1/live_chat/get_live_chat").addQueryParameter("prettyPrint", "false").build()).header("User-Agent", web.userAgent).post(body.toString().toRequestBody("application/json".toMediaType())).build()).execute().use { answer ->
            if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
            // An answer without a chat in it: the broadcast has ended.
            Result.success(readChat(Json.parseToJsonElement(answer.peekBody(LARGEST).string())) ?: ChatPart(emptyList(), emptySet(), null, 0)) } } }
        catch (e: CancellationException) { throw e } catch (_: IOException) { Result.failure(IOException(string(R.string.youtube_music_could_not_load_this_content))) } catch (e: IllegalArgumentException) { Result.failure(e) }

    private suspend fun ask(url: HttpUrl): JsonElement? = try { runInterruptible(Dispatchers.IO) { client.newCall(Request.Builder().url(url).build()).execute().use { answer ->
        if (answer.isSuccessful) Json.parseToJsonElement(answer.peekBody(LARGEST).string()) else null } } }
        catch (e: CancellationException) { throw e } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    companion object { private const val LARGEST = 2L * 1024 * 1024; val shared by lazy { WatchExtras() } }
}
internal fun prefixOf(videoId: String) = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray()).take(2).joinToString("") { "%02x".format(it) }
