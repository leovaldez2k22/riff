package com.musicglass.personal.watch

import kotlinx.serialization.json.JsonArray
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.GlassMotion
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Something many comments of a video are about, in a few words of YouTube's AI, with one of them; [token] brings the others. */
@Immutable internal data class CommentTopic(val title: String, val sample: String, val face: String?, val token: String)

/** The topics of a video's comments; empty where YouTube made none. */
internal fun readTalkTopics(root: JsonElement?): List<CommentTopic> = root.first("commentTopicsModel").let { it["items"] ?: it.first("items") }.list.mapNotNull { one ->
    val first = one["comments"].list.firstOrNull()
    CommentTopic(one["topicSummary"]["content"].string?.trim()?.ifBlank { null } ?: return@mapNotNull null, first["commentText"]["content"].string.orEmpty().trim(), first["avatar"].first("sources").list.lastOrNull()["url"].string,
        one["onTap"].first("reloadContinuationData")["continuation"].string ?: return@mapNotNull null)
}

/** What YouTube tells of a video's hype: a few numbers with what each means, how it all works, and for who is signed in the way to give points. */
@Immutable internal data class HypePanel(val facts: List<Pair<String, String>>, val parts: List<Pair<String, String>>, val give: HypeCommand?)
/** What the button under YouTube's own panel sends: where to, and with what. */
@Immutable internal data class HypeCommand(val path: String, val body: JsonObject)

internal fun readHype(root: JsonElement?): HypePanel? {
    val facts = mutableListOf<Pair<String, String>>(); val parts = mutableListOf<Pair<String, String>>()
    root.every("basicContentViewModel").forEach { one -> val head = one["headline"]["content"].string.orEmpty().trim(); val below = one["paragraphs"].list
        if (head.isNotBlank() && below.size == 1 && below[0]["headline"] == null) facts += head to below[0]["text"]["content"].string.orEmpty().trim()
        else below.forEach { part -> val title = part["headline"]["content"].string.orEmpty().trim(); val text = part["text"]["content"].string.orEmpty().trim(); if (title.isNotBlank() && text.isNotBlank()) parts += title to text } }
    if (facts.isEmpty() && parts.isEmpty()) return null
    return HypePanel(facts, parts, givesHype(root))
}
/** The command in [root], a panel or the answer to a video, that gives points. */
internal fun givesHype(root: JsonElement?): HypeCommand? = when (root) { is JsonObject -> (if ("commandMetadata" in root) hypeCommand(root) else null) ?: root.values.firstNotNullOfOrNull(::givesHype); is JsonArray -> root.firstNotNullOfOrNull(::givesHype); else -> null }
/** What in [root] is named after hype: names and paths alone, never what they hold. */
internal fun hypeNames(root: JsonElement?): Set<String> = buildSet { fun look(node: JsonElement?) { when (node) { is JsonArray -> node.forEach(::look); is JsonObject -> node.forEach { (name, value) -> if (name.contains("hype", true)) add(name); if (name == "apiUrl") value.string?.takeIf { it.contains("hype", true) }?.let(::add); look(value) }; else -> Unit } }; look(root) }
/** Only a command that itself is about hype counts, and none that merely asks for something; anything else is left alone. */
internal fun hypeCommand(command: JsonElement?): HypeCommand? {
    val path = command["commandMetadata"]["webCommandMetadata"]["apiUrl"].string?.removePrefix("/youtubei/v1/") ?: return null
    if (!path.contains("hype", ignoreCase = true) || !SAFE_PATH.matches(path) || ASKS.containsMatchIn(path)) return null
    val body = (command as? JsonObject)?.entries?.firstOrNull { (name, value) -> value is JsonObject && (name.endsWith("Endpoint") || name.endsWith("Command")) }?.value as? JsonObject ?: return null
    return HypeCommand(path, body)
}
private val SAFE_PATH = Regex("[a-z_]+(/[a-z_]+)*")
private val ASKS = Regex("(^|[/_])(get|list|browse|leaderboard)([/_]|$)")

/** The parts of the comments that lie beside each other. */
internal enum class TalkPart { Comments, Topics, Hype }

/** What the comments are about; one of them opens the comments it was drawn from. */
@Composable internal fun TopicsPage(topics: List<CommentTopic>, onOpen: (CommentTopic) -> Unit) = LazyColumn(Modifier.fillMaxSize().testTag("watch_topics_list"), contentPadding = PaddingValues(start = WatchLook.edge, end = WatchLook.edge, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    item("said") { Row(Modifier.padding(vertical = WatchLook.badgePadV), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Icon(Icons.Rounded.AutoAwesome, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.card)); Text(string(R.string.watch_topics_by), color = WatchLook.dim, style = WatchLook.small) } }
    items(topics, { it.token }) { one -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onOpen(one) }.padding(WatchLook.badgeEdge).testTag("watch_topic:${one.title}"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadH)) { Text(one.title, color = White, style = WatchLook.name)
            if (one.sample.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { WatchFace(one.face, "", WatchLook.card); Text(one.sample, color = White.copy(alpha = .8f), style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = WatchLook.dim) } }
}

/** The points a video was given, what YouTube tells of them, and the button that gives some. */
@Composable internal fun HypePage(details: WatchDetails, model: WatchModel) {
    var panel by remember(details.video.id) { mutableStateOf<HypePanel?>(null) }; var trouble by remember(details.video.id) { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    var gives by remember { mutableStateOf(false) }; var given by remember(details.video.id) { mutableStateOf(false) }; val scope = rememberCoroutineScope(); val context = LocalContext.current
    LaunchedEffect(details.video.id, tries) { trouble = null; model.hype(details).onSuccess { panel = it }.onFailure { trouble = it } }
    val youTube = { if (!openInYouTube(context, details.video.id)) model.notice(string(R.string.watch_no_youtube)) }
    LazyColumn(Modifier.fillMaxSize().testTag("watch_hype_page"), contentPadding = PaddingValues(start = WatchLook.edge, end = WatchLook.edge, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
        item("points") { Column(Modifier.fillMaxWidth().padding(top = WatchLook.edge), Arrangement.spacedBy(WatchLook.badgePadV), Alignment.CenterHorizontally) {
            Box(Modifier.size(WatchLook.bigPlay).clip(CircleShape).background(WatchLook.pill), contentAlignment = Alignment.Center) { HypeStar(Modifier.size(WatchLook.bigPlayIcon)) }
            val much = details.hype.substringBefore(' '); val counted = much.any(Char::isDigit)
            Text(if (counted) much else details.hype, color = White, style = WatchLook.title, modifier = Modifier.semantics { heading() }); if (counted) Text(details.hype.substringAfter(' '), color = WatchLook.dim, style = WatchLook.small) } }
        val known = panel
        if (known == null) item("wait") { if (trouble != null) ContentProblem(trouble?.message, { tries++ }) else Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) } }
        else {
            if (known.facts.isNotEmpty()) item("facts") { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.gap)) { known.facts.forEach { (much, what) -> Column(Modifier.weight(1f).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).padding(WatchLook.badgeEdge), horizontalAlignment = Alignment.CenterHorizontally) { Text(much, color = White, style = WatchLook.page, maxLines = 1); Text(what, color = WatchLook.dim, style = WatchLook.small, maxLines = 1) } } } }
            item("give") { val give = known.give ?: details.hypeGive
                if (give != null && watchActs) Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clip(CircleShape).background(if (given) WatchLook.pill else WatchLook.chosen).clickable(enabled = !gives && !given, role = Role.Button) { uiHaptic(HapticCue.Confirm); gives = true
                    scope.launch { model.acts.hype(give).onSuccess { given = true; model.notice(string(R.string.watch_hyped)) }.onFailure { model.notice(it.message.orEmpty()) }; gives = false } }.testTag("watch_hype_give"), contentAlignment = Alignment.Center) { Text(string(if (given) R.string.watch_hyped else R.string.watch_hype_this), color = if (given) White else WatchLook.onChosen, style = WatchLook.button) }
                else Column(Modifier.fillMaxWidth()) { if (!model.signedIn) Text(string(R.string.watch_hype_sign_in), color = WatchLook.dim, style = WatchLook.small); WatchMenuRow(Icons.Rounded.OpenInNew, string(R.string.watch_open_youtube), "watch_open_youtube") { youTube() } } }
            items(known.parts, { it.first }) { (title, text) -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(title, color = White, style = WatchLook.name, modifier = Modifier.semantics { heading() }); Text(text, color = White.copy(alpha = .82f), style = WatchLook.body) } }
        }
    }
}

/** The dots that say how many cards lie beside each other; the one that shows is drawn out. */
@Composable internal fun PageDots(count: Int, at: Int) = Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH), verticalAlignment = Alignment.CenterVertically) { repeat(count) { val wide by animateDpAsState(if (it == at) WatchLook.inset else WatchLook.dot, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "page dot"); Box(Modifier.size(wide, WatchLook.dot).background(if (it == at) White else Color.White.copy(alpha = .3f), CircleShape)) } }
/** The star of the hype, the only colour on its card. */
@Composable internal fun HypeStar(modifier: Modifier) = Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.linearGradient(HYPE), blendMode = BlendMode.SrcIn) })
private val HYPE = listOf(Color(0xFFFFC83D), Color(0xFFFF7A3C), Color(0xFFFF4D9D))
