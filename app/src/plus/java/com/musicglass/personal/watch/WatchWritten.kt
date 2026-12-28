package com.musicglass.personal.watch

import com.musicglass.personal.SongActionDivider
import com.musicglass.personal.RiffMenu
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.net.URLEncoder
import java.util.Locale
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A link in what someone wrote: YouTube shortens its words, so where it goes comes apart from them. */
@Immutable internal data class WatchTextLink(val from: Int, val to: Int, val url: String)
internal fun linksIn(node: JsonElement?): List<WatchTextLink> = node["commandRuns"].list.mapNotNull { run ->
    val from = run["startIndex"].string?.toIntOrNull() ?: return@mapNotNull null; val long = run["length"].string?.toIntOrNull() ?: return@mapNotNull null; val what = run.at("onTap", "innertubeCommand")
    val url = what["urlEndpoint"]["url"].string ?: what["browseEndpoint"]["browseId"].string?.takeIf { it.startsWith("UC") }?.let { "https://www.youtube.com/channel/$it" }
        ?: what.at("commandMetadata", "webCommandMetadata", "url").string?.takeIf { it.startsWith("/hashtag/") }?.let { "https://www.youtube.com$it" }
        ?: what["watchEndpoint"]?.let { watch -> watch["videoId"].string?.let { "https://www.youtube.com/watch?v=$it" + (watch["startTimeSeconds"].string?.let { at -> "&t=$at" } ?: "") } }
    if (url == null || from < 0 || long <= 0) null else WatchTextLink(from, from + long, url) }
/** Past YouTube's own page between a link and its website, which only counts who goes there. */
internal fun straightened(url: String): String = url.toHttpUrlOrNull()?.takeIf { (it.host == "youtube.com" || it.host.endsWith(".youtube.com")) && it.encodedPath == "/redirect" }?.queryParameter("q")?.takeIf { it.toHttpUrlOrNull() != null } ?: url

/** [text] with its times and links blue. A time moves the video; YouTube's own links open here and others in the browser. */
internal fun written(text: String, links: List<WatchTextLink>, onSeek: (Int) -> Unit, onLink: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    val times = timesIn(text); val style = TextLinkStyles(SpanStyle(color = WatchLook.accent)); var at = 0
    // An address nobody made a link of is one all the same.
    val plain = ADDRESS.findAll(text).map { WatchTextLink(it.range.first, it.range.last + 1, it.value) }.filter { one -> links.none { it.from < one.to && one.from < it.to } }
    // A hashtag is found where it is written, whether YouTube made a link of it or not.
    val tags = hashtagsIn(text).map { WatchTextLink(it.first, it.last + 1, hashtagUrl(text.substring(it.first + 1, it.last + 1))) }.filter { one -> (links + plain).none { it.from < one.to && one.from < it.to } }
    val all = times.map { (range, seconds) -> Triple(range.first, range.last + 1) { onSeek(seconds) } } + (links + plain + tags).filter { link -> link.to <= text.length && times.none { (range, _) -> range.first < link.to && link.from <= range.last } }.map { Triple(it.from, it.to) { onLink(it.url) } }
    all.sortedBy { it.first }.forEach { (from, to, act) -> if (from < at) return@forEach
        append(text.substring(at, from)); withLink(LinkAnnotation.Clickable("$from", style) { act() }) { append(text.substring(from, to)) }; at = to }
    append(text.substring(at))
}
private val HASHTAG = Regex("(?<![\\p{L}\\p{M}\\p{N}_&/#])#[\\p{L}\\p{M}\\p{N}_]+")
/** Where hashtags stand in [text], each with its sign. A number alone, as in "#1", is none. */
internal fun hashtagsIn(text: String): List<IntRange> = HASHTAG.findAll(text).filter { it.value.any(Char::isLetter) }.map { it.range }.toList()
internal fun hashtagUrl(word: String): String = "https://www.youtube.com/hashtag/${URLEncoder.encode(word, "UTF-8")}"
private val MENTION = Regex("(?<![\\p{L}\\p{M}\\p{N}_@./])@[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}._\u00b7-]{0,59}")
/** Where a channel is named by its handle, "@name", in a title; a mail address is none. A handle is 3 to 30 long and holds a letter. */
internal fun mentionsIn(text: String): List<IntRange> = MENTION.findAll(text).mapNotNull { found ->
    val body = found.value.drop(1).trimEnd('.', '-'); if (body.codePointCount(0, body.length) !in 3..HANDLE_LONGEST || body.none(Char::isLetter)) null else found.range.first..(found.range.first + body.length) }.toList()
private const val HANDLE_LONGEST = 30
/** Whose the handles are that YouTube itself made links of, in a title or a description: nothing has to be asked for those. */
internal object KnownHandles { private const val MOST = 500; private val known = LinkedHashMap<String, String>()
    private fun plain(name: String) = name.filter { it.isLetterOrDigit() || it.category == CharCategory.NON_SPACING_MARK || it.category == CharCategory.COMBINING_SPACING_MARK || it in "._-\u00b7" }.lowercase()
    fun of(name: String): String? = synchronized(known) { known[plain(name)] }
    fun learn(root: JsonElement?) { root.first("videoPrimaryInfoRenderer")["title"]["runs"].list.forEach { note(it["text"].string, it["navigationEndpoint"]["browseEndpoint"]["browseId"].string) }
        val about = root.first("videoSecondaryInfoRenderer")["attributedDescription"]; val text = about["content"].string ?: return
        linksIn(about).forEach { link -> if (link.from < link.to && link.to <= text.length) note(text.substring(link.from, link.to), link.url.substringAfter("/channel/", "")) } }
    private fun note(text: String?, id: String?) { if (text == null || id == null || !id.startsWith("UC") || '@' !in text) return; val name = plain(text.substringAfter('@')); if (name.isEmpty()) return
        synchronized(known) { if (known.size > MOST) known.clear(); known[name] = id } } }
internal fun mentionUrl(name: String): String = "https://www.youtube.com/@$name"
/** [title] with its hashtags and the handles it names as ways to their pages, in [ink] or the blue of links. */
internal fun tagged(title: String, ink: Color, onLink: (String) -> Unit): AnnotatedString = buildAnnotatedString { append(title)
    val tags = hashtagsIn(title).map { it to hashtagUrl(title.substring(it.first + 1, it.last + 1)) }
    val people = mentionsIn(title).map { it to mentionUrl(title.substring(it.first + 1, it.last + 1)) }
    (tags + people).sortedBy { it.first.first }.forEach { (at, url) -> addLink(LinkAnnotation.Clickable("tag:${at.first}", TextLinkStyles(SpanStyle(color = ink))) { _ -> onLink(url) }, at.first, at.last + 1) } }
@Composable internal fun taggedTitle(title: String, ink: Color = WatchLook.accent): AnnotatedString { val context = LocalContext.current; return remember(title, ink) { tagged(title, ink) { uiHaptic(); openWritten(context, it, false) } } }
private val ADDRESS = Regex("https?://[^\\s<>\"]+[^\\s<>\".,;:!?)\\]]")
internal fun openWritten(context: Context, url: String, straight: Boolean) {
    watchLinkOf(url)?.let { WatchInbox.value = it; return }
    val to = Uri.parse(if (straight) straightened(url) else url); if (to.scheme != "https" && to.scheme != "http") return
    try { context.startActivity(Intent(Intent.ACTION_VIEW, to)) } catch (_: ActivityNotFoundException) { }
}

/** Shown to the phone's own translator, or on its website when there is none. */
internal fun translateWritten(context: Context, text: String) {
    val asked = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage("com.google.android.apps.translate").putExtra(Intent.EXTRA_PROCESS_TEXT, text).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
    try { context.startActivity(asked) } catch (_: RuntimeException) {
        val page = Uri.Builder().scheme("https").authority("translate.google.com").appendQueryParameter("sl", "auto").appendQueryParameter("tl", Locale.getDefault().language).appendQueryParameter("op", "translate").appendQueryParameter("text", text.take(MOST_WORDS)).build()
        try { context.startActivity(Intent(Intent.ACTION_VIEW, page)) } catch (_: ActivityNotFoundException) { } }
}
private const val MOST_WORDS = 1_500

/** What can be done with a comment or a message. With [onTranslate] it is translated in its place, and back when it is [translated]. */
@Composable internal fun WrittenMenu(author: String, text: String, onChannel: (() -> Unit)?, onEdit: (() -> Unit)? = null, onDelete: (() -> Unit)? = null, onReport: (() -> Unit)? = null, onTranslate: (() -> Unit)? = null, translated: Boolean = false, more: @Composable androidx.compose.foundation.layout.ColumnScope.(close: () -> Unit) -> Unit = {}, onGone: () -> Unit) { val context = LocalContext.current; val app = string(R.string.watch_comments); WatchFloatingMenu(string(R.string.watch_options), onGone) { onClose ->
    Text(author, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = RiffMenu.edge).padding(top = WatchLook.headingTop)); Text(text, color = White, style = WatchLook.body, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = RiffMenu.edge).padding(bottom = WatchLook.headingTop)); SongActionDivider()
    WatchMenuRow(WatchSigns.Copy, string(R.string.copy), "watch_written_copy") { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(app, text)); onClose() }
    WatchMenuRow(Icons.Rounded.Translate, string(if (translated) R.string.watch_show_original else R.string.watch_translate), "watch_written_translate") { if (onTranslate != null) onTranslate() else translateWritten(context, text); onClose() }
    if (onEdit != null) WatchMenuRow(WatchSigns.Pencil, string(R.string.watch_edit_comment), "watch_written_edit") { onClose(); onEdit() }
    if (onDelete != null) WatchMenuRow(WatchSigns.Bin, string(R.string.delete), "watch_written_delete") { onClose(); onDelete() }
    if (onChannel != null) WatchMenuRow(WatchSigns.Account, string(R.string.watch_open_channel), "watch_written_channel") { onClose(); onChannel() }
    if (onReport != null) WatchMenuRow(WatchSigns.Flag, string(R.string.watch_report), "watch_written_report") { onClose(); onReport() }; more(onClose) } }
