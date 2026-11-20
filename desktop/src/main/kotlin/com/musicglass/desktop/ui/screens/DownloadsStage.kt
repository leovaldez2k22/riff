package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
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

/**
 * Recovery R4.17 (vision 2.8, G34, M42): Downloads. The phone's header line, All/Downloaded/Pending chips with the
 * pending count, a search field, and one table whose Status cell carries the words, the pink progress bar, the pause,
 * resume or restart action, and the green tick that pops in when a download becomes ready.
 */
@Composable
internal fun DownloadsStage(rows: List<DesktopDownloadItem>, pending: Pair<String, String>?, folder: String,
    dispatch: HostCommandSink, modifier: Modifier = Modifier, initialChip: String = "All",
    initialSearch: String = "") {
    var chip by remember { mutableStateOf(initialChip) }
    var search by remember { mutableStateOf(initialSearch) }
    var menu by remember { mutableStateOf(false) }
    val visible = remember(rows, pending, chip, search) {
        val base = rows.filter { (it.job.scope to it.job.trackId) != pending }
        val byChip = when (chip) {
            "Downloaded" -> base.filter { it.job.state == DownloadState.Complete }
            "Pending" -> base.filter { it.job.state != DownloadState.Complete }
            else -> base
        }
        if (search.isBlank()) byChip else byChip.filter {
            it.song.title.contains(search, true) || it.song.artist.contains(search, true)
        }
    }
    val complete = rows.count { it.job.state == DownloadState.Complete }
    val pendingCount = rows.size - complete
    val totalBytes = rows.sumOf { it.job.bytes }
    val actions = listOfNotNull(
        MenuAction("choose", "Choose downloads folder", RiffIcons.Download) {
            java.awt.EventQueue.invokeLater {
                val chooser = JFileChooser(folder)
                chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION)
                    dispatch(DesktopCommand.SetDownloadFolder(chooser.selectedFile))
            }
        },
        pending?.let { MenuAction("undo", "Undo removal", RiffIcons.Back) { dispatch(DesktopCommand.UndoDownloadRemoval) } }
    )
    Column(modifier.fillMaxSize().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.screenEdge),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Row(Modifier.fillMaxWidth().riseIn(0), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                RiffText("Downloads", style = RiffPage.title)
                RiffText("Kept on this PC \u00b7 ${counted(rows.size, "song")}, ${downloadSizeText(totalBytes)}",
                    style = RiffText.body, color = RiffColors.muted)
            }
            Box {
                RiffIconButton(RiffIcons.More, "Download options") { menu = true }
                RiffMenuPopup(actions, expanded = menu, onDismiss = { menu = false })
            }
        }
        if (pending != null) Row(verticalAlignment = Alignment.CenterVertically) {
            RiffText("Download removed.", color = RiffColors.muted)
            RiffLink("Undo", { dispatch(DesktopCommand.UndoDownloadRemoval) })
        }
        Row(Modifier.fillMaxWidth().riseIn(1), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffChipGroup(listOf("All", "Downloaded", "Pending ($pendingCount)"), when (chip) {
                "Downloaded" -> 1; "Pending" -> 2; else -> 0
            }, onSelect = { chip = listOf("All", "Downloaded", "Pending")[it] })
            Box(Modifier.weight(1f))
            Box(Modifier.width(RiffCollection.searchWidth).height(RiffDesktop.iconTarget)
                .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffRadius.pill))
                .padding(horizontal = RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
                if (search.isEmpty()) RiffText("Search downloaded songs", style = RiffText.subtitle, color = RiffColors.muted)
                BasicTextField(search, { search = it }, singleLine = true,
                    textStyle = RiffText.subtitle.copy(color = RiffColors.white), cursorBrush = SolidColor(RiffColors.pink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search downloaded songs" })
            }
        }
        Row(Modifier.fillMaxWidth().height(RiffDesktop.iconTarget).padding(horizontal = RiffSpace.item),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Spacer(Modifier.width(RiffCollection.artwork))
            RiffText("Title", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.weight(2f))
            RiffText("Artist", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.weight(1.3f))
            RiffText("Status", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.weight(1.2f))
            RiffText("Size", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.width(RiffCollection.lengthWidth))
            // Audit S11: the same 32 dp action cell as each row.
            Spacer(Modifier.width(RiffDesktop.iconTarget))
        }
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f)) {
                if (rows.isEmpty()) RiffEmptyState(RiffIcons.Download, "No downloads yet",
                    "Save a song offline from its menu, or import a folder in Library.", "Open Library",
                    { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library)) })
                else RiffText("Nothing matches.", color = RiffColors.muted, maxLines = 3)
            }
        } else RiffLazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),) {
            items(visible, key = { it.job.scope + ":" + it.job.trackId }) { item ->
                DownloadRow(item, dispatch)
            }
        }
    }
}

@Composable
private fun DownloadRow(item: DesktopDownloadItem, dispatch: HostCommandSink) {
    val job = item.job
    val progress by animateFloatAsState(if (job.total > 0) job.bytes.toFloat() / job.total else 0f,
        GlassMotion.timed(GlassMotion.artworkMs, LocalMotionPolicy.current), label = "download progress")
    val tick by animateFloatAsState(if (job.state == DownloadState.Complete) 1f else 0f,
        GlassMotion.pop(LocalMotionPolicy.current), label = "ready tick")
    Row(Modifier.fillMaxWidth().height(RiffLibrary.row).padding(horizontal = RiffSpace.item),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Box(Modifier.size(RiffCollection.artwork).clip(RoundedCornerShape(RiffRadius.artwork))
            .trackArtwork(item.song, requestPixels = 96))
        RiffText(item.song.title, modifier = Modifier.weight(2f), style = RiffText.body)
        RiffText(item.song.artist, modifier = Modifier.weight(1.3f), style = RiffText.body, color = RiffColors.muted)
        Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffDesktop.microInset)) {
                RiffText(downloadStatusWord(job), style = RiffText.subtitle,
                    color = if (job.state == DownloadState.Complete) RiffColors.muted else RiffColors.white)
                if (job.state == DownloadState.Complete) Box(Modifier.graphicsLayer {
                    scaleX = tick; scaleY = tick
                }) { RiffIcon(RiffIcons.Check, tint = RiffColors.pink, modifier = Modifier.size(RiffLibrary.playGlyph),
                    label = "Ready offline") }
            }
            if (job.state in setOf(DownloadState.Transferring, DownloadState.Queued, DownloadState.Resolving,
                    DownloadState.Verifying)) {
                Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline)
                    .background(RiffColors.white.copy(alpha = RiffOpacity.quiet))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(RiffColors.pink))
                }
            }
        }
        RiffText(downloadSizeText(job.bytes), style = RiffText.subtitle, color = RiffColors.muted,
            modifier = Modifier.width(RiffCollection.lengthWidth))
        val (icon, label, action) = when (job.state) {
            DownloadState.Paused -> Triple(RiffIcons.Play, "Resume download",
                { dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, false)) })
            DownloadState.Failed -> Triple(RiffIcons.Refresh, "Retry download",
                { dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, false)) })
            DownloadState.Complete -> Triple(RiffIcons.Close, "Remove download",
                { dispatch(DesktopCommand.RemoveDownload(job.scope, job.trackId)) })
            else -> Triple(RiffIcons.Pause, "Pause download",
                { dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, true)) })
        }
        Box(Modifier.width(RiffDesktop.iconTarget), contentAlignment = Alignment.Center) { RiffIconButton(icon, label, onClick = action) }
    }
}
