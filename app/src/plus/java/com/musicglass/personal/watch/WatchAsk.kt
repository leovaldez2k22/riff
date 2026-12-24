package com.musicglass.personal.watch

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** A message of numbered parts, as YouTube packs what a request is about. */
private fun part(field: Int, value: ByteArray): ByteArray = ByteArrayOutputStream().apply { number((field.toLong() shl 3) or 2); number(value.size.toLong()); write(value) }.toByteArray()
private fun part(field: Int, value: Int): ByteArray = ByteArrayOutputStream().apply { number(field.toLong() shl 3); number(value.toLong()) }.toByteArray()
private fun ByteArrayOutputStream.number(value: Long) { var left = value; while (left and 0x7FL.inv() != 0L) { write((left and 0x7F or 0x80).toInt()); left = left ushr 7 }; write(left.toInt()) }

/**
 * What a question about a video is asked with. The way it is packed was learnt from Morphe's Ask patch
 * (github.com/MorpheApp/morphe-patches, GPLv3): the question in one wrapper, that one in the panel's.
 */
internal fun askToken(videoId: String, question: String): String {
    fun packed(field: Int, value: ByteArray) = Base64.getUrlEncoder().encodeToString(part(field, value)).replace("=", "%3D")
    val request = part(1, 1) + part(2, videoId.toByteArray()) + part(3, question.toByteArray())
    return packed(377_091_426, part(2, "PAyouchat".toByteArray()) + part(3, packed(162, request).toByteArray()))
}
/** What a message in a live chat is sent with, for when YouTube's answer does not bring it: the channel and the video. */
internal fun chatParams(channelId: String, videoId: String): String {
    val about = part(1, part(5, part(1, channelId.toByteArray()) + part(2, videoId.toByteArray()))) + part(2, 1) + part(3, 4)
    val once = Base64.getEncoder().encodeToString(about).replace("+", "%2B").replace("/", "%2F").replace("=", "%3D")
    return Base64.getEncoder().encodeToString(once.toByteArray())
}
/** The words of an answer; blank when there are none in it. */
internal fun readAnswer(root: JsonElement?): String = root.every("youChatItemViewModel").map { words(it["text"]).trim() }.filter { it.isNotBlank() }.distinct().joinToString("\n\n")

/** A question, and what came back: neither while it is being thought about. */
@Immutable internal data class Asked(val question: String, val answer: String? = null, val trouble: String? = null)

/**
 * The AI's overview of one video and the questions about it. What YouTube shows everyone is shown by itself; its AI is asked
 * only when the user taps, for that is a question in the name of their account. [ask] is null without one.
 */
@Stable internal class VideoAsk(val videoId: String, given: String, private val scope: CoroutineScope, private val public: suspend (String) -> String?, private val ask: (suspend (String, String) -> Result<String>)?) {
    val canAsk = ask != null
    var summary by mutableStateOf(given); private set
    var overview by mutableStateOf<Asked?>(null); private set
    var asked by mutableStateOf(emptyList<Asked>()); private set
    val busy get() = asked.lastOrNull().let { it != null && it.answer == null && it.trouble == null }
    private var looked = false
    /** An account is not always given the summary that everyone else sees. */
    suspend fun look() { if (looked || summary.isNotBlank() || ask == null) return; looked = true; summary = public(videoId).orEmpty() }
    fun sumUp(question: String) { if (overview.let { it != null && it.trouble == null }) return; overview = Asked(question); scope.launch { overview = answer(question).let { if (it.answer != null && it.answer.length < SHORTEST) Asked(question, trouble = it.answer) else it } } }
    fun put(question: String) { if (busy || question.isBlank()) return; asked = asked + Asked(question); scope.launch { val answer = answer(question); asked = asked.dropLast(1) + answer } }
    private suspend fun answer(question: String): Asked = ask!!(videoId, question).fold({ Asked(question, it) }, { Asked(question, trouble = it.message.orEmpty()) })
    /** Shorter than this it is no overview but an apology. */
    private companion object { const val SHORTEST = 80 }
}

/** What stands on the page: the overview when there is one, otherwise the way to it. Nothing where neither can be had. */
@Composable internal fun Overview(ask: VideoAsk, modifier: Modifier = Modifier, onQuestions: () -> Unit) {
    LaunchedEffect(ask) { ask.look() }
    val overview = ask.overview; val words = ask.summary.ifBlank { overview?.answer.orEmpty() }; if (words.isBlank() && !ask.canAsk) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        if (words.isNotBlank()) SummaryCard(words) else { val wanted = string(R.string.watch_ask_overview); val waits = overview != null && overview.trouble == null
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(!waits, role = Role.Button) { uiHaptic(); ask.sumUp(wanted) }
                .animateContentSize(GlassMotion.settle(LocalMotionPolicy.current)).padding(WatchLook.badgeEdge).testTag("watch_overview"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
                if (waits) CircularProgressIndicator(Modifier.size(WatchLook.card), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) else Icon(Icons.Rounded.AutoAwesome, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.card))
                Column(Modifier.weight(1f)) { Text(string(R.string.watch_summary), color = White, style = WatchLook.button)
                    Text(if (waits) string(R.string.watch_ask_thinking) else overview?.trouble?.let { it.ifBlank { string(R.string.watch_ask_none) } + " " + string(R.string.watch_ask_again) } ?: string(R.string.watch_overview_get), color = WatchLook.dim, style = WatchLook.small) } } }
        if (ask.canAsk) Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onQuestions() }.padding(horizontal = WatchLook.edge).testTag("watch_ask_open"), contentAlignment = Alignment.Center) { Text(string(R.string.watch_ask_question), color = White, style = WatchLook.button) }
    }
}

/** Questions about the video, one under the other, with their answers. */
@Composable internal fun ColumnScope.AskSheet(ask: VideoAsk, model: WatchModel, pulls: Modifier, onClose: () -> Unit, onSeek: (Int) -> Unit) {
    val list = rememberLazyListState(); val context = LocalContext.current; val straight = model.choices.on(WatchSwitch.Straight)
    LaunchedEffect(ask.asked) { if (ask.asked.isNotEmpty()) list.animateScrollToItem(ask.asked.lastIndex) }
    SheetHeading(string(R.string.watch_ask_title), "watch_ask_close", pulls, onClose)
    LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("watch_ask_list"), list, contentPadding = PaddingValues(horizontal = WatchLook.edge, vertical = WatchLook.gap), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        if (ask.asked.isEmpty()) items(FIRST_QUESTIONS.size, { it }) { at -> val question = string(FIRST_QUESTIONS[at])
            Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); ask.put(question) }.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise).testTag("watch_ask_first:$at"), contentAlignment = Alignment.Center) { Text(question, color = White, style = WatchLook.button) } }
        itemsIndexed(ask.asked) { at, one -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            Box(Modifier.align(Alignment.End).padding(start = WatchLook.touch).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).padding(WatchLook.badgeEdge)) { Text(one.question, color = White, style = WatchLook.body) }
            when { one.answer != null -> SelectionContainer { Text(remember(one) { written(one.answer, emptyList(), onSeek) { openWritten(context, it, straight) } }, color = White.copy(alpha = .92f), style = WatchLook.body, modifier = Modifier.testTag("watch_answer:$at")) }
                one.trouble != null -> Text(one.trouble.ifBlank { string(R.string.watch_ask_none) }, color = WatchLook.dim, style = WatchLook.body)
                else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { CircularProgressIndicator(Modifier.size(WatchLook.card), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV); Text(string(R.string.watch_ask_thinking), color = WatchLook.dim, style = WatchLook.body) } } } }
        item("note") { Text(string(R.string.watch_summary_note), color = WatchLook.dim, style = WatchLook.small) }
    }
    WriteBar(string(R.string.watch_ask_title), true, "watch_ask_write", faces = false) { question -> if (ask.busy) false else { ask.put(question); true } }
}
private val FIRST_QUESTIONS = listOf(R.string.watch_ask_points, R.string.watch_ask_who, R.string.watch_ask_more)
