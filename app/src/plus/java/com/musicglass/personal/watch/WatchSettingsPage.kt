package com.musicglass.personal.watch

import com.musicglass.personal.tidied
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import com.musicglass.personal.bentoEnter
import com.musicglass.personal.activity
import com.musicglass.personal.Appearance
import com.musicglass.personal.Looks
import com.musicglass.personal.WATCH_BLUE
import androidx.compose.ui.unit.dp
import com.musicglass.personal.hapticClick
import com.musicglass.personal.here
import com.musicglass.personal.RiffMenu
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithCache
import com.musicglass.personal.riffGlass
import com.musicglass.personal.riffBackdropSource
import com.musicglass.personal.rememberRiffBackdrop
import com.musicglass.personal.rememberGlassStyle
import com.musicglass.personal.LocalPageBackdrop
import com.musicglass.personal.LocalGlassStyle
import com.musicglass.personal.LocalFlatGlass
import com.musicglass.personal.LocalAccessibilitySettings
import com.musicglass.personal.GlassRole
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.musicglass.personal.BentoPair
import com.musicglass.personal.BentoTile
import com.musicglass.personal.BentoTitle
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.GlassSwitch
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.LocalOtherSide
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.QuickTile
import com.musicglass.personal.R
import com.musicglass.personal.SettingIcon
import com.musicglass.personal.SettingsSearch
import com.musicglass.personal.keep.KeepCopy
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.AccessibilityNew

/** Each page's picture and colour, as approved on 22 December 2026; Look has the colour that is chosen on it. */
private val WatchGroup.icon: ImageVector get() = when (this) { WatchGroup.Look -> Icons.Rounded.Palette; WatchGroup.Sound -> Icons.Rounded.GraphicEq; WatchGroup.Rest -> Icons.Rounded.Bedtime; WatchGroup.Kids -> Icons.Rounded.ChildCare; WatchGroup.Ease -> Icons.Rounded.AccessibilityNew; WatchGroup.Skipping -> Icons.Rounded.SkipNext; WatchGroup.Playback -> Icons.Rounded.PlayArrow; WatchGroup.Gestures -> Icons.Rounded.Swipe; WatchGroup.Home -> Icons.Rounded.Home; WatchGroup.Hide -> Icons.Rounded.VisibilityOff
    WatchGroup.Shorts -> WatchIcons.Shorts; WatchGroup.Words -> Icons.Rounded.ClosedCaption; WatchGroup.Comments -> Icons.Rounded.ChatBubble; WatchGroup.Likes -> Icons.Rounded.ThumbUp; WatchGroup.Downloads -> Icons.Rounded.Download; WatchGroup.Privacy -> Icons.Rounded.Lock
    WatchGroup.Sides -> Icons.Rounded.SwapHoriz; WatchGroup.Advanced -> Icons.Rounded.Tune }
private val WatchGroup.color: Color @Composable get() = if (this == WatchGroup.Look) WatchLook.accent else Color(when (this) { WatchGroup.Look -> WATCH_BLUE; WatchGroup.Sound -> 0xFFB6F07A; WatchGroup.Rest -> 0xFFFFD0A6; WatchGroup.Kids -> 0xFFFF9F43; WatchGroup.Ease -> 0xFF8FE3C8; WatchGroup.Skipping -> 0xFF5FE39A; WatchGroup.Playback -> 0xFF7CC7FF; WatchGroup.Gestures -> 0xFFC9A7FF; WatchGroup.Home -> 0xFFFFB36B; WatchGroup.Hide -> 0xFFFF8FA3; WatchGroup.Shorts -> 0xFFFF7AD1; WatchGroup.Words -> 0xFFFFE27A
    WatchGroup.Comments -> 0xFF7BE0E0; WatchGroup.Likes -> 0xFFA9B8FF; WatchGroup.Downloads -> 0xFF6FD3FF; WatchGroup.Privacy -> 0xFFFF9D7A; WatchGroup.Sides -> 0xFFE58BFF; WatchGroup.Advanced -> 0xFFB8BEC9 })
private val PartWay.words: Int get() = when (this) { PartWay.Always -> R.string.watch_way_always; PartWay.Once -> R.string.watch_way_once; PartWay.Button -> R.string.watch_way_button; PartWay.Bar -> R.string.watch_way_bar; PartWay.Leave -> R.string.watch_way_leave }

/** The settings are glass as Listen's are (owner, 24 December), over a black page. Glass needs something to bend, so it reads a page with faint light in it that lies hidden under the black one. */
@Composable internal fun SettingsGlass(content: @Composable () -> Unit) { val backdrop = rememberRiffBackdrop(); val style = rememberGlassStyle(LocalAccessibilitySettings.current)
    Box(Modifier.fillMaxSize()) { Box(Modifier.matchParentSize().riffBackdropSource(backdrop).drawWithCache { val pools = POOLS.map { (x, y, color) -> val at = Offset(size.width * x, size.height * y); Brush.radialGradient(listOf(Color(color).copy(alpha = POOL_LIGHT), Color.Transparent), at, size.width * POOL_WIDE) }
        onDrawBehind { drawRect(WatchLook.ground); pools.forEach { drawRect(it) } } }); Box(Modifier.matchParentSize().background(WatchLook.ground))
        CompositionLocalProvider(LocalPageBackdrop provides backdrop, LocalGlassStyle provides style, LocalFlatGlass provides false, LocalGroundShows provides true) { content() } } }
private val POOLS = listOf(Triple(.12f, .2f, 0xFF7CC7FF), Triple(.95f, .42f, 0xFFC9A7FF), Triple(.1f, .68f, 0xFFFF7AD1), Triple(.9f, .92f, 0xFF5FE39A))
private const val POOL_LIGHT = .2f; private const val POOL_WIDE = .62f

/** The settings that hold [words]: in their name, their help or the heading over them. */
internal fun settingsWith(words: String, text: (Int) -> String): List<WatchSetting> { val sought = words.trim().split(' ').filter { it.isNotBlank() }; if (sought.isEmpty()) return emptyList()
    return WatchGroup.entries.flatMap { group -> group.parts.flatMap { part -> part.rows.filter { row -> val all = listOfNotNull(row.label, row.help, part.label, group.label).joinToString(" ") { text(it) }; sought.all { all.contains(it, ignoreCase = true) } } } } }

@Composable internal fun WatchSettingsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val choices = model.choices; var sought by rememberSaveable { mutableStateOf("") }; val found = settingsWith(sought) { string(it) }
    WatchGround { LazyColumn(Modifier.fillMaxSize().testTag("watch_settings"), contentPadding = padding) {
        item("top") { SetTop(string(R.string.settings), "watch_settings_title", nav::back) }
        item("quick") { Row(Modifier.fillMaxWidth().padding(horizontal = SetLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            @Composable fun quick(which: WatchSwitch, label: Int, icon: ImageVector) = QuickTile(string(label), icon, choices.on(which), "watch_quick:${which.key}", Modifier.weight(1f), WatchLook.accent, WatchLook.onChosen) { choices.set(which, it) }
            quick(WatchSwitch.Parts, R.string.watch_set_skipping, Icons.Rounded.SkipNext); quick(WatchSwitch.Autoplay, R.string.watch_set_autoplay, Icons.Rounded.PlayArrow)
            QuickTile(string(R.string.watch_quick_previews), Icons.Rounded.Visibility, choices.pick(WatchPick.Previews) != 2, "watch_quick:previews", Modifier.weight(1f), WatchLook.accent, WatchLook.onChosen) { choices.set(WatchPick.Previews, if (it) WatchPick.Previews.first else 2) }
            quick(WatchSwitch.Private, R.string.watch_quick_private, Icons.Rounded.Lock) } }
        item("search") { SettingsSearch(sought, { sought = it }, Modifier.padding(horizontal = SetLook.edge, vertical = WatchLook.badgeEdge), WatchLook.accent) }
        if (sought.isNotBlank()) item("found") { if (found.isEmpty()) Text(string(R.string.watch_no_settings), color = WatchLook.dim, style = SetLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
            else Box(Modifier.animateContentSize(GlassMotion.settle(LocalMotionPolicy.current))) { SetCard { found.forEach { row -> SetLine(string(row.label), string(row.group.label), true, "watch_found:${row.key}") { nav.open(WatchRoute.Settings(row.group, row.key)) } } } } }
        else WatchGroup.entries.chunked(2).forEachIndexed { at, pair -> item(pair.first().name) { Box(Modifier.bentoEnter(at).padding(horizontal = SetLook.edge).padding(bottom = WatchLook.badgeRise)) {
            if (pair.size == 2) BentoPair({ Tile(pair[0], it, nav) }, { Tile(pair[1], it, nav) }) else Tile(pair[0], Modifier.fillMaxWidth(), nav) } } }
    } }
}
@Composable private fun Tile(group: WatchGroup, modifier: Modifier, nav: WatchNav) = BentoTile(modifier, tint = group.color, onClick = { nav.open(WatchRoute.Settings(group)) }, tag = "watch_group:${group.name}") {
    SettingIcon(group.icon, true, tint = group.color); Spacer(Modifier.weight(1f).heightIn(min = WatchLook.gap)); BentoTitle(string(group.label)) }

/** One of the pages. [found] is the setting a search came for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun WatchSettingsGroup(group: WatchGroup, found: String, model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val choices = model.choices; val context = LocalContext.current; val scope = rememberCoroutineScope(); val list = rememberLazyListState(); val motion = LocalMotionPolicy.current
    var asked by remember { mutableStateOf<PartKind?>(null) }; var asks by remember { mutableStateOf<SetQuestion?>(null) }; var sure by remember { mutableStateOf<Int?>(null) }; var spared by remember { mutableStateOf(false) }
    val hidden = model.kept(emptySet()) { hidden(model.owner) }
    val before = remember(group) { choices.kept(group) }; val now = choices.kept(group)
    val shine = remember { Animatable(if (found.isEmpty()) 0f else 1f) }
    LaunchedEffect(found) { if (found.isNotEmpty()) { list.scrollToItem((group.parts.indexOfFirst { part -> part.rows.any { it.key == found } } + 1).coerceAtLeast(0)); shine.animateTo(0f, GlassMotion.timed(SHINE_MS, motion)) } }
    val color = group.color; fun lit(key: String) = if (key == found) Modifier.drawBehind { drawRect(color, alpha = shine.value * .3f) } else Modifier
    fun set(which: WatchSwitch, on: Boolean) { choices.set(which, on); if (which == WatchSwitch.SecondIcon) { secondIcon(context, on); scope.launch(Dispatchers.IO) { publishWatchShortcuts(context) } } }
    val saves = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to -> if (to != null) scope.launch { model.notice(string(if (writeCopy(context, to, choices.written())) R.string.watch_copy_saved else R.string.watch_copy_not_saved)) } }
    var placing by remember { mutableStateOf(false) }; var folder by remember { mutableStateOf(KeepCopy.folderName(context)) }
    val folders = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree -> if (tree != null) tried(model) { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION); KeepCopy.folder(context, tree); folder = KeepCopy.folderName(context) } }
    val loads = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from -> if (from != null) scope.launch { val read = readCopy(context, from)?.let(choices::read) == true; if (read) { secondIcon(context, choices.on(WatchSwitch.SecondIcon)); context.activity()?.let(Appearance::applyIcon) }; model.notice(string(if (read) R.string.watch_copy_loaded else R.string.watch_copy_not_loaded)) } }
    WatchGround { LazyColumn(Modifier.fillMaxSize().testTag("watch_settings_page"), list, padding) {
        item("top") { SetTop(string(group.label), "watch_settings_title", nav::back) { AnimatedVisibility(now != before, enter = scaleIn(GlassMotion.pop(motion), .5f) + fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)), exit = scaleOut(GlassMotion.exit(GlassMotion.selectionMs, motion), .5f) + fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))) { GlassRound(Icons.AutoMirrored.Rounded.Undo, string(R.string.undo), "watch_set_undo") { choices.restore(group, before); if (group == WatchGroup.Sides) secondIcon(context, choices.on(WatchSwitch.SecondIcon)) } } } }
        group.parts.forEachIndexed { at, part -> item("part$at") { Column(Modifier.bentoEnter(at)) { if (part.label != null) SetHeading(string(part.label), "watch_set:${group.name}:$at")
            SetCard { if (at == 0 && group == WatchGroup.Words) SetTurn(string(R.string.watch_set_words), null, PlaybackModes.captions, true, "watch_set:words") { PlaybackModes.captions = it }
                part.rows.forEach { which -> val usable = which.needs?.let(choices::on) != false && (which !is WatchSwitch || choices.byMode(which) == null); when (which) {
                    is WatchSwitch -> SetTurn(string(which.label), which.help?.let { string(it) }, choices.on(which), usable, "watch_set:${which.key}", lit(which.key)) { set(which, it) }
                    is WatchPick -> SetLine(string(which.label), which.words(choices.pick(which)), usable, "watch_pick:${which.key}", lit(which.key), WatchLook.accent, which.help?.let { string(it) }) { asks = SetQuestion(string(which.label), which.answers.map { it to which.words(it) }, choices.pick(which)) { answer -> if (which == WatchPick.Lock) locks(model, answer) else choices.set(which, answer) } }
                    is WatchMore -> MoreRow(which, model, lit(which.key), { nav.open(WatchRoute.More(WatchPageKind.Time)) }, { nav.open(WatchRoute.More(WatchPageKind.Order)) }, { nav.open(WatchRoute.More(it)) }) { asks = it } } } } } } }
        when (group) {
            WatchGroup.Skipping -> { item("parts") { SetHeading(string(R.string.watch_set_each_part), "watch_set_each_part")
                SetCard { PartKind.entries.forEach { kind -> Row(Modifier.fillMaxWidth().usable(choices.on(WatchSwitch.Parts)).heightIn(min = WatchLook.setRow).clickable(choices.on(WatchSwitch.Parts), role = Role.Button) { uiHaptic(); asked = kind }.padding(horizontal = SetLook.edge, vertical = WatchLook.badgeRise).testTag("watch_part:${kind.key}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                    Box(Modifier.size(WatchLook.badgeEdge).clip(CircleShape).background(kind.shade)); Column(Modifier.weight(1f)) { Text(string(kind.label), color = White, style = SetLook.name); Text(string(choices.way(kind).words), color = WatchLook.accent, style = SetLook.small) }; Icon(Icons.Rounded.ChevronRight, null, tint = WatchLook.dim) } } } }
                if (choices.alone.isNotEmpty()) item("alone") { SetCard { SetLine(string(R.string.watch_set_alone), "${choices.alone.size}", true, "watch_set_alone") { spared = true } } } }
            WatchGroup.Kids -> item("kids") { KidsSetup(model) }
            WatchGroup.Hide -> { item("words") { SetHeading(string(R.string.watch_set_hide_words), "watch_set_hide_words"); SetCard { HiddenWords(choices) } }
                if (hidden.isNotEmpty()) item("hidden") { SetCard { SetLine(string(R.string.watch_set_unhide), "${hidden.size}", true, "watch_unhide") { sure = R.string.watch_set_unhide } } } }
            WatchGroup.Downloads -> item("kept") { SetCard { var free by remember { mutableStateOf(KeepStore.wifiOnly(context)) }; SetTurn(string(R.string.watch_set_wifi), null, free, true, "watch_set:keep_wifi") { free = it; KeepStore.wifiOnly(context, it); if (!it) Keeping.resume(context) }; if (KeepStore.get(context).hasCard) { var card by remember { mutableStateOf(KeepStore.toCard(context)) }; SetTurn(string(R.string.watch_set_to_card), null, card, true, "watch_set:keep_card") { card = it; KeepStore.toCard(context, it) } }; SetLine(string(R.string.watch_your_downloads), "", true, "watch_set_kept") { nav.open(WatchRoute.Server("kept")) }; SetLine(string(R.string.keep_copy_where), folder, true, "watch_set_copies") { placing = true }
                SetLine(string(R.string.cache_clean_now), string(R.string.cache_clean_help), true, "watch_set_cache") { scope.launch { model.notice(tidied(context)) } } } }
            WatchGroup.Privacy -> item("clear") { SetCard { SetLine(string(R.string.watch_clear_history), "", true, "watch_set_clear_history") { sure = R.string.watch_clear_history }; SetLine(string(R.string.watch_clear_searches), "", true, "watch_set_clear_searches") { sure = R.string.watch_clear_searches } } }
            WatchGroup.Sides -> item("intro") { LocalPremiere.current?.let { play -> SetCard { SetLine(string(R.string.watch_set_premiere), "", true, "watch_set_premiere", onOpen = play) } }; LocalIntro.current?.let { play -> val other = LocalOtherSide.current; if (other != null) SetCard { SetLine(string(R.string.watch_set_intro), "", true, "watch_set_intro") { play { other.straight() } } } } }
            WatchGroup.Advanced -> item("copy") { SetHeading(string(R.string.watch_set_yours), "watch_set_yours"); SetCard {
                SetLine(string(R.string.watch_copy_save), string(R.string.watch_copy_save_help), true, "watch_copy_save") { tried(model) { saves.launch("riff-watch-settings.json") } }
                SetLine(string(R.string.watch_copy_load), "", true, "watch_copy_load") { tried(model) { loads.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } }
                if (LocalOtherSide.current != null) SetLine(string(R.string.watch_copy_all), string(R.string.watch_copy_all_help), true, "watch_copy_all") { com.musicglass.personal.SharedLinkInbox.shortcut.value = com.musicglass.personal.AppShortcut.Settings }
                SetLine(string(R.string.watch_set_reset), "", true, "watch_set_reset") { sure = R.string.watch_set_reset } } }
            else -> Unit
        }
    } }
    asks?.let { question -> SetAnswers(question) { asks = null } }
    if (placing) GlassSheet({ placing = false }) { val own = KeepCopy.folder(context) != null
        Text(string(R.string.keep_copy_where), color = White, style = SetLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        SetRow(null, "${KeepCopy.USUAL}, ${KeepCopy.USUAL_SOUND}", "keep_copy_usual", if (own) "" else "✓") { placing = false; KeepCopy.folder(context, null); folder = KeepCopy.folderName(context) }
        SetRow(null, string(R.string.keep_copy_other), "keep_copy_other", if (own) folder else "") { placing = false; tried(model) { folders.launch(null) } }
        Box(Modifier.size(WatchLook.gap)) }
    if (spared) GlassSheet({ spared = false }) {
        Text(string(R.string.watch_set_alone_help), color = White, style = SetLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
        choices.alone.toList().sortedBy { it.second.lowercase() }.forEach { (id, name) -> SetRow(Icons.Rounded.Close, name, "watch_alone:$id") { choices.leaveAlone(id, null); if (choices.alone.isEmpty()) spared = false } }
        Box(Modifier.size(WatchLook.gap)) }
    sure?.let { what -> GlassSheet({ sure = null }) {
        Text(string(when (what) { R.string.watch_clear_history -> R.string.watch_clear_history_ask; R.string.watch_clear_searches -> R.string.watch_clear_searches_ask; R.string.watch_set_reset -> R.string.watch_set_reset_ask; else -> R.string.watch_set_unhide_ask }), color = White, style = SetLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
        SetRow(Icons.Rounded.Check, string(what), "watch_sure") { when (what) { R.string.watch_clear_history -> { model.change { clear(model.owner) }; model.catalog.past.wipe() }; R.string.watch_clear_searches -> { keepWords(context, settledWords(context, model.owner, model.provider.sessionManager), emptyList()); model.catalog.past.wipe() }; R.string.watch_set_reset -> { choices.reset(); secondIcon(context, false); Looks.resetWatch(context); context.activity()?.let(Appearance::applyIcon) }; else -> model.change { unhide(model.owner) } }; sure = null }
        Box(Modifier.size(WatchLook.gap)) } }
    asked?.let { kind -> GlassSheet({ asked = null }) {
        Text(string(kind.label), color = White, style = SetLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        val ways = if (kind == PartKind.Best) listOf(PartWay.Button, PartWay.Bar, PartWay.Leave) else PartWay.entries
        ways.forEach { way -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).clickable(role = Role.RadioButton) { uiHaptic(HapticCue.Selection); choices.set(kind, way); asked = null }.padding(horizontal = WatchLook.card).testTag("watch_way:${way.name}"), verticalAlignment = Alignment.CenterVertically) {
            Text(string(way.words), color = White, style = SetLook.name, modifier = Modifier.weight(1f)); if (choices.way(kind) == way) Icon(Icons.Rounded.Check, null, tint = WatchLook.accent) } }
    } }
}
private const val SHINE_MS = 1_600
/** A phone without a file picker says so. */
internal fun tried(model: WatchModel, open: () -> Unit) { try { open() } catch (_: ActivityNotFoundException) { model.notice(string(R.string.watch_copy_not_saved)) } }
private suspend fun writeCopy(context: Context, to: Uri, text: String): Boolean = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess }
private suspend fun readCopy(context: Context, from: Uri): String? = withContext(Dispatchers.IO) { try { context.contentResolver.openInputStream(from)?.source()?.buffer()?.use { file -> file.request(MOST_BYTES.toLong()); file.buffer.readUtf8() } } catch (_: java.io.IOException) { null } catch (_: SecurityException) { null } }
private const val MOST_BYTES = 1 shl 20

/** Words no video may have in its name, or its channel's. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ColumnScope.HiddenWords(choices: WatchChoices) { var typed by remember { mutableStateOf("") }; val name = string(R.string.watch_set_hide_words_add)
    fun add() { if (typed.isNotBlank()) { uiHaptic(); choices.hideWord(typed.trim(), true); typed = "" } }
    if (choices.hiddenWords.isNotEmpty()) FlowRow(Modifier.fillMaxWidth().padding(horizontal = SetLook.edge).padding(top = WatchLook.badgeEdge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        choices.hiddenWords.forEach { word -> Row(Modifier.heightIn(min = WatchLook.touch).watchPane().clickable(onClickLabel = string(R.string.remove), role = Role.Button) { uiHaptic(); choices.hideWord(word, false) }.padding(horizontal = SetLook.chipEdge).testTag("watch_hidden_word:$word"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            Text(word, color = White, style = SetLook.button); Icon(Icons.Rounded.Close, null, tint = WatchLook.dim, modifier = Modifier.size(SetLook.chipEdge)) } } }
    Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).padding(start = SetLook.edge, end = WatchLook.gap), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(typed, { typed = it.take(40) }, Modifier.weight(1f).semantics { contentDescription = name }.testTag("watch_hide_word"), textStyle = SetLook.name.copy(color = White), cursorBrush = SolidColor(WatchLook.accent), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add() }) { field -> if (typed.isEmpty()) Text(name, color = WatchLook.dim, style = SetLook.name); field() }
        Box(Modifier.size(WatchLook.touch).clip(CircleShape).clickable(typed.isNotBlank(), role = Role.Button) { add() }.testTag("watch_hide_word_add"), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, name, tint = if (typed.isBlank()) WatchLook.dim else WatchLook.accent) } } }
