package com.musicglass.personal.watch

import android.icu.text.CompactDecimalFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.BarMark
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.R
import com.musicglass.personal.artworkHttpClient
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import java.util.Locale
import java.util.concurrent.TimeUnit

/** What happens at a part of a video, as in the owner's Morphe settings. */
internal enum class PartWay { Always, Once, Button, Bar, Leave }

/** The parts viewers mark at SponsorBlock, with their colours and what each does until the user says otherwise (docs/watch-settings-1.0.md). */
internal enum class PartKind(val key: String, val label: Int, val color: Color, val first: PartWay = PartWay.Button) {
    Sponsor("sponsor", R.string.watch_part_sponsor, Color(0xFF00D400), PartWay.Once), Self("selfpromo", R.string.watch_part_self, Color(0xFFFFFF00)),
    Ask("interaction", R.string.watch_part_ask, Color(0xFFCC00FF)), Best("poi_highlight", R.string.watch_part_best, Color(0xFFFF1684)),
    Intro("intro", R.string.watch_part_intro, Color(0xFF00FFFF)), Credits("outro", R.string.watch_part_credits, Color(0xFF2030FF)),
    Recap("preview", R.string.watch_part_recap, Color(0xFF008FD6)), Greeting("hook", R.string.watch_part_greeting, Color(0xFF7A4DFF)),
    Aside("filler", R.string.watch_part_aside, Color(0xFFFF9A5C)), NoMusic("music_offtopic", R.string.watch_part_no_music, Color(0xFFFF9900))
}
internal data class VideoPart(val id: String, val kind: PartKind, val startMs: Long, val endMs: Long)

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
internal class WatchExtras(private val sponsorBlock: HttpUrl = "https://sponsor.ajay.app/".toHttpUrl(), private val dislikes: HttpUrl = "https://returnyoutubedislikeapi.com/".toHttpUrl(),
    private val client: OkHttpClient = artworkHttpClient.newBuilder().apply { interceptors().clear() }.cookieJar(CookieJar.NO_COOKIES).followRedirects(false).callTimeout(8, TimeUnit.SECONDS).build()) {
    suspend fun parts(videoId: String): List<VideoPart> = ask(sponsorBlock.newBuilder().addPathSegments("api/skipSegments/${prefixOf(videoId)}")
        .addQueryParameter("categories", PartKind.entries.joinToString(",", "[", "]") { "\"${it.key}\"" }).addQueryParameter("actionTypes", "[\"skip\",\"poi\"]").build())?.let { readParts(it, videoId) }.orEmpty()
    suspend fun dislikes(videoId: String): Long? = ask(dislikes.newBuilder().addPathSegment("votes").addQueryParameter("videoId", videoId).build())?.jsonObject?.get("dislikes")?.jsonPrimitive?.longOrNull?.takeIf { it >= 0 }

    private suspend fun ask(url: HttpUrl): JsonElement? = try { runInterruptible(Dispatchers.IO) { client.newCall(Request.Builder().url(url).build()).execute().use { answer ->
        if (answer.isSuccessful) Json.parseToJsonElement(answer.peekBody(LARGEST).string()) else null } } }
        catch (e: CancellationException) { throw e } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    companion object { private const val LARGEST = 2L * 1024 * 1024; val shared by lazy { WatchExtras() } }
}
internal fun prefixOf(videoId: String) = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray()).take(2).joinToString("") { "%02x".format(it) }
internal fun shortNumber(count: Long, locale: Locale = Locale.getDefault()): String = CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).format(count)

/** Which part is played now and what to do about it. Kept apart from the clock, so it can be tested. */
@Stable internal class WatchSkipper(val parts: List<VideoPart>, private val brief: Boolean = true, private val told: Boolean = true, private val way: (PartKind) -> PartWay) {
    private val done = HashSet<String>(); private var entered: String? = null; private var enteredAt = 0L
    /** The part a button is offered for. */
    var offered by mutableStateOf<VideoPart?>(null); private set
    /** The part just passed over by itself, for Undo. */
    var skipped by mutableStateOf<VideoPart?>(null); private set
    val marks: List<BarMark> = parts.filter { way(it.kind) != PartWay.Leave }.map { BarMark(it.startMs, maxOf(it.endMs, it.startMs + 1), it.kind.color) }

    /** @return where to go on, or null to keep playing. [now] is any steady clock. */
    fun at(positionMs: Long, now: Long): Long? {
        val part = parts.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - NEARLY_MS && it.kind != PartKind.Best && way(it.kind) in ACTS }
            ?: parts.firstOrNull { it.kind == PartKind.Best && way(it.kind) in ACTS && positionMs < BEGINNING_MS && it.startMs > BEGINNING_MS * 2 }
        if (part?.id != entered) { entered = part?.id; enteredAt = now }
        if (skipped != null && now - skippedAt > UNDO_MS) skipped = null
        if (part == null) { offered = null; return null }
        val wanted = way(part.kind)
        val alone = part.kind != PartKind.Best && part.id !in undone && (wanted == PartWay.Always || wanted == PartWay.Once && part.id !in done)
        if (alone) { done += part.id; skipped = part.takeIf { told }; skippedAt = now; offered = null; return part.endMs }
        offered = part.takeIf { (!brief || now - enteredAt < BUTTON_MS) && it.id !in undone }
        return null
    }
    private val undone = HashSet<String>(); private var skippedAt = 0L
    fun take(): Long? = offered?.let { part -> done += part.id; offered = null; if (part.kind == PartKind.Best) part.startMs else part.endMs }
    fun undo(): Long? = skipped?.let { part -> undone += part.id; skipped = null; part.startMs }

    private companion object { const val NEARLY_MS = 400L; const val BUTTON_MS = 4_000L; const val UNDO_MS = 4_000L; const val BEGINNING_MS = 5_000L; val ACTS = setOf(PartWay.Always, PartWay.Once, PartWay.Button) }
}

/** Looks where the video is, four times a second while it plays, and passes over what should be. */
@Composable internal fun SkipsParts(skipper: WatchSkipper?, playback: PlaybackGateway, id: String) {
    LaunchedEffect(skipper, id) {
        if (skipper == null || skipper.parts.isEmpty()) return@LaunchedEffect
        while (true) { delay(LOOKS_MS); if (playback.state.mediaId == id && playback.state.playing) skipper.at(playback.positionMs, System.nanoTime() / 1_000_000)?.let(playback::seekTo) }
    }
}
private const val LOOKS_MS = 250L

/** Over the picture: the button for the part that plays, or what was just skipped, with Undo. */
@Composable internal fun SkipButton(skipper: WatchSkipper?, playback: PlaybackGateway, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current; val offered = skipper?.offered; val skipped = skipper?.skipped; val part = offered ?: skipped
    AnimatedVisibility(part != null, modifier, enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)) + scaleIn(GlassMotion.timed(GlassMotion.pressMs, motion), initialScale = .92f), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
        if (part == null || skipper == null) return@AnimatedVisibility
        val words = if (offered != null) string(if (part.kind == PartKind.Best) R.string.watch_go_to_best else R.string.watch_skip_x, string(part.kind.label)) else string(R.string.watch_skipped_x, string(part.kind.label))
        Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(HapticCue.Skip); (if (offered != null) skipper.take() else skipper.undo())?.let(playback::seekTo) }.background(WatchLook.badge).padding(horizontal = WatchLook.card)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag(if (offered != null) "watch_skip" else "watch_undo_skip"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            Text(words, color = Color.White, style = WatchLook.button)
            if (offered != null) Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(WatchLook.card)) else Text(string(R.string.undo), color = WatchLook.accent, style = WatchLook.button)
        }
    }
}
