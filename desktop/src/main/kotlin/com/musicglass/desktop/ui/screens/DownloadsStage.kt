package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.data.DownloadJob
import com.musicglass.data.DownloadState
import javax.swing.JFileChooser

/** R4.17: the phone's status words. */
internal fun downloadStatusWord(job: DownloadJob): String = when (job.state) {
    DownloadState.Queued, DownloadState.Resolving, DownloadState.Verifying ->
        if (job.total > 0) "Downloading ${job.bytes * 100 / job.total}%" else "Downloading"
    DownloadState.Transferring -> if (job.total > 0) "Downloading ${job.bytes * 100 / job.total}%" else "Downloading"
    DownloadState.Paused -> "Paused"
    DownloadState.Complete -> "Ready offline"
    DownloadState.Failed -> "Retry needed"
    DownloadState.Removing -> "Removing"
}

internal fun downloadSizeText(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/** The header line under Downloads: how many songs, their size and where they are kept. */
internal fun downloadsHeaderLine(songs: Int, bytes: Long, folder: String): String =
    listOf(counted(songs, "song"), downloadSizeText(bytes), folder).filter { it.isNotBlank() }.joinToString(" · ")

private val MOVING = setOf(DownloadState.Transferring, DownloadState.Queued, DownloadState.Resolving, DownloadState.Verifying)

/**
 * Recovery R4.17 (vision 2.8, G34, M42), rebuilt on the owner's Downloads markup of 21 November 2026: the window's full
 * width; one header line with the count, size and folder beside a Change folder pill; soft All / Ready offline /
 * Downloading chips and a search icon that opens its field; the shared empty card at the left; song rows as the playlist
 * page draws them (cover that plays on hover, two lines, a thin progress bar, the pause / resume / retry action and the
 * song menu); and two groups, Downloading with Pause all over Ready offline with Play all.
 */
@Composable
internal fun DownloadsStage(rows: List<DesktopDownloadItem>, pending: Pair<String, String>?, folder: String,
    dispatch: HostCommandSink, modifier: Modifier = Modifier, initialChip: String = "All",
    initialSearch: String = "") {
    var chip by remember { mutableStateOf(downloadsChip(initialChip)) }
    var search by remember { mutableStateOf(initialSearch) }
    var searching by remember { mutableStateOf(initialSearch.isNotEmpty()) }
    val base = remember(rows, pending) { rows.filter { (it.job.scope to it.job.trackId) != pending } }
    val matched = remember(base, search) {
        if (search.isBlank()) base else base.filter { it.song.title.contains(search, true) || it.song.artist.contains(search, true) }
    }
    val ready = matched.filter { it.job.state == DownloadState.Complete }
    val moving = matched.filter { it.job.state != DownloadState.Complete }
    val complete = rows.count { it.job.state == DownloadState.Complete }
    val pendingCount = rows.size - complete
    val totalBytes = rows.sumOf { it.job.bytes }
    val chooseFolder = {
        java.awt.EventQueue.invokeLater {
            val chooser = JFileChooser(folder)
            chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION)
                dispatch(DesktopCommand.SetDownloadFolder(chooser.selectedFile))
        }
    }
    val pageEnd = RiffSpace.screenEdge + RiffHome.pageEnd
    val edge = Modifier.padding(end = pageEnd)
    Column(modifier.fillMaxSize().padding(start = RiffSpace.screenEdge, top = RiffSpace.screenEdge),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
        // Change 2: the count, size and folder on one line, and the folder chooser out of the ⋮ menu.
        Row(Modifier.fillMaxWidth().then(edge).riseIn(0), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Column(Modifier.weight(1f)) {
                RiffText("Downloads", style = RiffPage.title)
                RiffText(downloadsHeaderLine(rows.size, totalBytes, folder), style = RiffText.body, color = RiffColors.muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DownloadsPill("Change folder", RiffIcons.Folder, onClick = chooseFolder)
        }
        if (pending != null) Row(Modifier.then(edge), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("Download removed.", color = RiffColors.muted)
            RiffLink("Undo", { dispatch(DesktopCommand.UndoDownloadRemoval) })
        }
        // Change 3: soft chips, and search behind an icon until it is wanted.
        Row(Modifier.fillMaxWidth().then(edge).riseIn(1), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            val labels = listOf("All", "Ready offline", if (pendingCount > 0) "Downloading $pendingCount" else "Downloading")
            RiffChipGroup(labels, DOWNLOAD_CHIPS.indexOf(chip).coerceAtLeast(0),
                onSelect = { chip = DOWNLOAD_CHIPS[it] }, soft = true)
            Box(Modifier.weight(1f))
            if (searching) DownloadsSearch(search, { search = it }) { search = ""; searching = false }
            else RiffIconButton(RiffIcons.Search, "Search downloads") { searching = true }
        }
        when {
            // Change 4: no table header over an empty page; the shared card at the left with a way onwards.
            rows.isEmpty() -> RiffEmptyState(RiffIcons.Download, "No downloads yet",
                "Save a song offline from its menu, and it waits here for when you're offline.", "Browse Home",
                { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home)) }, modifier = edge, alignStart = true)
            (chip != "Downloading" && ready.isNotEmpty()) || (chip != "Ready offline" && moving.isNotEmpty()) ->
                RiffLazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(end = pageEnd, bottom = RiffPlayerBar.clearance)) {
                    // Change 6: what is still arriving first, then what is ready to play.
                    if (chip != "Ready offline" && moving.isNotEmpty()) {
                        item(key = "moving-heading") {
                            val allPaused = moving.all { it.job.state == DownloadState.Paused || it.job.state == DownloadState.Failed }
                            DownloadsGroupHeading("Downloading", if (allPaused) "Resume all" else "Pause all",
                                if (allPaused) RiffIcons.Play else RiffIcons.Pause) {
                                moving.filter { (it.job.state in MOVING) != allPaused }
                                    .forEach { dispatch(DesktopCommand.PauseDownload(it.job.scope, it.job.trackId, !allPaused)) }
                            }
                        }
                        items(moving, key = { "m:" + it.job.scope + ":" + it.job.trackId }) { item ->
                            DownloadRow(item, dispatch) { dispatch(DesktopCommand.PlayTrack(item.song)) }
                        }
                    }
                    if (chip != "Downloading" && ready.isNotEmpty()) {
                        item(key = "ready-heading") {
                            DownloadsGroupHeading("Ready offline", "Play all", RiffIcons.Play,
                                top = chip != "Ready offline" && moving.isNotEmpty()) {
                                dispatch(DesktopCommand.PlayCollection(ready.map { it.song }, 0))
                            }
                        }
                        val songs = ready.map { it.song }
                        items(ready.size, key = { "r:" + ready[it].job.scope + ":" + ready[it].job.trackId }) { index ->
                            DownloadRow(ready[index], dispatch) { dispatch(DesktopCommand.PlayCollection(songs, index)) }
                        }
                    }
                }
            else -> RiffText("Nothing matches.", color = RiffColors.muted, maxLines = 3)
        }
    }
}

/** The three chips' keys; the old names ("Downloaded", "Pending") still choose them. */
private val DOWNLOAD_CHIPS = listOf("All", "Ready offline", "Downloading")
private fun downloadsChip(name: String) = when (name) {
    "Downloaded", "Ready offline" -> "Ready offline"
    "Pending", "Downloading" -> "Downloading"
    else -> "All"
}

/** A soft filled pill, like the shelves' More, with an optional icon. */
@Composable
private fun DownloadsPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    Row(Modifier.height(RiffHome.arrow).clip(RoundedCornerShape(RiffRadius.pill))
        .background(RiffColors.white.copy(alpha = RiffHome.softFill))
        .riffClickable(focusShape = RoundedCornerShape(RiffRadius.pill), role = Role.Button, label = label, onClick = onClick)
        .semantics { contentDescription = label }.padding(horizontal = RiffHome.morePad),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        icon?.let { RiffIcon(it, tint = RiffColors.white, modifier = Modifier.size(RiffLibrary.playGlyph)) }
        RiffText(label, style = RiffText.subtitle.copy(fontWeight = FontWeight.SemiBold), color = RiffColors.white)
    }
}

@Composable
private fun DownloadsGroupHeading(title: String, action: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    top: Boolean = false, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = if (top) RiffSpace.block else RiffDesktop.zero, bottom = RiffSpace.item)
        .testTag("downloads_group:$title"), verticalAlignment = Alignment.CenterVertically) {
        RiffText(title, style = RiffSearch.sectionHeading, modifier = Modifier.weight(1f))
        DownloadsPill(action, icon, onClick = onAction)
    }
}

@Composable
private fun DownloadsSearch(value: String, onValue: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.width(RiffCollection.searchWidth).height(RiffDesktop.iconTarget)
        .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffRadius.pill))
        .padding(start = RiffDesktop.rowInset), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) RiffText("Search downloaded songs", style = RiffText.subtitle, color = RiffColors.muted)
            BasicTextField(value, onValue, singleLine = true,
                textStyle = RiffText.subtitle.copy(color = RiffColors.white), cursorBrush = SolidColor(RiffColors.pink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search downloaded songs" })
        }
        RiffIconButton(RiffIcons.Close, "Close search", onClick = onClose)
    }
}

/**
 * Change 5: a download as the playlist page draws a song - a cover that plays on hover, the title over the artist and
 * album, a thin pink bar while it arrives, then its state or size, its own action and the song menu. A click plays it.
 */
@Composable
private fun DownloadRow(item: DesktopDownloadItem, dispatch: HostCommandSink, onPlay: () -> Unit) {
    val job = item.job
    val song = item.song
    val motion = LocalMotionPolicy.current
    val progress by animateFloatAsState(if (job.total > 0) job.bytes.toFloat() / job.total else 0f,
        GlassMotion.timed(GlassMotion.artworkMs, motion), label = "download progress")
    val tick by animateFloatAsState(if (job.state == DownloadState.Complete) 1f else 0f,
        GlassMotion.pop(motion), label = "ready tick")
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val playAlpha by animateFloatAsState(if (hovered) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "download play")
    val host = LocalDesktopHost.current
    val snapshot = host?.state?.collectAsState()?.value
    val playing = snapshot?.currentTrack?.let { it.id == song.id && it.scope == song.scope } == true
    var menu by remember { mutableStateOf(false) }
    var menuButton by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val remove = MenuAction("remove-download", "Remove download", RiffIcons.Close) {
        dispatch(DesktopCommand.RemoveDownload(job.scope, job.trackId)) }
    val actions = remember(song, snapshot, job.state) {
        host?.let {
            songActions(song, ActionContext(it::dispatch, neverPlay = snapshot?.neverPlayEntries.orEmpty(),
                accountToken = snapshot?.accountToken, accountConnected = snapshot?.let { s -> canLikeOnAccount(song, s) } ?: false,
                accountLiked = snapshot?.accountLikes?.get(song.accountVideoId()),
                downloaded = job.state == DownloadState.Complete)).filter { action -> action.id != "download" }
        }.orEmpty() + remove
    }
    RiffSongContextMenu(song) {
        Row(Modifier.fillMaxWidth().height(RiffCollection.row).clip(RoundedCornerShape(RiffRadius.artwork)).hoverable(interaction)
            .riffClickable(role = Role.Button, label = song.title, onClick = onPlay)
            .padding(horizontal = RiffSpace.item).testTag("download_row"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffCollection.artwork).clip(RoundedCornerShape(RiffRadius.artwork))
                .riffClickable(label = "Play ${song.title}", hover = HoverKind.None, onClick = onPlay)) {
                Box(Modifier.matchParentSize().trackArtwork(song, requestPixels = 96))
                if (playAlpha > 0f) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = RiffOpacity.selected))
                    .graphicsLayer { alpha = playAlpha }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffSearch.playGlyph))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap)) {
                RiffText(song.title, style = RiffText.body, color = if (playing) RiffColors.pink else RiffColors.white,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                RiffText(listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · "),
                    style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (job.state in MOVING) Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline)
                    .background(RiffColors.white.copy(alpha = RiffOpacity.quiet))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(RiffColors.pink))
                }
            }
            if (job.state == DownloadState.Complete) {
                Box(Modifier.graphicsLayer { scaleX = tick; scaleY = tick }) {
                    RiffIcon(RiffIcons.Check, tint = RiffColors.pink, modifier = Modifier.size(RiffLibrary.playGlyph),
                        label = "Ready offline")
                }
                RiffText(downloadSizeText(job.bytes), style = RiffText.subtitle, color = RiffColors.muted,
                    modifier = Modifier.width(RiffCollection.sizeWidth), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                RiffText(if (song.durationMs > 0) formatDuration(song.durationMs) else "", style = RiffText.subtitle,
                    color = RiffColors.muted, modifier = Modifier.width(RiffCollection.lengthWidth),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
            } else {
                RiffText(downloadStatusWord(job), style = RiffText.subtitle,
                    color = if (job.state == DownloadState.Failed) RiffColors.pink else RiffColors.white)
                val (icon, label, action) = when (job.state) {
                    DownloadState.Paused -> Triple(RiffIcons.Play, "Resume download",
                        { dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, false)) })
                    DownloadState.Failed -> Triple(RiffIcons.Refresh, "Retry download",
                        { dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, false)) })
                    else -> Triple(RiffIcons.Pause, "Pause download",
                        { dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, true)) })
                }
                RiffIconButton(icon, label, onClick = action)
            }
            Box {
                Box(Modifier.size(RiffCollection.more).onGloballyPositioned { menuButton = it.boundsInWindow() }.clip(CircleShape)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${song.title}",
                        hover = HoverKind.None) { menu = true }
                    .semantics { contentDescription = "More for ${song.title}" }, contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.More, tint = RiffColors.muted, modifier = Modifier.size(RiffSearch.playGlyph))
                }
                RiffMenuPopup(actions, buttonAnchor = menuButton, expanded = menu, onDismiss = { menu = false })
            }
        }
    }
}
