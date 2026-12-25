package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

/*
 * Reports to YouTube: its own form with its own reasons, shown in Riff's sheet. A report is sent once, after a last question,
 * and only by whoever is signed in.
 */

/** What opens YouTube's form for one thing: the older request for a form, or its newer [panel]. */
@Immutable internal data class ReportAsk(val params: String, val panel: Boolean = false)
/** A reason: either it has [kinds] to choose from, or YouTube wants to be asked for those with [ask], or [action] sends it. */
@Immutable internal data class ReportReason(val title: String, val action: String? = null, val ask: ReportAsk? = null, val kinds: List<ReportReason> = emptyList())
@Immutable internal data class ReportForm(val title: String, val reasons: List<ReportReason>)
internal enum class ReportWhat { Video, Short, Comment, Channel, Chat }
/** Something that is to be reported: [name] says which one, [page] is where it stands at YouTube, and [videoId] is there for a video and a Short. */
@Immutable internal data class Reporting(val what: ReportWhat, val name: String, val page: String, val videoId: String? = null, val ask: ReportAsk? = null)

private const val ABUSE_PANEL = "PAabuse_report"
/** The entry "Report" in a [menu]; null where YouTube sends none, as to whoever is signed out. */
internal fun asksReport(menu: JsonElement?): ReportAsk? = menu.first("getReportFormEndpoint")["params"].string?.let { ReportAsk(it) }
    ?: menu.every("showEngagementPanelEndpoint").firstOrNull { it["identifier"]["tag"].string == ABUSE_PANEL }["globalConfiguration"]["params"].string?.let { ReportAsk(it, panel = true) }

/**
 * YouTube's form, in any of its shapes: whatever leads to a report is a reason, named by the words nearest around it, and
 * several of them under one name are its kinds. Null when nothing in the answer leads to a report.
 */
internal fun readReport(root: JsonElement?): ReportForm? { var all = reasonsIn(root).filter { it.title.isNotBlank() }; var title = ""
    while (all.size == 1 && all[0].kinds.isNotEmpty()) { title = all[0].title; all = all[0].kinds }
    return if (all.isEmpty()) null else ReportForm(title, all) }
private fun reasonsIn(node: JsonElement?): List<ReportReason> = when (node) {
    is JsonArray -> node.flatMap(::reasonsIn)
    is JsonObject -> { val sends = node["flagEndpoint"]["flagAction"].string; val asks = node["getReportFormEndpoint"]["params"].string
        if (!sends.isNullOrBlank()) listOf(ReportReason("", action = sends)) else if (!asks.isNullOrBlank()) listOf(ReportReason("", ask = ReportAsk(asks)))
        else { val under = node.values.flatMap(::reasonsIn); val named = under.filter { it.title.isNotBlank() }.distinct(); val name = listOf("text", "title", "label").firstNotNullOfOrNull { words(node[it]).trim().ifBlank { null } }
            if (name == null) named.ifEmpty { under.take(1) } else if (named.isNotEmpty()) listOf(ReportReason(name, kinds = named)) else under.take(1).map { it.copy(title = name) } } }
    else -> emptyList() }

/** The value called [name] out of a long [json], without reading the rest of it; only for one in curly brackets. */
internal fun cutOut(json: String, name: String): String? { val key = "\"$name\""; var at = json.indexOf(key); if (at < 0) return null; at += key.length
    while (at < json.length && (json[at] == ':' || json[at].isWhitespace())) at++
    if (json.getOrNull(at) != '{') return null; var deep = 0; var quoted = false; var i = at
    while (i < json.length) { val one = json[i]; if (quoted) { if (one == '\\') i++ else if (one == '"') quoted = false } else when (one) { '"' -> quoted = true; '{' -> deep++; '}' -> if (--deep == 0) return json.substring(at, i + 1) }; i++ }
    return null }

internal suspend fun WatchActs.reportForm(ask: ReportAsk): Result<ReportForm> = send(if (ask.panel) "get_panel" else "flag/get_form", false, { if (ask.panel) put("panelId", ABUSE_PANEL); put("params", ask.params) }) { root -> checkNotNull(readReport(root)) { string(R.string.watch_report_none) } }
/** Sends a report. What YouTube answers it with, where it says anything. */
internal suspend fun WatchActs.report(action: String): Result<String> = send("flag/flag", true, { put("action", action) }) { root ->
    accepted(root.every("status").none { it.string.orEmpty().startsWith("STATUS_") && it.string != "STATUS_SUCCEEDED" } && root["error"] == null)
    if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "report taken"); words(root.first("responseText")).ifBlank { root.first("confirmDialogRenderer")["dialogMessages"].list.joinToString("\n") { words(it) } }.trim() }

/** The form for [of], or the next part of it. A video's is told to anyone, by the page for YouTube's phone app; of the rest only their own menu knows it. */
internal suspend fun WatchModel.reportForm(of: Reporting, next: ReportAsk? = null): ReportForm? = if (next != null) acts.reportForm(next).getOrNull() else
    of.videoId?.let { extras.reportForm(it) }?.let(::readReport) ?: of.ask?.let { acts.reportForm(it).getOrNull() }

/** The way through a form: from reason to kind, to the last question, to what YouTube said. Nothing leaves twice. */
@Stable internal class ReportSteps(private val load: suspend (ReportAsk?) -> ReportForm?, private val send: suspend (String) -> Result<String>) {
    /** The parts gone into, the one that shows last; and the reasons chosen on the way. */
    var forms by mutableStateOf(emptyList<ReportForm>()); private set
    var way by mutableStateOf(emptyList<String>()); private set
    /** The last word of it is chosen: only the question is left. */
    var chosen by mutableStateOf<ReportReason?>(null); private set
    var waits by mutableStateOf(true); private set
    /** YouTube gave no form that can be read. */
    var missing by mutableStateOf(false); private set
    var outcome by mutableStateOf<Result<String>?>(null); private set
    private var sent = false
    suspend fun open(ask: ReportAsk? = null) { waits = true; missing = false; try { val form = load(ask); if (form == null) missing = true else forms = forms + form } finally { waits = false } }
    suspend fun choose(one: ReportReason) { if (waits || sent) return; way = way + one.title; if (one.kinds.isNotEmpty()) forms = forms + ReportForm(one.title, one.kinds) else if (one.ask != null) open(one.ask) else chosen = one }
    val mayGoBack: Boolean get() = !sent && !waits && way.isNotEmpty()
    fun back() { if (!mayGoBack) return; way = way.dropLast(1); if (chosen != null) chosen = null else if (missing) missing = false else forms = forms.dropLast(1) }
    suspend fun confirm() { val action = chosen?.action ?: return; if (sent) return; sent = true; waits = true; try { outcome = send(action) } finally { waits = false } }
}

/** Opens the form for [of], or says why it stays closed. */
internal fun WatchModel.report(of: Reporting) { if (!signedIn || !watchActs) notice(string(R.string.watch_report_sign_in)) else reporting = of }
internal fun WatchModel.report(video: WatchVideo) = report(Reporting(if (video.short) ReportWhat.Short else ReportWhat.Video, video.title, "https://www.youtube.com/watch?v=${video.id}", video.id, known?.takeIf { it.video.id == video.id }?.report))
/** A comment under the video that is open, or under the Short whose comments are. */
internal fun WatchModel.report(comment: WatchComment) { val under = if (shortTalk != null) shortAbout?.video?.id else video?.id
    report(Reporting(ReportWhat.Comment, comment.author, if (under == null) "https://www.youtube.com/" else "https://www.youtube.com/watch?v=$under&lc=${comment.id}", ask = comment.report)) }

@Composable internal fun WatchReportSheet(of: Reporting, model: WatchModel, onClose: () -> Unit) { val context = LocalContext.current; val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current
    val steps = remember(of, model) { ReportSteps({ model.reportForm(of, it) }, { model.acts.report(it) }) }; LaunchedEffect(steps) { steps.open() }
    fun told(end: Result<String>) = end.fold({ it.ifBlank { string(R.string.watch_report_sent) } }, { it.message.orEmpty().ifBlank { string(R.string.watch_not_confirmed) } })
    // It is sent to its end even when the sheet is closed meanwhile; then its answer comes as a notice.
    fun send() = model.inBackground { steps.confirm(); if (model.reporting !== of) steps.outcome?.let { model.notice(told(it)) } }
    WatchWideSheet("watch_report_sheet", onClose) { close ->
        Row(Modifier.fillMaxWidth().padding(end = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
            if (steps.mayGoBack) WatchRound(WatchSigns.Back, string(R.string.back), "watch_report_back") { steps.back() }
            Column(Modifier.weight(1f).padding(start = if (steps.mayGoBack) WatchLook.badgePadV else WatchLook.edge)) {
                Text(string(when (of.what) { ReportWhat.Video -> R.string.watch_report_video; ReportWhat.Short -> R.string.watch_report_short; ReportWhat.Comment -> R.string.watch_report_comment; ReportWhat.Channel -> R.string.watch_report_channel; ReportWhat.Chat -> R.string.watch_report_chat }), color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() })
                Text(of.name, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) } }
        val outcome = steps.outcome; val stage = when { outcome != null -> "said"; steps.waits -> "waits"; steps.missing -> "missing"; steps.chosen != null -> "sure"; else -> "form:${steps.forms.size}" }
        AnimatedContent(stage, Modifier.fillMaxWidth(), transitionSpec = { fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion)) }, label = "report") { now ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = WatchLook.gap)) { when {
                now == "waits" -> WatchRowsWaiting(3)
                now == "said" -> { Said(outcome?.let(::told).orEmpty(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("watch_report_said")); BellRow(WatchSigns.Tick, string(R.string.close), "watch_report_close") { close {} } }
                now == "missing" -> { Said(string(R.string.watch_report_none)); BellRow(WatchSigns.Open, string(R.string.watch_on_youtube), "watch_report_browser") { if (!openInBrowser(context, of.page)) model.notice(string(R.string.watch_no_browser)); close {} } }
                now == "sure" -> { Said(string(R.string.watch_report_sure_x, steps.way.joinToString(" · "))); BellRow(WatchSigns.Flag, string(R.string.watch_report_send), "watch_report_send") { send() }; BellRow(WatchSigns.Close, string(R.string.cancel), "watch_report_cancel") { close {} } }
                else -> { val form = steps.forms.getOrNull(now.removePrefix("form:").toInt() - 1); if (form != null) { Said((if (steps.way.isEmpty()) "" else form.title).ifBlank { string(R.string.watch_report_why) })
                    form.reasons.forEachIndexed { at, one -> WatchChoiceRow(one.title, false, "watch_report_reason:$at") { scope.launch { steps.choose(one) } } } } }
            } } }
    }
}
@Composable private fun Said(words: String, modifier: Modifier = Modifier) = Text(words, color = WatchLook.dim, style = WatchLook.body, modifier = modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap))
