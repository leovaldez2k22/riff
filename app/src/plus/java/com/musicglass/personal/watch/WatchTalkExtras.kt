package com.musicglass.personal.watch

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.io.IOException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/*
 * What hangs on a comment beside its words: a picture, a spoken answer, what was paid with it, the badge of a member. YouTube
 * sends it apart from the words, in one more place that the comment names.
 */

/** [shape] is how wide it is by how high, never so narrow or so flat that it could not be seen. [gone] is what YouTube says in its place when it cannot be shown. */
@Immutable internal data class TalkPicture(val url: String, val shape: Float = 1f, val said: String = "", val gone: String = "")
/** A spoken answer. YouTube was never seen to send one with its [address], so without one there are its written words, or [trouble], what YouTube says instead. */
@Immutable internal data class VoiceReply(val address: String?, val seconds: Int = 0, val words: String = "", val trouble: String = "")
/** What was given with a comment, in the colours YouTube has for so much. */
@Immutable internal data class ThanksMark(val amount: String, val ground: Int? = null, val ink: Int? = null)
/** The badge a channel gives its members, and since when: "Member (6 months)". */
@Immutable internal data class TalkBadge(val picture: String, val said: String)
@Immutable internal data class TalkExtra(val picture: TalkPicture? = null, val voice: VoiceReply? = null, val thanks: ThanksMark? = null, val member: TalkBadge? = null, val artist: Boolean = false,
    /** The face beside the heart of whoever made the video, for where nothing else knows it. */
    val makerFace: String? = null,
    /** What YouTube wants back to translate the comment itself. */
    val translate: String? = null)

/** [surface] is that other place, [entity] the comment, and [turns] what stands behind YouTube's own button "Translate". */
internal fun readTalkExtra(surface: JsonElement?, entity: JsonElement?, turns: JsonElement?): TalkExtra {
    val shown = surface["imageAttachmentViewModel"]; val still = shown.first("commentImageAttachmentViewModel") ?: shown; val author = entity["author"]; val chip = surface["pdgCommentChip"].let { it["pdgCommentChipRenderer"] ?: it }
    return TalkExtra(
        picture(still["image"])?.let { url -> TalkPicture(url, shapeOf(still) ?: shapeOf(still["image"]["sources"].list.lastOrNull()) ?: still["aspectRatio"].string?.toFloatOrNull()?.takeIf { it > 0f }?.coerceIn(NARROW, FLAT) ?: 1f, still.first("accessibilityContext")["label"].string.orEmpty(), words(still["unavailableText"])) },
        surface["voiceReplyContainerViewModel"]?.let { voice -> VoiceReply(soundIn(voice), secondsIn(voice), words(voice["transcriptText"]).trim(), words(voice["voiceReplyUnavailableText"]).trim()) },
        words(chip["chipText"]).trim().takeIf { it.isNotEmpty() }?.let { ThanksMark(it, tone(chip["chipColorPalette"]["backgroundColor"]), tone(chip["chipColorPalette"]["foregroundTitleColor"])) },
        full(author["sponsorBadgeUrl"].string)?.let { TalkBadge(it, author["sponsorBadgeA11y"].string.orEmpty()) }, author["isArtist"].string == "true",
        full(entity["toolbar"]["creatorThumbnailUrl"].string), turns.first("performCommentActionEndpoint")["action"].string?.takeIf { it.isNotBlank() })
}
private fun shapeOf(node: JsonElement?): Float? { val wide = node["width"].string?.toFloatOrNull() ?: return null; val high = node["height"].string?.toFloatOrNull() ?: return null; return if (wide <= 0f || high <= 0f) null else (wide / high).coerceIn(NARROW, FLAT) }
private const val NARROW = .5f; private const val FLAT = 2.4f
/** A colour as YouTube writes it: a number that may be larger than Android's own. */
internal fun tone(node: JsonElement?): Int? = node.string?.toLongOrNull()?.toInt()
private fun full(url: String?): String? = url?.let { if (it.startsWith("//")) "https:$it" else it }?.takeIf { it.startsWith("https://") }
/** The first address of a sound in there, whatever YouTube calls it; the pictures beside it are none. */
private fun soundIn(node: JsonElement?): String? = when (node) {
    is JsonArray -> node.firstNotNullOfOrNull(::soundIn)
    is JsonObject -> node.firstNotNullOfOrNull { (name, value) -> if (NO_SOUND.containsMatchIn(name)) null else if (name.endsWith("url", ignoreCase = true)) value.string?.takeIf(::isSound) else soundIn(value) }
    else -> null }
private val NO_SOUND = Regex("image|thumbnail|avatar|icon|command|endpoint", RegexOption.IGNORE_CASE)
/** Only what lies with YouTube itself is ever loaded. */
internal fun isSound(address: String): Boolean = address.toHttpUrlOrNull()?.let { url -> url.isHttps && HOSTS.any { url.host == it || url.host.endsWith(".$it") } } == true
private val HOSTS = listOf("googlevideo.com", "youtube.com", "ytimg.com", "ggpht.com", "googleusercontent.com", "gstatic.com")
private fun secondsIn(node: JsonElement?): Int { fun number(vararg names: String) = names.firstNotNullOfOrNull { node.first(it).string?.toDoubleOrNull() }
    return number("durationSeconds", "lengthSeconds", "durationSec")?.toInt() ?: number("durationMs", "durationMillis", "approxDurationMs", "lengthMs")?.let { (it / 1000).toInt() } ?: listOf("durationText", "lengthText", "duration", "length").firstNotNullOfOrNull { clockSeconds(words(node.first(it))).takeIf { found -> found > 0 } } ?: 0 }

/** YouTube's own translation of a comment. It changes nothing there, and the words come back in the comment itself. */
internal suspend fun WatchActs.translation(action: String): Result<String> = send("comment/perform_comment_action", false, { putJsonArray("actions") { add(action) } }) { root ->
    words(root.every("translatedContent").firstOrNull()).trim().ifBlank { error(string(R.string.watch_not_accepted)) } }

// ---- a spoken answer

/** What makes the sound; the phone's own player outside of tests. */
internal interface VoiceSound { fun begin(address: String, onReady: (lengthMs: Int) -> Unit, onOver: () -> Unit, onTrouble: () -> Unit); val placeMs: Int; fun leave() }
/** Apart from Riff's own player: no notification, no queue, nothing in the history. */
private class PhoneSound : VoiceSound { private val player = MediaPlayer()
    override fun begin(address: String, onReady: (Int) -> Unit, onOver: () -> Unit, onTrouble: () -> Unit) { try {
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        player.setOnPreparedListener { it.start(); onReady(it.duration) }; player.setOnCompletionListener { onOver() }; player.setOnErrorListener { _, _, _ -> onTrouble(); true }; player.setDataSource(address); player.prepareAsync() }
        catch (_: IOException) { onTrouble() } catch (_: IllegalArgumentException) { onTrouble() } catch (_: IllegalStateException) { onTrouble() } }
    override val placeMs: Int get() = try { player.currentPosition } catch (_: IllegalStateException) { 0 }
    override fun leave() { player.release() }
}
/**
 * One spoken answer at a time. The video waits while it plays and goes on after it, unless it was not playing before; and when
 * somebody lets the video go on meanwhile, the voice is silent.
 */
@Stable internal class VoicePlayer(private val playback: PlaybackGateway, private val make: () -> VoiceSound = { PhoneSound() }) {
    /** The comment whose voice is heard, or about to be. */
    var of by mutableStateOf<String?>(null); private set
    var waits by mutableStateOf(false); private set
    var placeMs by mutableIntStateOf(0); private set
    var lengthMs by mutableIntStateOf(0); private set
    /** Its sound could not be played. */
    var failed by mutableStateOf<String?>(null); private set
    /** Rises with every voice that begins. */
    var turn by mutableIntStateOf(0); private set
    private var sound: VoiceSound? = null; private var goesOn: String? = null
    fun toggle(id: String, address: String) { if (of == id) { stop(); return }
        val before = goesOn; end(); val now = playback.state; goesOn = if (now.wantsPlayback) now.mediaId else before?.takeIf { it == now.mediaId }; if (now.wantsPlayback) playback.pause()
        of = id; turn++; waits = true; failed = null; placeMs = 0; lengthMs = 0; val new = make(); sound = new
        new.begin(address, { if (sound === new) { waits = false; lengthMs = it.coerceAtLeast(0) } }, { if (sound === new) stop() }, { if (sound === new) { failed = id; stop() } }) }
    private fun end() { sound?.leave(); sound = null; of = null; waits = false; goesOn = null }
    /** Silent; the video goes on when it only waited for this. */
    fun stop(resumes: Boolean = true) { val waited = goesOn; val was = sound; end(); if (was != null && resumes && waited != null && waited == playback.state.mediaId && !playback.state.wantsPlayback) playback.resume() }
    /** Follows the voice, and hears when the video goes on; for as long as something plays. */
    suspend fun follow() = coroutineScope { val now = sound ?: return@coroutineScope
        // The video stops a moment after it was told to; only after that is it someone's wish when it plays.
        val wish = launch { snapshotFlow { playback.state.wantsPlayback }.first { !it }; snapshotFlow { playback.state.wantsPlayback }.first { it }; if (sound === now) stop(resumes = false) }
        while (sound === now) { if (!waits) placeMs = now.placeMs; delay(LOOK_MS) }
        wish.cancel() }
    private companion object { const val LOOK_MS = 200L }
}
/** What is held of the comments while Watch is open: the voice that plays, what was translated, and the comments by moment. */
@Stable internal class TalkHeld(playback: PlaybackGateway, askTimed: suspend (String) -> List<WatchComment>?) {
    val voice = VoicePlayer(playback)
    val timed = TimedTalk(askTimed)
    /** By comment: the words it had, and what they are in the phone's language. */
    val turned = mutableStateMapOf<String, Pair<String, String>>()
    fun turnedOf(id: String, text: String): String? = turned[id]?.takeIf { it.first == text }?.second
}

// ---- how it looks

/** The page of a comment at YouTube, for what Riff cannot do itself. */
internal fun pageOf(comment: String, video: String?): String = if (video == null) "https://www.youtube.com/" else "https://www.youtube.com/watch?v=$video&lc=$comment"

/** What stands between the words of a comment and its buttons. */
@Composable internal fun TalkExtras(comment: WatchComment, model: WatchModel) { val extra = comment.extra
    extra.thanks?.let { ThanksChip(it, Modifier.padding(top = WatchLook.headingTop)) }
    extra.picture?.let { CommentPicture(comment.id, it, model) }
    extra.voice?.let { VoiceRow(comment.id, it, model) } }

@Composable private fun ThanksChip(mark: ThanksMark, modifier: Modifier) { val said = string(R.string.watch_thanks); val ink = mark.ink?.let { Color(it).copy(alpha = 1f) } ?: WatchLook.ground
    Row(modifier.clip(RoundedCornerShape(WatchLook.badgeCorner)).background(mark.ground?.let { Color(it).copy(alpha = 1f) } ?: WatchLook.chatOwner).padding(horizontal = WatchLook.gap, vertical = WatchLook.badgePadV).testTag("watch_comment_thanks"), Arrangement.spacedBy(WatchLook.dot), Alignment.CenterVertically) {
        Icon(WatchSigns.Thanks, said, tint = ink, modifier = Modifier.size(WatchLook.inset)); Text(mark.amount, color = ink, style = WatchLook.button) } }

/** In its own shape, not wider than a card; a tap shows it large. */
@Composable private fun CommentPicture(id: String, one: TalkPicture, model: WatchModel) { var gone by remember(one.url) { mutableStateOf(false) }; val place = rememberStillPlace()
    if (gone) { Text(one.gone.ifBlank { string(R.string.watch_talk_picture_gone) }, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(top = WatchLook.gap, end = WatchLook.edge)); return }
    val wide = if (one.shape >= 1f) WatchLook.talkPicture else WatchLook.talkPicture * one.shape
    PostPicture(one.url, Modifier.padding(top = WatchLook.gap, end = WatchLook.edge).widthIn(max = wide).fillMaxWidth().aspectRatio(one.shape).stillPlace(place).graphicsLayer { alpha = if (model.album.shown?.place === place) 0f else 1f }.clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.slot)
        .clickable(onClickLabel = string(R.string.watch_picture_large), role = Role.Button) { uiHaptic(); model.album.shown = Album(listOf(one.url), 0, place) }.testTag("watch_comment_picture:$id"), one.said.ifBlank { string(R.string.watch_talk_picture) }, ContentScale.Crop, onFailed = { gone = true }) }

/** A spoken answer: play and pause, how far it is, and what is said in it where YouTube wrote that down. */
@Composable private fun VoiceRow(id: String, one: VoiceReply, model: WatchModel) { val voice = model.talk.voice; val here = voice.of == id; val context = LocalContext.current; var reads by remember(id) { mutableStateOf(false) }
    if (here) LaunchedEffect(voice.turn) { voice.follow() }
    Column(Modifier.padding(top = WatchLook.gap, end = WatchLook.edge).widthIn(max = WatchLook.talkPicture).fillMaxWidth().clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.pill).testTag("watch_voice:$id")) {
        if (one.address == null) { Row(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise), Arrangement.spacedBy(WatchLook.gap)) { Icon(WatchSigns.Mic, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.card))
                Text(one.trouble.ifBlank { string(R.string.watch_voice_elsewhere) }, color = White, style = WatchLook.small, modifier = Modifier.weight(1f)) } }
        else Row(verticalAlignment = Alignment.CenterVertically) { val waits = here && voice.waits
            Box(Modifier.size(WatchLook.touch).clickableRound(string(if (here) R.string.watch_voice_stop else R.string.watch_voice_play), "watch_voice_play:$id") { voice.toggle(id, one.address) }, contentAlignment = Alignment.Center) {
                if (waits) CircularProgressIndicator(Modifier.size(WatchLook.card), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) else Icon(if (here) WatchSigns.Pause else WatchSigns.Play, null, tint = White, modifier = Modifier.size(WatchLook.card)) }
            val long = if (here && voice.lengthMs > 0) voice.lengthMs else one.seconds * 1000
            Box(Modifier.weight(1f).height(WatchLook.dot).clip(CircleShape).background(WatchLook.soft).drawBehind { if (here && long > 0) { val wide = size.width * (voice.placeMs / long.toFloat()).coerceIn(0f, 1f); drawRect(WatchLook.accent, if (layoutDirection == LayoutDirection.Rtl) Offset(size.width - wide, 0f) else Offset.Zero, Size(wide, size.height)) } })
            Text(clock((if (here) voice.placeMs else long) / 1000), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.edge)) }
        if (voice.failed == id) Text(string(R.string.watch_voice_failed), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap))
        Row(Modifier.padding(horizontal = WatchLook.headingTop)) {
            if (one.words.isNotBlank()) VoiceWord(string(if (reads) R.string.watch_voice_hide else R.string.watch_voice_read), "watch_voice_words:$id") { reads = !reads }
            if (one.address == null || voice.failed == id) VoiceWord(string(R.string.watch_on_youtube), "watch_voice_open:$id") { if (!openInBrowser(context, pageOf(id, model.video?.id))) model.notice(string(R.string.watch_no_browser)) } }
        if (reads) Text(one.words, color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeRise)) } }
@Composable private fun VoiceWord(words: String, tag: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.padding(horizontal = WatchLook.headingTop).testTag(tag), contentAlignment = Alignment.Center) { Text(words, color = WatchLook.dim, style = WatchLook.button) }

/** The button under a comment that YouTube translates itself; it offers that only for one in another language. */
@Composable internal fun TheirTranslateLine(shown: Boolean, waits: Boolean, onToggle: () -> Unit) = Row(Modifier.heightIn(min = WatchLook.touch).clickable(enabled = !waits, role = Role.Button) { uiHaptic(); onToggle() }.testTag("watch_translate"), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
    Icon(Icons.Rounded.Translate, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.inset))
    Text(string(if (shown) R.string.watch_show_original else if (waits) R.string.watch_translating else R.string.watch_translate), color = WatchLook.dim, style = WatchLook.small) }

/** Turns [text] of the comment [id] into the phone's language, or back. [theirs] asks YouTube, where it offered that; without its answer the phone tries, and after that Google Translate opens. */
internal suspend fun WatchModel.turns(id: String, text: String, theirs: String?, context: android.content.Context) { if (talk.turnedOf(id, text) != null) { talk.turned.remove(id); return }
    val words = theirs?.takeIf { signedIn && watchActs }?.let { acts.translation(it).getOrNull() } ?: WatchTranslations.of(context).translated(text).getOrNull()
    if (words == null) translateWritten(context, text) else { if (talk.turned.size >= TURNED_MOST) talk.turned.clear(); talk.turned[id] = text to words } }
private const val TURNED_MOST = 200
