package com.musicglass.personal.watch

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.metrolist.innertubex.fetchCaptionText
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.VideoWords
import com.musicglass.personal.WordsBehind
import com.musicglass.personal.WordsLook
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.ownServer
import com.musicglass.personal.string
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

/** One of the captions YouTube has for a video. [auto]: written by a machine. */
internal data class WordTrack(val url: String, val language: String, val name: String, val auto: Boolean)
/** What is said from [startMs] to [endMs]; each part with how much later than the line it is said. */
internal data class SpokenLine(val startMs: Long, val endMs: Long, val parts: List<Pair<Long, String>>)

internal fun readWordTracks(root: JsonElement?): List<WordTrack> = root["captions"]["playerCaptionsTracklistRenderer"]["captionTracks"].list.mapNotNull { one ->
    WordTrack(one["baseUrl"].string?.takeIf { it.startsWith("https://www.youtube.com/api/timedtext") } ?: return@mapNotNull null, one["languageCode"].string ?: return@mapNotNull null,
        (one["name"]["simpleText"].string ?: one["name"]["runs"].list.joinToString("") { it["text"].string.orEmpty() }).take(80), one["kind"].string == "asr") }
internal fun readSpoken(root: JsonElement?): List<SpokenLine> = root["events"].list.mapNotNull { one ->
    val start = one["tStartMs"].string?.toLongOrNull() ?: return@mapNotNull null; val parts = one["segs"].list.map { (it["tOffsetMs"].string?.toLongOrNull() ?: 0L) to it["utf8"].string.orEmpty() }
    if (parts.all { it.second.isBlank() }) null else SpokenLine(start, start + (one["dDurationMs"].string?.toLongOrNull() ?: 0L), parts) }.sortedBy { it.startMs }

/** The words at [ms]. A machine's lines overlap, so the last two show, the newest word by word unless [whole]. */
internal fun List<SpokenLine>.at(ms: Long, whole: Boolean): String { var last = binarySearch { it.startMs.compareTo(ms) }; if (last < 0) last = -last - 2; while (last + 1 < size && this[last + 1].startMs <= ms) last++
    return (maxOf(0, last - 1)..last).map(::get).filter { ms < it.endMs }
        // Some tracks carry every line twice, one as the shadow of the other.
        .map { line -> line.parts.filter { whole || line.startMs + it.first <= ms }.joinToString("") { it.second }.trim() }.distinct().joinToString("\n").trim() }

/** The track shown for [language], and what it has to be translated to; null when there is nothing to show. [auto]: 0 a machine's are welcome, 1 only when there are no others, 2 never. */
internal fun chooseTrack(tracks: List<WordTrack>, language: String, auto: Int): Pair<WordTrack, String?>? {
    fun WordTrack.isIn() = this.language.substringBefore('-') == language.substringBefore('-')
    val people = tracks.filter { !it.auto }; val machine = if (auto == 2 || auto == 1 && people.isNotEmpty()) emptyList() else tracks.filter { it.auto }
    people.firstOrNull { it.language == language }?.let { return it to null }
    (people + machine).firstOrNull { it.isIn() }?.let { return it to null }
    return ((people + machine).firstOrNull() ?: return null) to language
}
internal fun WordTrack.asked(to: String?, form: String = "json3") = url.replace(Regex("&(fmt|tlang)=[^&]*"), "") + "&fmt=$form" + if (to == null) "" else "&tlang=$to"

/** The languages captions can be chosen in; the first stands for the phone's own. */
internal val WORD_LANGUAGES = listOf("", "en", "hi", "es", "ar", "bn", "de", "fr", "gu", "id", "it", "ja", "ko", "ml", "mr", "nl", "pa", "pl", "pt", "ru", "ta", "te", "th", "tr", "uk", "ur", "vi", "zh-Hans", "zh-Hant")
internal fun wordLanguage(at: Int): String = WORD_LANGUAGES.getOrNull(at)?.ifEmpty { null } ?: Locale.getDefault().language
internal fun languageName(code: String): String = Locale.forLanguageTag(code).let { it.getDisplayName(Locale.getDefault()).replaceFirstChar { first -> first.titlecase(Locale.getDefault()) } }

/** The captions of the video that plays. */
@Stable internal class WatchWords(private val context: Context, private val catalog: WatchCatalog, private val choices: WatchChoices, private val kept: (String) -> Pair<String, List<SpokenLine>>? = { null }, private val place: () -> Pair<String, Long>) {
    /** What the video has; null until it is known. */
    var tracks by mutableStateOf<List<WordTrack>?>(null); private set
    var chosen by mutableStateOf<WordTrack?>(null)
    /** Captions from a file of the user's own, with its name. They go before what YouTube has. */
    var mine by mutableStateOf<Pair<String, List<SpokenLine>>?>(null); private set
    fun own(video: WatchVideo, file: Pair<String, List<SpokenLine>>?) { if (of == video.id || of.isEmpty()) mine = file }
    /** How much later than their time the words of this video come. */
    var shiftMs by mutableLongStateOf(0)
    /** A word that was tapped. */
    var asked by mutableStateOf<WordAsked?>(null)
    fun ask(line: String, word: String, atMs: Long) { asked = WordAsked(line, word, atMs) }
    private var of = ""
    private fun fileOf(id: String) = try { kept(id) } catch (_: android.database.SQLException) { null } catch (_: IllegalArgumentException) { null }
    private suspend fun look(video: WatchVideo) { if (of == video.id && tracks != null) return; if (of != video.id) { shiftMs = 0; mine = null }; of = video.id; tracks = null; chosen = null; mine = withContext(Dispatchers.IO) { fileOf(video.id) }; tracks = catalog.words(video.id).getOrNull() }
    suspend fun offer(video: WatchVideo) { if (!inStream(video) && !video.live) look(video) }
    /** Whether the stream has the words itself: a film of the user's own server, or a video kept with them. */
    fun inStream(video: WatchVideo) = ownServer(video.id) || KeepStore.get(context).let { it.media(mediaIdOf(video.id)) != null && it.of(mediaIdOf(video.id))?.words?.isNotEmpty() == true }

    /** Says the words of [video] while it plays. It ends with its coroutine. */
    suspend fun follow(video: WatchVideo) {
        val language = wordLanguage(choices.pick(WatchPick.WordsLanguage)); VideoWords.language = language
        VideoWords.look = WordsLook(choices.pick(WatchPick.WordsSize) / 100f, WordsBehind.entries[choices.pick(WatchPick.WordsBehind)], choices.pick(WatchPick.WordsColour))
        if (!PlaybackModes.words || video.live || withContext(Dispatchers.IO) { inStream(video) }) return
        try { look(video); mine?.let { file -> while (true) { val (id, ms) = place(); VideoWords.line = if (id == mediaIdOf(video.id)) file.second.at(ms - shiftMs, whole = true) else ""; delay(EACH) } }; val all = tracks ?: return; val auto = choices.pick(WatchPick.WordsAuto); val whole = choices.on(WatchSwitch.WordsWhole)
            val (track, to) = chosen?.let { it to null } ?: chooseTrack(all, language, auto) ?: return
            val lines = catalog.spoken(track, to).getOrNull() ?: return; val second = choices.pick(WatchPick.WordsSecond).takeIf { it > 0 }?.let { at -> chooseTrack(all, wordLanguage(at), auto)?.takeIf { it != track to to }?.let { catalog.spoken(it.first, it.second).getOrNull() } }.orEmpty()
            while (true) { val (id, ms) = place(); val mine = id == mediaIdOf(video.id); VideoWords.line = if (mine) lines.at(ms - shiftMs, whole) else ""; VideoWords.second = if (mine) second.at(ms - shiftMs, whole = true) else ""; delay(EACH) }
        } finally { VideoWords.line = ""; VideoWords.second = "" }
    }
    private companion object { const val EACH = 100L }
}
/** Watches the volume while captions are wanted for a silent phone. */
internal suspend fun watchQuiet(context: Context) { val audio = context.getSystemService(AudioManager::class.java)
    try { while (true) { PlaybackModes.quiet = audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0; delay(700) } } finally { PlaybackModes.quiet = false } }

/** Off, or one of the captions there are. */
@Composable internal fun ColumnScope.WordChoices(video: WatchVideo, model: WatchModel, onClose: () -> Unit) {
    val words = model.words; val inside = words.inStream(video); LaunchedEffect(video.id) { words.offer(video) }
    fun tick(on: Boolean) = if (on) "✓" else ""
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from -> if (from != null) scope.launch { model.takeCaptions(context, video, from); onClose() } }
    WatchMenuRow(null, string(R.string.watch_off), "watch_words_off", tick(!PlaybackModes.captions)) { PlaybackModes.captions = false; onClose() }
    if (inside) { VideoWords.inStream.forEachIndexed { at, name -> WatchMenuRow(null, name.ifBlank { string(R.string.watch_words_track_x, at + 1) }, "watch_words:$at", tick(PlaybackModes.captions && VideoWords.shown == at)) { VideoWords.picked = at; PlaybackModes.captions = true; onClose() } } }
    else { val shown = words.chosen ?: words.tracks?.let { chooseTrack(it, wordLanguage(model.choices.pick(WatchPick.WordsLanguage)), model.choices.pick(WatchPick.WordsAuto)) }?.takeIf { it.second == null }?.first
        words.tracks?.let { all -> val mine = wordLanguage(model.choices.pick(WatchPick.WordsLanguage))
            if (all.isNotEmpty() && all.none { it.language.substringBefore('-') == mine.substringBefore('-') }) WatchMenuRow(null, string(R.string.watch_words_translated, languageName(mine)), "watch_words_translated", tick(PlaybackModes.captions && words.chosen == null)) { words.chosen = null; PlaybackModes.captions = true; onClose() }
            if (words.mine == null) all.sortedByDescending { it.language.substringBefore('-') == mine.substringBefore('-') }.forEach { one -> WatchMenuRow(null, one.name, "watch_words:${one.language}${if (one.auto) ":auto" else ""}", tick(PlaybackModes.captions && one == shown)) { words.chosen = one; PlaybackModes.captions = true; onClose() } } } }
    if (!inside && !video.live) { words.mine?.let { own -> WatchMenuRow(null, own.first, "watch_words_mine", tick(PlaybackModes.captions)) { PlaybackModes.captions = true; onClose() }
            WatchMenuRow(WatchSigns.Bin, string(R.string.watch_words_file_out), "watch_words_file_out") { words.own(video, null); model.change { drop(model.owner, ThingKind.Words, video.id) }; onClose() } }
        WatchMenuRow(WatchSigns.Plus, string(R.string.watch_words_file), "watch_words_file") { tried(model) { file.launch(arrayOf("application/x-subrip", "text/*", "application/octet-stream")) } }
        if (words.mine != null || words.tracks?.isNotEmpty() == true) WordsPlace(model) }
    if (if (inside) VideoWords.inStream.isEmpty() else words.tracks?.isEmpty() == true) Text(string(R.string.watch_words_none), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap).testTag("watch_words_none"))
}
