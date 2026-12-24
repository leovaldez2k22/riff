package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Feature 48: what is repeated or cannot be played, with a tick beside each. Nothing goes without the button. */
@Composable
internal fun PlaylistCheckDialog(songs: List<SongItem>, partial: Boolean, onAccount: Boolean, canRemove: (Int) -> Boolean, onDismiss: () -> Unit, onRemove: (List<Int>) -> Unit) {
    val found = remember(songs) { checkPlaylist(songs) }
    var ticked by remember(songs) { mutableStateOf(found.filter { it.reason is CheckReason.Repeat && canRemove(it.index) }.map { it.index }.toSet()) }
    val any = found.any { canRemove(it.index) }
    RiffGlassPopup(true, onDismiss, anchor = null, veil = true, width = RiffDialog.width, paneTitle = "Playlist check-up") {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("playlist_check"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            RiffText("Playlist check-up", style = RiffText.sectionHeading)
            RiffText(checkSummary(found) + if (partial) " Only the ${counted(songs.size, "song")} loaded so far were checked." else "", color = RiffColors.muted, maxLines = 3)
            if (found.isNotEmpty()) RiffLazyColumn(Modifier.fillMaxWidth().heightIn(max = CommandBoxTokens.listHeight), wrapHeight = true) {
                items(found, key = { it.index }) { row ->
                    val why = when (val reason = row.reason) { is CheckReason.Repeat -> "Number ${row.index + 1}, the same as number ${reason.first}"; CheckReason.Unavailable -> "Number ${row.index + 1}, unavailable now" }
                    val line = listOf(row.song.artist, why).filter(String::isNotBlank).joinToString(" \u00b7 ")
                    if (canRemove(row.index)) RiffSwitchRow(row.song.title, row.index in ticked, { on -> ticked = if (on) ticked + row.index else ticked - row.index }, description = line)
                    else Column(Modifier.fillMaxWidth().padding(vertical = RiffDesktop.compactGap)) { RiffText(row.song.title, maxLines = 1); RiffText(line, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1) }
                }
            }
            if (any) RiffText(if (onAccount) "This changes the playlist in your YouTube Music account." else "You can undo this.", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
                RiffButton(if (any) "Cancel" else "Close", onDismiss, emphasis = ButtonEmphasis.Quiet)
                if (any) RiffButton("Remove ${counted(ticked.size, "song")}", { onRemove(ticked.sorted()) }, enabled = ticked.isNotEmpty(), emphasis = ButtonEmphasis.Primary)
            }
        }
    }
}

/** Feature 35: asks how much room the playlist may take before anything downloads by itself. */
@Composable
internal fun KeepDownloadedDialog(title: String, kept: KeptPlaylist?, onDismiss: () -> Unit, onStop: () -> Unit, onKeep: (Long) -> Unit) {
    var limit by remember(kept) { mutableStateOf(kept?.limitBytes ?: KEEP_LIMITS[1]) }
    RiffGlassPopup(true, onDismiss, anchor = null, veil = true, width = RiffDialog.width, paneTitle = "Keep downloaded") {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("keep_downloaded"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            RiffText("Keep $title downloaded", style = RiffText.sectionHeading, maxLines = 2)
            RiffText("New songs download by themselves, until the playlist takes this much room. Songs you remove do not come back.", color = RiffColors.muted, maxLines = 3)
            RuleRow("At most", KEEP_LIMITS.map(::downloadSizeText), KEEP_LIMITS.indexOf(limit)) { limit = KEEP_LIMITS[it] }
            RiffText(if (kept?.full == true) "The playlist has reached its limit, so some songs are not downloaded." else "All downloads together stay under ${downloadSizeText(DOWNLOADS_LIMIT)}.",
                style = RiffText.subtitle, color = RiffColors.muted, maxLines = 2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
                RiffButton(if (kept == null) "Cancel" else "Stop keeping", if (kept == null) onDismiss else onStop, emphasis = ButtonEmphasis.Quiet)
                RiffButton(if (kept == null) "Keep downloaded" else "Save", { onKeep(limit) }, emphasis = ButtonEmphasis.Primary)
            }
        }
    }
}

/** Feature 53: a name and the rules. */
@Composable
internal fun SmartPlaylistDialog(first: SmartRule?, onDismiss: () -> Unit, onSave: (SmartRule) -> Unit) {
    var rule by remember(first) { mutableStateOf(first ?: SmartRule(newSmartId(), "")) }
    val accent = LocalAccent.current
    RiffGlassPopup(true, onDismiss, anchor = null, veil = true, width = RiffDialog.wide, paneTitle = "Smart playlist") {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("smart_playlist_dialog"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            RiffText("Smart playlist", style = RiffText.sectionHeading)
            RiffText("Riff fills it from what you played and keeps it up to date.", color = RiffColors.muted, maxLines = 2)
            BasicTextField(rule.name, { rule = rule.copy(name = it.filter { c -> !c.isISOControl() }.take(100)) }, singleLine = true,
                textStyle = RiffText.body.copy(color = RiffColors.white), cursorBrush = SolidColor(accent),
                modifier = Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffDesktop.controlRadius)).padding(RiffDesktop.rowInset).riffTypingField().semantics { contentDescription = "Name" }.testTag("smart_name"),
                decorationBox = { field -> Box { if (rule.name.isEmpty()) RiffText("Name", color = RiffColors.muted); field() } })
            RuleRow("Played at least", SMART_PLAYS.map { if (it == 1) "Once" else "$it times" }, SMART_PLAYS.indexOf(rule.plays)) { rule = rule.copy(plays = SMART_PLAYS[it]) }
            RuleRow("Not played for", SMART_REST.map { when (it) { 0 -> "Does not matter"; 7 -> "A week"; 30 -> "A month"; else -> "${it / 30} months" } }, SMART_REST.indexOf(rule.rest)) { rule = rule.copy(rest = SMART_REST[it]) }
            RuleRow("Beats a minute", SmartTempo.entries.map { it.label }, rule.tempo.ordinal) { rule = rule.copy(tempo = SmartTempo.entries[it]) }
            RuleRow("First come the", SmartOrder.entries.map { it.label }, rule.order.ordinal) { rule = rule.copy(order = SmartOrder.entries[it]) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
                RiffButton("Cancel", onDismiss, emphasis = ButtonEmphasis.Quiet)
                RiffButton("Save", { onSave(rule.copy(name = rule.name.trim())) }, enabled = rule.name.isNotBlank(), emphasis = ButtonEmphasis.Primary)
            }
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleRow(label: String, choices: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText(label, style = RiffText.subtitle, color = RiffColors.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            choices.forEachIndexed { at, choice -> RiffChip(choice, at == selected, { onSelect(at) }) }
        }
    }
}

/** A smart playlist's page: the page of every playlist, with its rules where another has its description. */
@Composable
internal fun SmartPlaylistStage(list: SmartPlaylist?, rule: SmartRule?, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    if (rule == null) { StageStateView("Playlist unavailable", "This smart playlist was deleted."); return }
    var changing by remember { mutableStateOf(false) }
    val songs = list?.songs.orEmpty()
    val keys = remember(songs) { songs.map(::songSelectionKey) }
    val words = rule.words() + "." + if ((list?.untimed ?: 0) > 0) " ${counted(checkNotNull(list).untimed, "song")} left out: no tempo known yet." else ""
    RiffTrackSelectionScope(keys, keys.zip(songs).toMap(), listKey = rule.id, dispatch = dispatch) {
        CollectionPage(CollectionPageModel(kind = "playlist", title = rule.name, subtitle = "", tracks = songs, description = words,
            color = songs.firstOrNull()?.dominantColor ?: RiffColors.raised, count = songs.size.toLong(), ownPlaylist = false, keys = keys,
            mosaicCovers = songs.distinctBy { it.artworkUrl ?: it.artworkKey ?: it.id }.take(4), summaryLine1Override = "Smart playlist", loading = list == null,
            extraMenu = listOf(MenuAction("smart-rules", "Change the rules", RiffIcons.Edit) { changing = true },
                MenuAction("smart-delete", "Delete smart playlist", RiffIcons.Trash) { dispatch(DesktopCommand.DeleteSmartPlaylist(rule.id)) })), dispatch,
            onPlay = { dispatch(DesktopCommand.PlayTrack(it)) }, onPlayCollection = { tracks, index -> dispatch(DesktopCommand.PlayCollection(tracks, index)) },
            onBack = { dispatch(DesktopCommand.NavigateBack) }, modifier = modifier)
    }
    if (changing) SmartPlaylistDialog(rule, { changing = false }) { changing = false; dispatch(DesktopCommand.SaveSmartPlaylist(it)) }
}
