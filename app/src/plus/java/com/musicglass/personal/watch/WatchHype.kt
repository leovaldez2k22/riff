package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.RiffBackHandler
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * Hype: points viewers give to a new video of a smaller channel. YouTube's large site only tells how many a video has; the
 * button that gives some comes with its site for phones, and may first name another panel that has to be asked for.
 */

/**
 * What YouTube tells of a video's hype: a few numbers with what each means, how it all works, and for who is signed in the
 * way to give points. [ask] is a further panel to look into, [button] what YouTube writes on its own button.
 */
@Immutable internal data class HypePanel(val facts: List<Pair<String, String>>, val parts: List<Pair<String, String>>, val give: HypeCommand?, val ask: HypeAsk? = null, val button: String = "", val help: String = "", val points: String = "")
/** What the button sends: where to, with what, and whether it came from the site for phones. */
@Immutable internal data class HypeCommand(val path: String, val body: JsonObject, val phone: Boolean = false)
/** What a panel is asked for with. */
@Immutable internal data class HypeAsk(val body: JsonObject, val phone: Boolean = false)
/** The Hype button under a video. [open]: points can be given now, and not only looked at. */
@Immutable internal data class HypeOffer(val title: String, val help: String, val button: String, val points: String, val open: Boolean, val give: HypeCommand?, val ask: HypeAsk?)

internal fun readHype(root: JsonElement?, phone: Boolean = false): HypePanel? {
    val facts = mutableListOf<Pair<String, String>>(); val parts = mutableListOf<Pair<String, String>>()
    root.every("basicContentViewModel").forEach { one -> val head = words(one["headline"]).trim(); val below = one["paragraphs"].list
        if (head.isNotBlank() && below.size == 1 && below[0]["headline"] == null) facts += head to words(below[0]["text"]).trim()
        else below.forEach { part -> val title = words(part["headline"]).trim(); val text = words(part["text"]).trim(); if (title.isNotBlank() && text.isNotBlank()) parts += title to text } }
    val give = givesHype(root, phone); val ask = if (give == null) asksHype(root, phone) else null
    if (facts.isEmpty() && parts.isEmpty() && give == null && ask == null) return null
    return HypePanel(facts, parts, give, ask, points = hypePoints(root))
}

/** The button for hype in the answer to a video; null where YouTube puts none, as for a video that is too old. */
internal fun readHypeOffer(root: JsonElement?): HypeOffer? {
    val card = root.first("hypeTeaserCarouselItemViewModel") ?: root.first("hypeTeaserCarouselItemModel").let { it["data"] ?: it }
    if (card == null) { val give = givesHype(root, true); return give?.let { HypeOffer("", "", "", hypePoints(root), true, it, null) } }
    // Which of its buttons counts stands apart from the card, among what may change while the page is open.
    val states = root.every("hypeTeaserEntity"); val state = (states.firstOrNull { it["key"].string != null && it["key"].string == card["hypeTeaserEntityKey"].string } ?: states.firstOrNull())["buttonState"].string.orEmpty()
    val open = !state.endsWith("LEADERBOARD"); val button = (if (!open) card["leaderboardButton"] else if (state.endsWith("HYPE_AGAIN")) card["hypeAgainButton"] ?: card["hypeButton"] else card["hypeButton"] ?: card["hypeAgainButton"]).let { it["buttonViewModel"] ?: it }
    val give = if (open) givesHype(button, true) else null
    return HypeOffer(words(card["title"]).trim(), words(card["description"]).trim(), words(button["titleFormatted"] ?: button["title"]).trim(), hypePoints(root), open, give, if (open && give == null) asksHype(button, true) else null)
}
/** "10,850 hype points", put together from the count YouTube keeps apart. */
private fun hypePoints(root: JsonElement?): String { val one = root.first("hypePointsEntity") ?: return ""; val many = words(one["expandedRollToNumber"]["text"]).ifBlank { words(one["compactRollToNumber"]["text"]) }.trim()
    return if (many.isEmpty()) "" else (many + " " + one["hypePointsFactoidLabel"].string.orEmpty().lowercase()).trim() }

/** The command in [root], a panel or the answer to a video, that gives points. */
internal fun givesHype(root: JsonElement?, phone: Boolean = false): HypeCommand? = when (root) { is JsonObject -> (if ("commandMetadata" in root) hypeCommand(root, phone) else null) ?: root.values.firstNotNullOfOrNull { givesHype(it, phone) }; is JsonArray -> root.firstNotNullOfOrNull { givesHype(it, phone) }; else -> null }
/** Only a command that itself is about hype counts: none that merely asks for something, and none that costs money. Anything else is left alone. */
internal fun hypeCommand(command: JsonElement?, phone: Boolean = false): HypeCommand? {
    val path = command["commandMetadata"]["webCommandMetadata"]["apiUrl"].string?.removePrefix("/youtubei/v1/") ?: return null
    val all = (command as? JsonObject)?.entries?.filter { (name, value) -> value is JsonObject && (name.endsWith("Endpoint") || name.endsWith("Command") || name.contains("hype", true)) }.orEmpty(); val (name, body) = all.firstOrNull { it.key.contains("hype", true) } ?: all.firstOrNull() ?: return null
    if (!path.contains("hype", ignoreCase = true) && !name.contains("hype", ignoreCase = true) || !SAFE_PATH.matches(path) || NOT_GIVING.containsMatchIn(path) || PAID.containsMatchIn(path) || PAID.containsMatchIn(name)) return null
    return HypeCommand(path, body as JsonObject, phone)
}
private val SAFE_PATH = Regex("[a-z0-9_]+(/[a-z0-9_]+)*")
private val NOT_GIVING = Regex("(^|[/_])(get|list|browse|leaderboard|next|search|player|like|dislike|removelike|subscription|comment|playlist|feedback|share)([/_]|$)")
private val PAID = Regex("buy|purchase|pay|checkout|transaction|order|cart", RegexOption.IGNORE_CASE)

/** The next panel a button of hype's opens, in the shapes YouTube names one: by its name and what it is asked with, or by a token. */
internal fun asksHype(root: JsonElement?, phone: Boolean = false): HypeAsk? {
    fun named(id: String?, params: String?) = id?.takeIf { it.contains("hype", true) }?.let { HypeAsk(buildJsonObject { put("panelId", it); params?.let { put("params", it) } }, phone) }
    root.every("requestTemplate").firstNotNullOfOrNull { named(it["panelId"].string, it["params"].string) }?.let { return it }
    root.every("showEngagementPanelEndpoint").firstNotNullOfOrNull { one -> named(one["identifier"]["tag"].string ?: one["panelIdentifier"].string, one["globalConfiguration"]["params"].string ?: one["params"].string) }?.let { return it }
    return root.every("continuationCommand").firstOrNull { it["request"].string.orEmpty().endsWith("GET_PANEL") }?.get("token").string?.let { HypeAsk(buildJsonObject { put("continuation", it) }, phone) }
}

/** What in [root] is named after hype: names and paths alone, never what they hold. */
internal fun hypeNames(root: JsonElement?): Set<String> = buildSet { fun look(node: JsonElement?) { when (node) { is JsonArray -> node.forEach(::look); is JsonObject -> node.forEach { (name, value) -> if (name.contains("hype", true)) add(name); if (name == "apiUrl") value.string?.takeIf { it.contains("hype", true) }?.let(::add); look(value) }; else -> Unit } }; look(root) }
/** The same for the log of a test build, with what the buttons beside those names would do. */
internal fun hypeShape(root: JsonElement?): String { val cards = root.every("hypeTeaserCarouselItemViewModel") + root.every("hypeButton") + root.every("hypeAgainButton")
    val commands = buildSet { fun look(node: JsonElement?) { when (node) { is JsonArray -> node.forEach(::look); is JsonObject -> node.forEach { (name, value) -> if (name.endsWith("Endpoint") || name.endsWith("Command")) add(name); look(value) }; else -> Unit } }; (cards.ifEmpty { listOf(root["content"]) }).forEach(::look) }
    return "names=${hypeNames(root).take(24)} commands=${commands.take(24)} paths=${(cards.ifEmpty { listOf(root["content"]) }).flatMap { it.every("apiUrl") }.mapNotNull { it.string }.distinct().take(12)} panels=${root.every("showEngagementPanelEndpoint").mapNotNull { it["identifier"]["tag"].string }.distinct().take(12)}" }

private val FRESH = Regex("(\\d+) (second|minute|hour|day)s? ago"); private val AGED = Regex(" (day|week|month|year)s? ago$"); private val COUNT = Regex("([\\d.,]+)\\s?([KMB]?)\\b")
/** YouTube takes points for a week, and for channels under half a million. What cannot be read from [details] may be. */
internal fun mayHype(details: WatchDetails): Boolean { val video = details.video; if (video.live || video.upcoming || video.short) return false; if (details.hype.isNotBlank()) return true
    val age = video.age.lowercase(); val fresh = FRESH.find(age)?.let { it.groupValues[2] != "day" || it.groupValues[1].toInt() <= HYPE_DAYS } ?: !AGED.containsMatchIn(age)
    val (much, size) = COUNT.find(details.channel?.subscribers.orEmpty())?.destructured ?: return fresh; return fresh && size !in listOf("M", "B") && !(size == "K" && (much.replace(",", "").toFloatOrNull() ?: 0f) >= HYPE_FANS_K) }
private const val HYPE_DAYS = 7; private const val HYPE_FANS_K = 500f

/** Finds the way to give a video points, panel after panel, and remembers which videos have a Hype button at all. */
internal class WatchHypes(private val acts: WatchActs, private val extras: WatchExtras, private val signedIn: () -> Boolean) {
    private val offers = mutableStateMapOf<String, HypeOffer?>()
    fun of(videoId: String): HypeOffer? = offers[videoId]
    /** Asked once for a video that may have one; [again] after points were given. */
    suspend fun learn(details: WatchDetails, again: Boolean = false) { val id = details.video.id; if (!signedIn() || !watchActs || !isVideoId(id) || !mayHype(details) || !again && id in offers) return
        if (offers.size > KNOWN) offers.clear(); acts.hypeOffer(id).onSuccess { offers[id] = it } }

    /** Everything for the page about hype. Without a way to give points it still tells what there is to tell. */
    suspend fun panel(details: WatchDetails, again: Boolean = false): Result<HypePanel> { val params = details.hypeParams
        fun told(phone: Boolean) = params?.let { HypeAsk(buildJsonObject { put("panelId", HYPE_PANEL); put("params", it) }, phone) }
        if (!signedIn() || !watchActs) return if (params == null) Result.success(NOTHING) else extras.hype(params)?.let { Result.success(it.copy(give = null)) } ?: Result.failure(IOException(string(R.string.youtube_music_could_not_load_this_content)))
        learn(details, again); val offer = of(details.video.id); var give = offer?.give ?: details.hypeGive; var told: HypePanel? = null; var trouble: Throwable? = null; val asked = HashSet<HypeAsk>()
        // The button's own panel first, then the one that explains, as each of the two sites knows it.
        val left = ArrayDeque(listOfNotNull(offer?.ask, told(false), told(true)))
        while (left.isNotEmpty() && asked.size < PANELS) { val next = left.removeFirst(); if (!asked.add(next) || give != null && told != null) continue
            acts.hypePanel(next).onSuccess { panel -> if (give == null) give = panel.give; panel.ask?.let(left::addFirst); told = told?.let { it.copy(facts = it.facts.ifEmpty { panel.facts }, parts = it.parts.ifEmpty { panel.parts }) } ?: panel }.onFailure { trouble = it } }
        if (told == null && offer == null) trouble?.let { return Result.failure(it) }
        return Result.success((told ?: NOTHING).copy(give = give.takeIf { offer?.open != false }, button = offer?.button.orEmpty(), help = offer?.help.orEmpty(), points = offer?.points.orEmpty().ifBlank { told?.points.orEmpty() })) }
    private companion object { const val PANELS = 5; const val KNOWN = 200; val NOTHING = HypePanel(emptyList(), emptyList(), null) }
}

/** What stands on the card and at the top of the page: how many points there are, or that it can be the first to get some. */
internal fun hypeSaid(details: WatchDetails, offer: HypeOffer?): String = details.hype.ifBlank { offer?.points.orEmpty() }.ifBlank { offer?.title.orEmpty() }.ifBlank { string(R.string.watch_hype_first) }

/** The points a video was given, what YouTube tells of them, the button that gives some, and the list of those hyped the most. */
@Composable internal fun HypePage(details: WatchDetails, model: WatchModel, onOpen: (WatchVideo) -> Unit) { var board by remember { mutableStateOf(false) }; val motion = LocalMotionPolicy.current
    RiffBackHandler(board, motion.reduced) { board = false }
    AnimatedContent(board, Modifier.fillMaxSize(), { val way = if (targetState) 1 else -1; if (motion.reduced) (fadeIn() togetherWith fadeOut()) else (slideInHorizontally(GlassMotion.settle(motion)) { it * way / 4 } + fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith slideOutHorizontally(GlassMotion.exit(GlassMotion.selectionMs, motion)) { -it * way / 4 } + fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) using SizeTransform(false) }, label = "hype") { list ->
        if (list) HypeBoard(model, { board = false }, onOpen) else HypeOfVideo(details, model) { board = true } } }

private val under @Composable get() = PaddingValues(start = WatchLook.edge, end = WatchLook.edge, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under)
@Composable private fun Waits() = Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) }

@Composable private fun HypeOfVideo(details: WatchDetails, model: WatchModel, onBoard: () -> Unit) { val id = details.video.id; val motion = LocalMotionPolicy.current
    var panel by remember(id) { mutableStateOf<HypePanel?>(null) }; var trouble by remember(id) { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    var gives by remember { mutableStateOf(false) }; var given by remember(id) { mutableIntStateOf(0) }; val scope = rememberCoroutineScope(); val star = remember { Animatable(1f) }
    LaunchedEffect(id, tries) { trouble = null; model.hypes.panel(details, again = tries > 0).onSuccess { panel = it }.onFailure { if (panel == null) trouble = it } }
    fun give(command: HypeCommand) { gives = true; scope.launch { model.acts.hype(command).onSuccess { given++; model.notice(string(R.string.watch_hyped)); tries++
            if (!motion.reduced) { star.snapTo(1.6f); star.animateTo(1f, GlassMotion.pop(motion)) } }.onFailure { model.notice(it.message.orEmpty()) }; gives = false } }
    LazyColumn(Modifier.fillMaxSize().testTag("watch_hype_page"), contentPadding = under, verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) { val known = panel
        item("points") { Column(Modifier.fillMaxWidth().padding(top = WatchLook.edge), Arrangement.spacedBy(WatchLook.badgePadV), Alignment.CenterHorizontally) {
            Box(Modifier.size(WatchLook.bigPlay).graphicsLayer { scaleX = star.value; scaleY = star.value }.clip(CircleShape).background(WatchLook.pill), contentAlignment = Alignment.Center) { HypeStar(Modifier.size(WatchLook.bigPlayIcon)) }
            val all = known?.points.orEmpty().ifBlank { hypeSaid(details, model.hypes.of(id)) }; val much = all.substringBefore(' '); val counted = much.any(Char::isDigit)
            Text(if (counted) much else all, color = White, style = WatchLook.title, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() }); if (counted) Text(all.substringAfter(' ', ""), color = WatchLook.dim, style = WatchLook.small)
            if (known != null && known.help.isNotBlank()) Text(known.help, color = WatchLook.dim, style = WatchLook.small, textAlign = TextAlign.Center) } }
        if (known == null) item("wait") { if (trouble != null) ContentProblem(trouble?.message, { tries++ }) else Waits() }
        else {
            if (known.facts.isNotEmpty()) item("facts") { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.gap)) { known.facts.forEach { (much, what) -> Column(Modifier.weight(1f).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).padding(WatchLook.badgeEdge), horizontalAlignment = Alignment.CenterHorizontally) { Text(much, color = White, style = WatchLook.page, maxLines = 1); Text(what, color = WatchLook.dim, style = WatchLook.small, maxLines = 1) } } } }
            item("give") { val command = known.give; val done = given > 0 && command == null; val shade by animateColorAsState(if (command == null || gives) WatchLook.pill else WatchLook.chosen, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "hype button")
                if (command != null || done) Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clip(CircleShape).background(shade).clickable(enabled = !gives && command != null, role = Role.Button) { uiHaptic(HapticCue.Confirm); command?.let(::give) }.testTag("watch_hype_give"), contentAlignment = Alignment.Center) {
                    if (gives) CircularProgressIndicator(Modifier.size(WatchLook.roundIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV)
                    else Text(if (done) string(R.string.watch_hyped) else known.button.ifBlank { string(R.string.watch_hype_this) }, color = if (done) White else WatchLook.onChosen, style = WatchLook.button) }
                else Text(string(if (model.signedIn) R.string.watch_hype_not_now else R.string.watch_hype_sign_in), color = WatchLook.dim, style = WatchLook.small, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().testTag("watch_hype_none")) }
            item("board") { Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onBoard() }.padding(horizontal = WatchLook.badgeEdge).testTag("watch_hype_board"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
                HypeStar(Modifier.size(WatchLook.menuIcon)); Text(string(R.string.watch_hype_board), color = White, style = WatchLook.name, modifier = Modifier.weight(1f)); Icon(WatchSigns.Right, null, tint = WatchLook.dim) } }
            items(known.parts, { it.first }) { (title, text) -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(title, color = White, style = WatchLook.name, modifier = Modifier.semantics { heading() }); Text(text, color = White.copy(alpha = .82f), style = WatchLook.body) } }
        }
    }
}

/** The most hyped videos where the user is, one kind at a time, each with its place. */
@Composable private fun HypeBoard(model: WatchModel, onBack: () -> Unit, onOpen: (WatchVideo) -> Unit) { var kind by remember { mutableIntStateOf(0) }
    val feed = remember(model) { model.feed("hyped") { model.catalog.hypeBoard() } }; LaunchedEffect(feed) { feed.start() }; val shelves = feed.page?.shelves.orEmpty(); val videos = shelves.getOrNull(kind)?.items.orEmpty().filterIsInstance<WatchVideo>().distinctBy { it.id }
    Column(Modifier.fillMaxSize().testTag("watch_hype_list")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.badgePadV), verticalAlignment = Alignment.CenterVertically) { WatchRound(WatchSigns.Back, string(R.string.back), "watch_hype_back") { onBack() }; Text(string(R.string.watch_hype_board), color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() }) }
        if (shelves.size > 1) WatchChips(shelves.indices.toList(), kind, "watch_hype_kind", { shelves[it].title }) { kind = it }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = under.calculateBottomPadding())) {
            if (watchFirst(feed)) return@LazyColumn
            itemsIndexed(videos, { _, one -> one.id }) { at, one -> Row(arrives(), verticalAlignment = Alignment.CenterVertically) { Text("${at + 1}", color = WatchLook.dim, style = WatchLook.name, textAlign = TextAlign.Center, modifier = Modifier.width(WatchLook.touch)); WatchRow(one, onOpen, onMenu = {}, modifier = Modifier.weight(1f)) } }
        }
    }
}
