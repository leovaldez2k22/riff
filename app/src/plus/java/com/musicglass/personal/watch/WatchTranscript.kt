package com.musicglass.personal.watch

import android.content.ClipData
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun SpokenLine.said(): String = parts.joinToString("") { it.second }.trim()

/** Lines of a file with captions, .srt or .vtt; empty when there are none in it. Times may lack the hour, and what only says how to draw is left out. */
internal fun readCaptionFile(text: String): List<SpokenLine> {
    fun ms(time: String): Long? { val parts = time.trim().replace(',', '.').split(':'); if (parts.size !in 2..3) return null; val seconds = parts.last().toDoubleOrNull() ?: return null; var minutes = 0L; for (one in parts.dropLast(1)) minutes = minutes * 60 + (one.toLongOrNull() ?: return null); return minutes * 60_000 + (seconds * 1000).toLong() }
    val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n'); val out = mutableListOf<SpokenLine>(); var at = 0
    while (at < lines.size && out.size < CAPTION_LINES) { val times = lines[at++]; if ("-->" !in times) continue
        val from = ms(times.substringBefore("-->")) ?: continue; val to = ms(times.substringAfter("-->").trim().substringBefore(' ').substringBefore('\t')) ?: continue; val said = mutableListOf<String>()
        while (at < lines.size && lines[at].isNotBlank() && "-->" !in lines[at]) said += lines[at++]
        // Two blocks without an empty line between them: the number of the next is not said.
        if (at < lines.size && "-->" in lines[at] && said.lastOrNull()?.trim()?.toIntOrNull() != null) said.removeAt(said.lastIndex)
        val words = said.joinToString("\n").replace(Regex("<[^>]*>|\\{\\\\[^}]*\\}"), "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim(); if (words.isNotEmpty() && to > from) out += SpokenLine(from, to, listOf(0L to words)) }
    return out.sortedBy { it.startMs } }
private const val CAPTION_LINES = 20_000; private const val CAPTION_BYTES = 3 * 1024 * 1024

private fun stamp(ms: Long) = String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
/** As a file any player takes. A machine's lines overlap, so each ends where the next begins. */
internal fun captionFile(lines: List<SpokenLine>): String = lines.withIndex().joinToString("\n") { (at, line) -> val end = lines.getOrNull(at + 1)?.startMs?.takeIf { it > line.startMs }?.coerceAtMost(line.endMs) ?: line.endMs; "${at + 1}\n${stamp(line.startMs)} --> ${stamp(end)}\n${line.said()}\n" }
/** To be read: with the time before each line, or as one text. */
internal fun transcriptText(lines: List<SpokenLine>, times: Boolean): String = if (times) lines.joinToString("\n") { "${clock((it.startMs / 1000).toInt())}  ${it.said().replace('\n', ' ')}" } else lines.joinToString(" ") { it.said().replace('\n', ' ') }

internal fun wordsBody(name: String, lines: List<SpokenLine>): JsonObject = buildJsonObject { put("name", name); put("lines", buildJsonArray { lines.forEach { add(buildJsonObject { put("from", it.startMs); put("to", it.endMs); put("said", it.said()) }) } }) }
internal fun wordsIn(body: JsonObject): Pair<String, List<SpokenLine>> = body["name"].string.orEmpty() to body["lines"].list.mapNotNull { SpokenLine(it["from"].long ?: return@mapNotNull null, it["to"].long ?: return@mapNotNull null, listOf(0L to (it["said"].string ?: return@mapNotNull null))) }

/** Takes a captions file for [video]. */
internal suspend fun WatchModel.takeCaptions(context: Context, video: WatchVideo, from: Uri) { val read = withContext(Dispatchers.IO) { runCatching { val bytes = context.contentResolver.openInputStream(from)!!.use { it.readNBytes(CAPTION_BYTES) }
        val name = context.contentResolver.query(from, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty(); name to readCaptionFile(captionText(bytes)) }.getOrNull() }
    if (read == null || read.second.isEmpty()) { notice(string(R.string.watch_words_file_bad)); return }
    withContext(Dispatchers.IO) { store.keep(owner, Thing(ThingKind.Words, video.id, wordsBody(read.first.ifBlank { string(R.string.watch_words_own) }, read.second), System.currentTimeMillis())) }; words.own(video, read); PlaybackModes.captions = true; notice(string(R.string.watch_words_file_in)) }
/** Older files are often not in UTF-8: then every byte is a letter of the western alphabet. */
internal fun captionText(bytes: ByteArray): String = when { bytes.size > 1 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, Charsets.UTF_16LE); bytes.size > 1 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, Charsets.UTF_16BE)
    else -> String(bytes, Charsets.UTF_8).let { if ('\uFFFD' in it) String(bytes, Charsets.ISO_8859_1) else it } }

/** Everything that is said in the video, with its times; the line that is said now is lit, and a tap goes to one. It can be searched, copied and saved, and a long press takes a line apart into its words. */
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun ColumnScope.TranscriptSheet(video: WatchVideo, model: WatchModel, pulls: Modifier, onClose: () -> Unit) {
    SheetHeading(string(R.string.watch_transcript), "watch_transcript_close", pulls, onClose); val context = LocalContext.current; val scope = rememberCoroutineScope()
    var lines by remember(video.id) { mutableStateOf<List<SpokenLine>?>(null) }; var failed by remember(video.id) { mutableStateOf<Throwable?>(null) }; var tries by remember(video.id) { mutableIntStateOf(0) }; var sought by rememberSaveable(video.id) { mutableStateOf("") }; var gives by remember { mutableStateOf(false) }
    LaunchedEffect(video.id, tries, model.words.mine) { failed = null; model.words.offer(video); model.words.mine?.let { lines = it.second; return@LaunchedEffect }; val all = model.words.tracks.orEmpty()
        val track = model.words.chosen?.let { it to null } ?: chooseTrack(all, wordLanguage(model.choices.pick(WatchPick.WordsLanguage)), 0) ?: all.firstOrNull()?.let { it to null }
        if (track == null) lines = emptyList() else model.catalog.spoken(track.first, track.second).onSuccess { lines = it.whole() }.onFailure { failed = it } }
    val all = lines; val list = rememberLazyListState(); val playback = model.playback; val shift = model.words.shiftMs
    val shown = remember(all, sought) { if (sought.isBlank()) all.orEmpty() else all.orEmpty().filter { it.said().contains(sought.trim(), ignoreCase = true) } }
    val now by remember(shown, shift) { derivedStateOf { shown.indexOfLast { it.startMs + shift <= playback.positionMs } } }
    // It goes along with the video until a finger takes it, or something is looked for.
    LaunchedEffect(now) { if (sought.isBlank() && now > 1 && !list.isScrollInProgress && list.layoutInfo.visibleItemsInfo.any { it.index in now - 2..now }) list.animateScrollToItem(now - 1) }
    LaunchedEffect(all) { if (all != null && now > 1) list.scrollToItem(now - 1) }
    val text = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { to -> if (to != null) scope.launch { saveText(context, to, transcriptText(all.orEmpty(), times = true), model) } }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")) { to -> if (to != null) scope.launch { saveText(context, to, captionFile(all.orEmpty()), model) } }
    if (gives) WatchPanel({ gives = false }) { val name = fileName(video.title)
        WatchMenuRow(WatchSigns.Copy, string(R.string.watch_transcript_copy), "watch_transcript_copy") { gives = false; copied(context, transcriptText(all.orEmpty(), times = false), model) }
        WatchMenuRow(WatchSigns.Copy, string(R.string.watch_transcript_copy_times), "watch_transcript_copy_times") { gives = false; copied(context, transcriptText(all.orEmpty(), times = true), model) }
        WatchMenuRow(WatchSigns.Load, string(R.string.watch_transcript_text), "watch_transcript_text") { gives = false; tried(model) { text.launch("$name.txt") } }
        WatchMenuRow(WatchSigns.Load, string(R.string.watch_transcript_srt), "watch_transcript_srt") { gives = false; tried(model) { file.launch("$name.srt") } }; Box(Modifier.size(WatchLook.gap)) }
    if (!all.isNullOrEmpty()) Row(Modifier.fillMaxWidth().padding(start = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) { val label = string(R.string.watch_transcript_find)
        Row(Modifier.weight(1f).clip(CircleShape).background(WatchLook.soft).heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Icon(WatchSigns.Seek, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.roundIcon))
            Box(Modifier.weight(1f)) { if (sought.isEmpty()) Text(label, color = WatchLook.dim, style = WatchLook.name); BasicTextField(sought, { sought = it.take(80) }, Modifier.fillMaxWidth().semantics { contentDescription = label }.testTag("watch_transcript_find"), textStyle = WatchLook.name.copy(color = White), singleLine = true, cursorBrush = SolidColor(WatchLook.accent)) }
            if (sought.isNotEmpty()) Text("${shown.size}", color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.testTag("watch_transcript_found")) }
        WatchRound(WatchSigns.Share, string(R.string.watch_transcript_give), "watch_transcript_give") { gives = true } }
    if (failed != null) ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge))
    else if (all == null) Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) }
    else if (all.isEmpty()) Text(string(R.string.watch_transcript_none), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge))
    else if (shown.isEmpty()) Text(string(R.string.watch_transcript_not_said), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(WatchLook.edge).testTag("watch_transcript_not_said"))
    else LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("watch_transcript_list"), list, PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)) {
        itemsIndexed(shown) { at, line -> val words = line.said(); Row(Modifier.fillMaxWidth().background(if (at == now) WatchLook.soft else Color.Transparent).combinedClickable(role = Role.Button, onLongClickLabel = string(R.string.watch_word_look), onLongClick = { uiHaptic(HapticCue.Peek); model.words.ask(words, "", line.startMs) }) { uiHaptic(); playback.seekTo((line.startMs + shift).coerceAtLeast(0)) }.heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag("watch_said:${line.startMs}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
            Box(Modifier.width(WatchLook.touch)) { Text(clock((line.startMs / 1000).toInt()), color = WatchLook.accent, style = WatchLook.small, modifier = Modifier.clip(CircleShape)) }
            Text(lit(words, sought), color = if (at == now) White else White.copy(alpha = .8f), style = WatchLook.body, modifier = Modifier.weight(1f)) } } }
}
/** [words] with every place where [sought] stands made to be seen. */
internal fun lit(words: String, sought: String): AnnotatedString = buildAnnotatedString { append(words); val one = sought.trim(); if (one.isNotEmpty()) { var at = words.indexOf(one, ignoreCase = true); while (at >= 0) { addStyle(SpanStyle(background = WatchLook.accent.copy(alpha = .45f), color = White), at, at + one.length); at = words.indexOf(one, at + one.length, ignoreCase = true) } } }
/** Lines with words in them, each once: captions made by a machine carry some of them twice. */
internal fun List<SpokenLine>.whole(): List<SpokenLine> { var before = ""; return filter { line -> val said = line.said(); (said.isNotEmpty() && said != before).also { if (it) before = said } } }

internal fun fileName(title: String): String = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), " ").trim().take(80).ifBlank { "Riff" }
internal fun copied(context: Context, text: String, model: WatchModel) { val board = context.getSystemService(android.content.ClipboardManager::class.java)
    // The clipboard is handed over in one piece, and too large a one is refused.
    val done = board != null && text.length < 400_000 && runCatching { board.setPrimaryClip(ClipData.newPlainText("Riff", text)) }.isSuccess; uiHaptic(HapticCue.Confirm); model.notice(string(if (done) R.string.watch_copied else R.string.watch_file_not)) }
internal suspend fun saveText(context: Context, to: Uri, text: String, model: WatchModel) { val done = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess }; model.notice(string(if (done) R.string.watch_file_saved else R.string.watch_file_not)) }

/** Where the captions stand and when they come. */
@Composable internal fun ColumnScope.WordsPlace(model: WatchModel) { val words = model.words
    Slides(string(R.string.watch_words_when), words.shiftMs / 1000f, -10f..10f, "${if (words.shiftMs > 0) "+" else ""}${words.shiftMs / 100 / 10f} s", "watch_words_when") { words.shiftMs = (it * 10).toInt() * 100L }
    Text(string(R.string.watch_words_when_help), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.inset))
    val high = model.choices.wordsHigh; Slides(string(R.string.watch_words_high), high, 0f..1f, "${(high * 100).toInt()}%", "watch_words_high") { model.choices.wordsHigh = if (it < .03f) 0f else it }
    if (words.shiftMs != 0L || high != 0f) Row(Modifier.padding(WatchLook.edge)) { PillAction(WatchSigns.Again, string(R.string.watch_look_plain), "watch_words_place_plain") { words.shiftMs = 0; model.choices.wordsHigh = 0f } }; Box(Modifier.size(WatchLook.gap)) }

/** A word somebody wants to know about, and the line it was said in. */
internal data class WordAsked(val line: String, val word: String, val atMs: Long)
/** The words of a line, apart, without what stands around them. */
internal fun wordsOf(line: String): List<String> = line.split(Regex("\\s+")).map { it.trim { c -> !c.isLetterOrDigit() } }.filter { it.isNotEmpty() }.distinct()

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun WordSheet(model: WatchModel) { val asked = model.words.asked ?: return; val video = model.video; val context = LocalContext.current; val all = remember(context) { WatchTranslations.of(context) }; val shut = { model.words.asked = null }
    var word by remember(asked) { mutableStateOf(asked.word) }; var kept by remember(word) { mutableStateOf(false) }; val line = asked.line.replace('\n', ' ')
    val meant by produceState<Result<String>?>(null, word) { value = null; if (word.isNotEmpty()) value = all.translated(word) }; val whole by produceState<String?>(null, line) { value = all.translated(line).getOrNull() }
    WatchPanel(shut, full = true) { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.card).testTag("watch_word_sheet"), Arrangement.spacedBy(WatchLook.gap)) {
        Text(word.ifEmpty { string(R.string.watch_word_choose) }, color = White, style = WatchLook.page, modifier = Modifier.testTag("watch_word"))
        if (word.isNotEmpty()) meant?.let { answer -> Text(answer.getOrNull() ?: string(R.string.watch_word_no_answer), color = if (answer.isSuccess) WatchLook.accent else WatchLook.dim, style = if (answer.isSuccess) WatchLook.name else WatchLook.small, modifier = Modifier.testTag("watch_word_meant")) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH)) { wordsOf(line).forEach { one -> ToolButton(one, "watch_word_of:$one", chosen = one == word) { word = one } } }
        whole?.let { Text(it, color = White.copy(alpha = .86f), style = WatchLook.body) }
        if (word.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            PillAction(if (kept) WatchSigns.Tick else WatchSigns.Plus, string(if (kept) R.string.watch_word_kept else R.string.watch_word_keep), "watch_word_keep", light = !kept, enabled = !kept) { uiHaptic(HapticCue.Confirm); kept = true
                val one = StudyWord(word, meant?.getOrNull().orEmpty(), line, whole.orEmpty(), video, asked.atMs, System.currentTimeMillis()); model.change { keep(model.owner, Thing(ThingKind.Word, one.id, one.body(), one.at)) } }
            PillAction(WatchSigns.Seek, string(R.string.watch_word_elsewhere), "watch_word_elsewhere") { translateWritten(context, word) } }
        Box(Modifier.size(WatchLook.gap)) } } }

/** A word of the study list. */
internal data class StudyWord(val word: String, val means: String, val line: String, val lineMeans: String, val video: WatchVideo?, val atMs: Long, val at: Long) {
    val id: String get() = word.lowercase(Locale.ROOT)
    fun body(): JsonObject = buildJsonObject { put("word", word); put("means", means); put("line", line); put("lineMeans", lineMeans); put("ms", atMs); video?.let { put("video", it.id); put("title", it.title); put("channel", it.channel) } }
    companion object { fun of(thing: Thing): StudyWord { val b = thing.body; return StudyWord(b["word"].string ?: thing.id, b["means"].string.orEmpty(), b["line"].string.orEmpty(), b["lineMeans"].string.orEmpty(), b["video"].string?.let { WatchVideo(it, b["title"].string.orEmpty(), b["channel"].string.orEmpty()) }, b["ms"].long ?: 0, thing.at) } } }
/** For a program with cards: the word, what it means, and the line, with tabs between. */
internal fun studyFile(words: List<StudyWord>): String { fun one(text: String) = text.replace(Regex("[\\t\\r\\n]+"), " ").trim()
    return words.joinToString("\n") { listOf(it.word, it.means, it.line, it.lineMeans).joinToString("\t", transform = ::one) } }

/** The words that were kept: hidden meanings make cards of them, and a tap goes to where one was said. */
@Composable internal fun WatchStudyScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val list = rememberLazyListState(); val context = LocalContext.current; val scope = rememberCoroutineScope(); var hides by rememberSaveable { mutableStateOf(false) }; var turned by remember(hides) { mutableStateOf(emptySet<String>()) }
    val words by produceState<List<StudyWord>?>(null, model.owner, model.store.revision) { value = withContext(Dispatchers.IO) { runCatching { model.store.things(model.owner, ThingKind.Word).map(StudyWord::of) }.getOrDefault(emptyList()) } }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/tab-separated-values")) { to -> if (to != null) scope.launch { saveText(context, to, studyFile(words.orEmpty()), model) } }
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_study), "watch_study_top", nav::back) { if (!words.isNullOrEmpty()) WatchRound(WatchSigns.Load, string(R.string.watch_study_save), "watch_study_save") { tried(model) { file.launch("Riff words.tsv") } } } }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_study"), list, under) { val all = words ?: return@LazyColumn
        if (all.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_study_none), Modifier.padding(horizontal = WatchLook.edge)) }
        else item("cards") { SetTurn(string(R.string.watch_study_hide), string(R.string.watch_study_hide_help), hides, true, "watch_study_hide") { hides = it } }
        items(all, { it.id }) { one -> val open = !hides || one.id in turned
            Row(Modifier.fillMaxWidth().then(arrives()).clickable(role = Role.Button) { uiHaptic(); if (!open) turned = turned + one.id else one.video?.let { model.play(it, one.atMs.coerceAtLeast(1)) } }.padding(start = WatchLook.edge, top = WatchLook.badgePadH, bottom = WatchLook.badgePadH).testTag("watch_study:${one.id}"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(one.word, color = White, style = WatchLook.name); if (open && one.means.isNotEmpty()) Text(one.means, color = WatchLook.accent, style = WatchLook.body, modifier = Modifier.testTag("watch_study_means:${one.id}")); Text(lit(one.line, one.word), color = White.copy(alpha = .8f), style = WatchLook.small)
                    if (open && one.lineMeans.isNotEmpty()) Text(one.lineMeans, color = WatchLook.dim, style = WatchLook.small); one.video?.let { Text("${it.title} · ${clock((one.atMs / 1000).toInt())}", color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                WatchRound(WatchSigns.Bin, string(R.string.delete), "watch_study_bin:${one.id}") { uiHaptic(HapticCue.Remove); model.change { drop(model.owner, ThingKind.Word, one.id) } } } } } } }
