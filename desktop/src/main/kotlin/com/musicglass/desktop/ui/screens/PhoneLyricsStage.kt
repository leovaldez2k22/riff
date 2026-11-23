package com.musicglass.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.musicglass.desktop.sync.pairingCountdownTicks
import com.musicglass.sync.NowPlaying
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * PLAN.md Task 14.11: returns the phone's current playback position corrected for message age,
 * never playing any audio on the laptop.
 */
internal fun phoneLyricsPositionMs(nowPlaying: NowPlaying, wallNowMs: Long): Long =
    nowPlaying.positionAt(wallNowMs)

/** Active synced lyric line index for [nowPlaying] at [wallNowMs] (-1 when unsynced or before first line). */
internal fun phoneLyricsActiveLine(document: LyricsDocument, nowPlaying: NowPlaying, wallNowMs: Long): Int {
    if (!document.timed || document.lines.isEmpty()) return -1
    val pos = phoneLyricsPositionMs(nowPlaying, wallNowMs)
    var active = -1
    for (i in document.lines.indices) {
        if (document.lines[i].startMs <= pos) active = i else break
    }
    return active
}

/**
 * PLAN.md Task 14.11: full-screen synced lyrics and artwork view following the phone's [NowPlaying]
 * position corrected by message age. Fetches lyrics through desktop's own lookup and plays no audio.
 */
@Composable
internal fun PhoneLyricsStage(
    nowPlaying: NowPlaying?,
    peerName: String,
    loadLyrics: suspend (SongItem) -> LyricsDocument?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    nowProvider: () -> Long = System::currentTimeMillis,
    preloadedDocument: LyricsDocument? = null,
) {
    var document by remember(nowPlaying?.songId, preloadedDocument) { mutableStateOf(preloadedDocument) }
    var loading by remember(nowPlaying?.songId, preloadedDocument) { mutableStateOf(preloadedDocument == null && nowPlaying != null) }
    var wallNow by remember { mutableLongStateOf(nowProvider()) }

    LaunchedEffect(nowPlaying?.songId, preloadedDocument) {
        if (preloadedDocument != null || nowPlaying == null) {
            document = preloadedDocument
            loading = false
            return@LaunchedEffect
        }
        loading = true
        val track = SongItem(
            id = "youtube:${nowPlaying.songId}",
            title = nowPlaying.title,
            artist = nowPlaying.artist,
            album = "",
            durationMs = nowPlaying.durationMs,
            dominantColor = RiffColors.raised,
            deckMesh = EmptyDesktopTrack.deckMesh,
            lyrics = emptyList(),
            scope = "guest",
            artworkUrl = nowPlaying.artworkUrl.takeIf { it.startsWith("https://") },
        )
        document = withContext(Dispatchers.IO) { runCatching { loadLyrics(track) }.getOrNull() }
        loading = false
    }

    LaunchedEffect(nowPlaying?.songId, nowPlaying?.playing) {
        if (nowPlaying != null && nowPlaying.playing) {
            pairingCountdownTicks(intervalMs = 200L, nowProvider = nowProvider).collect { wallNow = it }
        } else {
            wallNow = nowProvider()
        }
    }

    RiffLazyColumn(
        modifier = modifier.fillMaxSize().padding(RiffSpace.screenEdge).testTag("phone_lyrics_stage"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.block),
    ) {
        item(key = "phone-lyrics-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
            ) {
                Column(Modifier.weight(1f)) {
                    RiffText(nowPlaying?.title ?: "Nothing playing on $peerName", style = RiffPage.title, maxLines = 2)
                    if (nowPlaying != null) {
                        val subtitle = listOf(nowPlaying.artist, "Playing on $peerName").filter(String::isNotBlank).joinToString(" · ")
                        RiffText(subtitle, color = RiffColors.muted, maxLines = 1)
                    }
                }
                RiffButton("Close", onClose, emphasis = ButtonEmphasis.Secondary, modifier = Modifier.testTag("phone_lyrics_close"))
            }
        }
        val doc = document
        when {
            nowPlaying == null -> item(key = "phone-lyrics-idle") {
                RiffText("Start playing on your phone to follow synced lyrics here.", color = RiffColors.muted)
            }
            loading -> item(key = "phone-lyrics-loading") {
                RiffText("Looking up lyrics…", color = RiffColors.muted)
            }
            doc == null || doc.lines.isEmpty() -> item(key = "phone-lyrics-empty") {
                RiffText("No lyrics found for this song.", color = RiffColors.muted)
            }
            else -> {
                val activeIndex = phoneLyricsActiveLine(doc, nowPlaying, wallNow)
                items(doc.lines.size, key = { "line-$it" }) { idx ->
                    val line = doc.lines[idx]
                    val active = idx == activeIndex
                    RiffText(
                        text = line.text,
                        style = if (active) RiffText.sectionHeading else RiffText.rowTitle,
                        color = if (active) RiffColors.white else RiffColors.muted,
                        maxLines = 4,
                        modifier = Modifier.testTag(if (active) "phone_lyrics_active_line" else "phone_lyrics_line:$idx"),
                    )
                }
            }
        }
    }
}
