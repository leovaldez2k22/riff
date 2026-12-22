package com.musicglass.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** N14: moving the start keeps the length and stays inside the song; the length moves the end, 5 to 60 seconds. */
internal fun movedClip(durationMs: Long, startMs: Long, lengthMs: Long): ClipCut? {
    val length = lengthMs.coerceIn(CLIP_MIN_MS, minOf(CLIP_MAX_MS, durationMs.coerceAtLeast(CLIP_MIN_MS)))
    val start = startMs.coerceIn(0L, (durationMs - length).coerceAtLeast(0L))
    return clipCut(durationMs, start, start + length)
}

/**
 * Desktop list N14 (23 December 2026): "Save a clip" always took 0:30 to 1:00. It now starts at the chorus when the song's
 * lyrics show one, and the start and the length can be moved before it is saved.
 */
@Composable
internal fun SaveClipDialog(song: SongItem, onDismiss: () -> Unit, dispatch: HostCommandSink) {
    val host = LocalDesktopHost.current
    val duration = song.durationMs
    var cut by remember(song.id) { mutableStateOf(clipFirstCut(duration)) }
    var moved by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(song.id) {
        val lyrics = host?.keptLyrics(song)
        val chorus = withContext(Dispatchers.Default) { chorusClipCut(duration, null, lyrics) }
        if (!moved && chorus != null) cut = chorus
    }
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true, width = RiffToolDialog.compactWidth, paneTitle = "Save a clip") {
        SaveClipPanel(song, cut, { cut = it; moved = true }, onDismiss) { part ->
            onDismiss()
            // N5: Windows' own save window, as the other exports use. The type follows from the download, so Riff adds it.
            val suggested = clipFileName(song.title, song.artist, part, "").removeSuffix(".")
            javax.swing.SwingUtilities.invokeLater {
                val owner = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                    ?: java.awt.Frame.getFrames().firstOrNull { it.isShowing }
                chooseDesktopSaveFile(owner, "Save audio clip", suggested)?.let { file ->
                    dispatch(DesktopCommand.SaveClip(song, file, part, fade = false))
                }
            }
        }
    }
}

@Composable
internal fun SaveClipPanel(song: SongItem, cut: ClipCut?, onCut: (ClipCut) -> Unit, onDismiss: () -> Unit, onSave: (ClipCut) -> Unit) {
    val duration = song.durationMs
    Column(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item).testTag("save_clip"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Save a clip", style = RiffText.sectionHeading)
        RiffText(song.title, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        if (cut == null) RiffText("This song is too short for a clip.", color = RiffColors.muted)
        else {
            RiffText("${formatDuration(cut.startMs)} to ${formatDuration(cut.endMs)}", style = RiffText.rowTitle, modifier = Modifier.testTag("save_clip_part"))
            val lastStart = (duration - cut.lengthMs).coerceAtLeast(1L)
            RiffSlider("Starts at", cut.startMs / 1000f, 0f..(lastStart / 1000f), { at ->
                movedClip(duration, (at * 1000).toLong(), cut.lengthMs)?.let(onCut)
            }, step = 1f, valueText = { formatDuration((it * 1000).toLong()) })
            val longest = minOf(CLIP_MAX_MS, duration).coerceAtLeast(CLIP_MIN_MS + 1_000L)
            RiffSlider("Length", cut.lengthMs / 1000f, (CLIP_MIN_MS / 1000f)..(longest / 1000f), { seconds ->
                movedClip(duration, cut.startMs, Math.round(seconds) * 1000L)?.let(onCut)
            }, step = 1f, valueText = { "${Math.round(it)} s" })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            RiffButton("Cancel", onDismiss, emphasis = ButtonEmphasis.Quiet)
            if (cut != null) RiffButton("Save", { onSave(cut) }, emphasis = ButtonEmphasis.Primary)
        }
    }
}
