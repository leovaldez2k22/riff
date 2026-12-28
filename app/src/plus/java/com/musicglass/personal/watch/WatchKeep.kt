package com.musicglass.personal.watch

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.content.ActivityNotFoundException
import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.produceState
import androidx.compose.ui.semantics.Role
import com.musicglass.personal.hapticClick
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.FrostedAlertDialog
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.jellyfin.asFilm
import com.musicglass.personal.keep.KeepCopy
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.keep.Kept
import com.musicglass.personal.keep.far
import com.musicglass.personal.keep.kept
import com.musicglass.personal.keep.keptOf
import com.musicglass.personal.keep.sizeOf
import com.musicglass.personal.keep.standing
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.ownServer
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.launch
import com.musicglass.personal.keep.KeepRules

/** A video to keep, at most [high] lines tall; 0 is its sound alone. */
internal fun WatchVideo.toKeep(high: Int) = Kept(mediaIdOf(id), film = true, title, channel, seconds = seconds, high = high, source = channelId)
internal fun Kept.asKeptVideo() = if (ownServer(media)) copy(id = media).asFilm().asVideo() else WatchVideo(media.removePrefix("yt:"), title, by, source, seconds = seconds)

/** The download button of a video: it asks where to and how sharp, and while something is on its way it stops that. [onDone] closes the menu it stands in. */
@Composable internal fun WatchKeepAction(video: WatchVideo, model: WatchModel, onDone: () -> Unit = {}, draw: @Composable (ImageVector, String, String, () -> Unit) -> Unit) {
    val context = LocalContext.current; val mine = keptOf(mediaIdOf(video.id)); val moving = mine.filter { it.moving }; val held = mine.filter { it.state == KeepState.Paused }; fun ask() { onDone(); model.keeping = video }
    when {
        moving.isNotEmpty() -> { val now = moving.firstOrNull { it.state == KeepState.Running }; draw(WatchSigns.Close, now?.far()?.let { string(R.string.keep_percent, it) } ?: string(R.string.keep_waiting), "keep_stop") { uiHaptic(HapticCue.Selection); onDone(); Keeping.remove(context, moving.map { it.id }) } }
        held.isNotEmpty() -> draw(WatchSigns.Load, string(R.string.keep_go_on), "keep_go_on") { uiHaptic(HapticCue.Confirm); onDone(); Keeping.add(context, held) }
        mine.any { it.state == KeepState.Failed } -> draw(WatchSigns.Again, string(R.string.keep_again), "keep_again", ::ask)
        mine.isNotEmpty() -> draw(WatchSigns.Tick, string(R.string.keep_done), "keep_done", ::ask)
        else -> draw(WatchSigns.Load, string(R.string.keep_add), "keep_add", ::ask)
    }
}

/** What is preselected in the sheet: the sound alone or the video, and how sharp that is. What the settings say of a new download goes before what was chosen last. */
internal data class KeepChoice(val sound: Boolean, val high: Int) { val lines get() = if (sound) 0 else high }
internal fun firstChoice(set: Int, lastSound: Boolean?, lastHigh: Int?) = KeepChoice(set == 0 || lastSound == true, if (set > 0) set else lastHigh ?: USUAL_HIGH)
private const val USUAL_HIGH = 1080
/** How large a download of at most [high] lines is: a video has no more than it has, and at least its smallest. */
internal fun weightOf(weights: Map<Int, Long>, high: Int): Long? = if (high == 0) weights[0] else weights.filterKeys { it > 0 }.let { all -> (all.keys.filter { it <= high }.maxOrNull() ?: all.keys.minOrNull())?.let(all::get) }

/** Fetches [video] into Riff, or as a file of its own [outside] it. What is there already is not fetched twice. */
internal fun keepVideo(context: Context, video: WatchVideo, high: Int, outside: Boolean, model: WatchModel) { val playing = model.playback.state.takeIf { it.mediaId == mediaIdOf(video.id) }?.durationMs ?: 0L; val store = KeepStore.get(context)
    val one = video.copy(seconds = maxOf(video.seconds, (playing / 1000).toInt())).toKeep(high).let { if (outside) it.outside() else it }; val old = store.of(one.id)
    if (old?.state == KeepState.Done && old.high == high) return model.notice(string(R.string.keep_there))
    // In Riff there is one of each video. What is left of another kind is of no use to this one.
    if (old != null && (old.state == KeepState.Done || old.high != high)) Keeping.remove(context, listOf(old.id))
    Keeping.add(context, listOf(one)); model.notice(string(if (store.ready(one) == null && Keeping.waitsForWifi(context)) R.string.keep_began_wifi else if (outside) R.string.keep_began_phone else R.string.keep_began, KeepCopy.folderName(context, one.soundOnly))) }
/** Opens the file of [one] in whatever app plays it, or hands it on. */
private fun show(context: Context, one: Kept, model: WatchModel, share: Boolean = false) { val at = one.out ?: return
    try { context.startActivity(KeepCopy.intent(context, at, share)) } catch (_: ActivityNotFoundException) { model.notice(string(R.string.keep_no_app)) } catch (_: SecurityException) { model.notice(string(R.string.keep_no_app)) } }
private fun Kept.sharpness() = if (soundOnly) string(R.string.keep_audio_file) else if (high > 0) WatchPick.KeepQuality.words(high) else ""

/** Downloading [video]: the whole of it or its sound alone, in Riff or among the phone's files. Everything else is behind "More options"; what was chosen last stands ready. */
@Composable internal fun WatchKeepSheet(video: WatchVideo, model: WatchModel, onClose: () -> Unit) {
    val context = LocalContext.current; val motion = LocalMotionPolicy.current; val mine = keptOf(mediaIdOf(video.id)); val server = ownServer(video.id)
    var choice by remember { mutableStateOf(firstChoice(model.choices.pick(WatchPick.KeepQuality), KeepCopy.sound(context), KeepCopy.high(context))) }; var outside by remember { mutableStateOf(KeepCopy.outside(context)) }; var every by remember { mutableStateOf(false) }
    val weights by produceState(emptyMap<Int, Long>(), video.id) { if (!server) model.catalog.weights(video.id).onSuccess { value = it } }
    // A server gives a film as it is.
    val lines = if (server) 0 else choice.lines; val sound = !server && choice.sound
    fun there(high: Int) = mine.any { it.state == KeepState.Done && it.high == high && it.phone == outside }
    fun size(high: Int) = if (there(high)) string(R.string.keep_done) else weightOf(weights, high)?.let { string(R.string.keep_about_x, Formatter.formatShortFileSize(context, it)) }.orEmpty()
    LaunchedEffect(Unit) { Keeping.look(context) }
    WatchPanel(onClose, full = true) { Column(Modifier.animateContentSize(GlassMotion.timed(GlassMotion.selectionMs, motion)).verticalScroll(rememberScrollState()).testTag("keep_sheet")) {
        Text(string(R.string.keep_add), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        mine.forEach { one -> when (one.state) {
            KeepState.Done -> if (one.phone) this@WatchPanel.WatchMenuRow(WatchSigns.Open, string(R.string.keep_open), "keep_open:${one.high}", one.sharpness()) { onClose(); show(context, one, model) }
                else this@WatchPanel.WatchMenuRow(WatchSigns.Bin, string(R.string.keep_remove_riff), "keep_remove", one.sharpness()) { onClose(); uiHaptic(HapticCue.Confirm); Keeping.remove(context, listOf(one.id)) }
            KeepState.Failed -> { Text(standing(one).orEmpty(), color = WatchLook.record, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card).testTag("keep_why")); this@WatchPanel.WatchMenuRow(WatchSigns.Again, string(R.string.keep_again), "keep_again_yes", one.sharpness()) { onClose(); uiHaptic(HapticCue.Confirm); Keeping.add(context, listOf(one)) } }
            else -> Unit } }
        if (mine.any { !it.moving && it.state != KeepState.Paused }) WatchHairline(Modifier.padding(vertical = WatchLook.gap))
        Column(Modifier.padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.gap)) {
            Kind(WatchSigns.Play, string(R.string.keep_video), string(if (server) R.string.keep_original else R.string.keep_video_help), if (server) "" else size(choice.high), !sound, "keep_kind:video") { choice = choice.copy(sound = false) }
            if (!server) Kind(WatchSigns.Ears, string(R.string.keep_audio), string(R.string.keep_audio_help), size(0), sound, "keep_kind:audio") { choice = choice.copy(sound = true) } }
        // Among the phone's music it stands in Listen under the songs of the phone, with its title and channel written in it.
        if (!server) this@WatchPanel.WatchMenuRow(WatchSigns.Note, string(R.string.keep_into_listen), "keep_into_listen") { onClose(); uiHaptic(HapticCue.Confirm); keepVideo(context, video, 0, outside = true, model) }
        Text(string(R.string.keep_where), color = WatchLook.dim, style = WatchLook.button, modifier = Modifier.padding(horizontal = WatchLook.card).padding(top = WatchLook.inset, bottom = WatchLook.badgePadV))
        WatchChoiceRow(string(R.string.keep_in_riff), !outside, "keep_place:riff", string(R.string.keep_in_riff_help)) { outside = false }
        WatchChoiceRow(string(R.string.keep_on_phone), outside, "keep_place:phone", string(R.string.keep_on_phone_help, KeepCopy.folderName(context, sound))) { outside = true }
        if (!server && !sound) { this@WatchPanel.WatchMenuRow(WatchSigns.Sliders, string(R.string.keep_more), "keep_quality_more", WatchPick.KeepQuality.words(choice.high)) { every = !every }
            if (every) { Text(string(R.string.keep_how_sharp), color = WatchLook.dim, style = WatchLook.button, modifier = Modifier.padding(horizontal = WatchLook.card).padding(top = WatchLook.gap))
                WatchPick.KeepQuality.answers.filter { it > 0 }.forEach { high -> WatchChoiceRow(WatchPick.KeepQuality.words(high), high == choice.high, "keep_quality:$high", size(high)) { choice = choice.copy(high = high) } }
                Text(string(R.string.watch_keep_up_to), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.badgePadH)) } }
        if (!outside && mine.any { it.state == KeepState.Done && !it.phone && it.high != lines }) Text(string(R.string.keep_other_goes), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.badgePadH).testTag("keep_other_goes"))
        Box(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge).heightIn(min = WatchLook.touch).clip(CircleShape).background(WatchLook.chosen).clickable(role = Role.Button) { uiHaptic(HapticCue.Confirm); onClose()
            KeepCopy.outside(context, outside); if (!server) { KeepCopy.sound(context, choice.sound); if (!choice.sound) KeepCopy.high(context, choice.high) }; keepVideo(context, video, lines, outside, model) }.testTag("keep_go"), contentAlignment = Alignment.Center) { Text(string(R.string.keep_add), color = WatchLook.onChosen, style = WatchLook.button) } } }
}
/** One of the two large choices: what it is, in one line, and how much room it takes. */
@Composable private fun Kind(icon: ImageVector, name: String, line: String, size: String, chosen: Boolean, tag: String, onClick: () -> Unit) { val shape = RoundedCornerShape(WatchLook.panelCorner)
    Row(Modifier.fillMaxWidth().clip(shape).background(WatchLook.pill).then(if (chosen) Modifier.border(WatchLook.badgePadV, WatchLook.accent, shape) else Modifier).selectable(chosen, role = Role.RadioButton, onClick = hapticClick(onClick)).heightIn(min = WatchLook.faceSlot).padding(horizontal = WatchLook.inset, vertical = WatchLook.badgeEdge).testTag(tag), Arrangement.spacedBy(WatchLook.inset), Alignment.CenterVertically) {
        Icon(icon, null, tint = if (chosen) WatchLook.accent else White, modifier = Modifier.size(WatchLook.menuIcon))
        Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(name, color = White, style = WatchLook.page); Text(line, color = WatchLook.dim, style = WatchLook.small); if (size.isNotEmpty()) Text(size, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.testTag("$tag:size")) } } }

/** Everything Watch keeps on the phone: YouTube's videos and films of the user's own server, in Riff or as files of their own. */
@Composable internal fun WatchKeptScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current; val all = kept(); val mine = remember(all) { all.values.filter { it.film }.sortedByDescending { it.at } }
    var chosen by remember { mutableStateOf<String?>(null) }; var place by rememberSaveable { mutableStateOf<Boolean?>(null) }; var going by remember { mutableStateOf<Kept?>(null) }; val both = mine.any { it.phone } && mine.any { !it.phone }; var folder by rememberSaveable { mutableStateOf<String?>(null) }; var order by remember { mutableStateOf(KeptOrder.kept(context)) }; val folders = model.kept(emptyList()) { keepFolders() }; var moves by remember { mutableStateOf<Kept?>(null) }
    val shown = order.of(mine.filter { (!both || place == null || it.phone == place) && (folder == null || folders.firstOrNull { one -> one.id == folder }?.of?.contains(it.id) == true) })
    val wifi = remember(mine.any { it.state == KeepState.Waiting }) { Keeping.waitsForWifi(context) }
    // A file deleted in the gallery is not here either.
    LifecycleResumeEffect(Unit) { val looks = scope.launch { Keeping.look(context) }; onPauseOrDispose { looks.cancel() } }
    UnderTop(string(R.string.watch_downloads), "watch_kept_title", nav, padding, "watch_kept") {
        if (mine.isEmpty()) { item("empty") { ContentEmpty(string(R.string.watch_no_downloads), Modifier.padding(horizontal = WatchLook.edge)) }; item("find") { Box(Modifier.padding(horizontal = WatchLook.edge)) { PillAction(WatchSigns.Seek, string(R.string.watch_find_videos), "watch_kept_find") { nav.choose(WatchRoot.Search) } } }; return@UnderTop }
        if (both) item("places") { WatchChips(listOf(null, false, true), place, "watch_kept_place", { string(when (it) { null -> R.string.all; false -> R.string.keep_in_riff; true -> R.string.keep_on_phone }) }) { place = it } }
        item("shelf") { KeptShelf(folders, folder, order, model, { folder = it }) { order = it } }
        if (shown.isEmpty()) item("folder_empty") { ContentEmpty(string(R.string.watch_folder_empty), Modifier.padding(horizontal = WatchLook.edge)) }
        item("size") { Text(string(R.string.watch_downloads_size, sizeOf(context, shown)), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap)) }
        items(shown, { it.id }) { one -> Column(arrives()) { WatchRow(one.asKeptVideo(), { if (one.state != KeepState.Done) chosen = one.id else if (one.phone) show(context, one, model) else model.play(it) }, { chosen = one.id })
            Row(Modifier.padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
                if (one.soundOnly) Icon(WatchSigns.Ears, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.chipEdge).testTag("watch_kept_audio"))
                if (one.phone) Icon(WatchSigns.Open, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.chipEdge).testTag("watch_kept_outside"))
                Text((if (one.state == KeepState.Waiting) KeepRules.hold(context, one)?.let(::holdWords) else null) ?: standing(one, wifi) ?: listOf(if (one.phone) string(R.string.keep_on_phone) else "", one.sharpness(), sizeOf(context, listOf(one))).filter { it.isNotEmpty() }.joinToString(" · "), color = when (one.state) { KeepState.Failed -> WatchLook.record; KeepState.Done, KeepState.Paused -> WatchLook.dim; else -> WatchLook.accent }, style = WatchLook.small, modifier = Modifier.testTag("watch_kept_state")) }
            AnimatedVisibility(one.state == KeepState.Running, enter = expandVertically(GlassMotion.timed(GlassMotion.selectionMs, motion)) + fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = shrinkVertically(GlassMotion.exit(GlassMotion.selectionMs, motion)) + fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) { Far(one) }
            Box(Modifier.height(WatchLook.gap)) } }
    }
    chosen?.let(all::get)?.let { one -> val close = { chosen = null }; WatchPanel(close) {
        Text(one.title, color = White, style = WatchLook.button, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        when (one.state) {
            KeepState.Failed -> { Text(standing(one).orEmpty(), color = WatchLook.record, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card)); WatchMenuRow(WatchSigns.Again, string(R.string.keep_again), "keep_again") { close(); Keeping.add(context, listOf(one)) } }
            KeepState.Paused -> WatchMenuRow(WatchSigns.Load, string(R.string.keep_go_on), "keep_go_on") { close(); Keeping.add(context, listOf(one)) }
            KeepState.Waiting, KeepState.Running -> WatchMenuRow(WatchSigns.Pause, string(R.string.keep_pause), "keep_pause") { close(); Keeping.pause(context, listOf(one.id)) }
            KeepState.Done -> if (one.phone) { WatchMenuRow(WatchSigns.Open, string(R.string.keep_open), "keep_open") { close(); show(context, one, model) }; WatchMenuRow(WatchSigns.Share, string(R.string.share), "keep_share") { close(); show(context, one, model, share = true) } }
                else WatchMenuRow(WatchSigns.Open, string(R.string.keep_copy), "keep_copy", KeepCopy.folderName(context, one.soundOnly)) { close(); val copy = one.outside(); if (all[copy.id]?.state == KeepState.Done) model.notice(string(R.string.keep_there)) else { Keeping.add(context, listOf(copy)); model.notice(string(R.string.keep_began_phone, KeepCopy.folderName(context, one.soundOnly))) } } }
        KeptMore(one, model, close) { moves = it }
        if (one.phone && one.state == KeepState.Done) WatchMenuRow(WatchSigns.Bin, string(R.string.keep_delete_file), "keep_delete") { close(); going = one }
        else WatchMenuRow(WatchSigns.Close, string(if (one.moving) R.string.keep_stop else R.string.keep_remove), "keep_remove") { close(); uiHaptic(HapticCue.Confirm); Keeping.remove(context, listOf(one.id)) }
        Box(Modifier.padding(WatchLook.gap)) } }
    moves?.let { FolderSheet(it, folders, model) { moves = null } }
    // Other apps and the gallery lose it as well, so this asks.
    going?.let { one -> FrostedAlertDialog({ going = null }, { Text(string(R.string.keep_delete_file)) }, { Text(string(R.string.keep_delete_ask, one.title)) },
        { TextButton({ going = null; uiHaptic(HapticCue.Confirm); scope.launch { if (!Keeping.erase(context, one)) model.notice(string(R.string.keep_delete_failed)) } }, Modifier.testTag("keep_delete_yes")) { Text(string(R.string.delete)) } }, { TextButton({ going = null }) { Text(string(R.string.cancel)) } }) }
}
/** A thin line that fills as the download comes in. */
@Composable private fun Far(one: Kept) { val at by animateFloatAsState((one.far() ?: 0) / 100f, GlassMotion.timed(GlassMotion.screenMs, LocalMotionPolicy.current), label = "download")
    Box(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(top = WatchLook.badgePadH).height(WatchLook.badgePadV).clip(CircleShape).background(WatchLook.soft).drawBehind { drawRect(WatchLook.accent, size = Size(size.width * at, size.height)) }) }
