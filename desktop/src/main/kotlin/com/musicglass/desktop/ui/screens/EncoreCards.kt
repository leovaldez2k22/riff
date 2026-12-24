package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.musicglass.data.encore.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The sizes of Encore's cards: a song's own history, one day, and the row of songs left alone. */

private val cardDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

/**
 * Feature 3 (25 December 2026): "History in Encore" on a song opens this card. It used to open the whole History page,
 * and the numbers below had been written but were shown nowhere.
 */
@Composable
internal fun SongHistoryDialog(song: SongItem, source: EncoreDataSource, dispatch: HostCommandSink) {
    val close = { dispatch(DesktopCommand.ShowSongHistory(null)) }
    val read by produceState<Pair<Boolean, EncoreHistory?>>(false to null, song.id, source) {
        value = true to try { source.encoreHistory(EncoreKind.SONG, song.id) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null }
    }
    RiffGlassPopup(expanded = true, onDismissRequest = close, anchor = null, veil = true, width = EncoreCardTokens.width,
        paneTitle = "Your history with ${song.title}") {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("song_history"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(EncoreCardTokens.cover).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(song))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                    RiffText("Your history with", style = RiffText.subtitle, color = RiffColors.muted)
                    RiffText(song.title, style = RiffText.rowTitle.copy(fontSize = RiffDialog.titleSize), maxLines = 2)
                    RiffText(song.artist, style = RiffText.body, color = RiffColors.muted, maxLines = 1)
                }
            }
            val (loaded, history) = read
            when {
                !loaded -> CollectionLoadingRows(rows = 2)
                history == null -> RiffText("Not played yet. Its plays will show here.", style = RiffText.body, color = RiffColors.muted, maxLines = 2,
                    modifier = Modifier.testTag("song_history_empty"))
                else -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.section)) {
                        HistoryFigure("First heard", history.firstDay.format(cardDate), Modifier.weight(1.4f))
                        HistoryFigure("Plays", "%,d".format(history.plays), Modifier.weight(1f))
                        HistoryFigure("Listened", encoreShortTime(history.listenedMs), Modifier.weight(1f))
                        history.rankThisYear?.let { HistoryFigure("This year", "Number $it", Modifier.weight(1f)) }
                    }
                    HistoryBars(history.bars)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
                RiffButton("All history", { close(); dispatch(DesktopCommand.OpenHistory()) }, emphasis = ButtonEmphasis.Quiet)
                RiffButton("Close", close, emphasis = ButtonEmphasis.Primary)
            }
        }
    }
}

@Composable
private fun HistoryFigure(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        RiffText(label, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        RiffText(value, style = RiffText.rowTitle, maxLines = 1)
    }
}

/** One bar for each month (for each year when there are more than two years of them). */
@Composable
private fun HistoryBars(bars: List<EncoreBar>) {
    if (bars.size < 2) return
    val accent = LocalAccent.current
    val most = bars.maxOf { it.listenedMs }.coerceAtLeast(1L)
    val byYear = bars.first().opens?.range == EncoreRange.Year
    fun name(bar: EncoreBar) = bar.start.format(DateTimeFormatter.ofPattern(if (byYear) "yyyy" else "MMM yyyy", Locale.ENGLISH))
    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        Row(Modifier.fillMaxWidth().height(EncoreCardTokens.chartHeight).clearAndSetSemantics {
            contentDescription = "Listened, by " + (if (byYear) "year" else "month") + ": " + bars.filter { it.listenedMs > 0 }.joinToString { name(it) + " " + encoreShortTime(it.listenedMs) }
        }, horizontalArrangement = Arrangement.spacedBy(EncoreCardTokens.barGap), verticalAlignment = Alignment.Bottom) {
            bars.forEach { bar ->
                val share = bar.listenedMs.toFloat() / most
                Box(Modifier.weight(1f).heightIn(min = EncoreCardTokens.barFloor).fillMaxHeight(share.coerceAtLeast(.001f)).clip(RoundedCornerShape(RiffRadius.artwork / 3))
                    .background(if (bar.listenedMs > 0) accent else RiffColors.white.copy(alpha = RiffOpacity.quiet)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RiffText(name(bars.first()), style = RiffText.subtitle, color = RiffColors.muted)
            RiffText(name(bars.last()), style = RiffText.subtitle, color = RiffColors.muted)
        }
    }
}

/** Feature 49: a day of Encore's calendar, opened: its songs, to play again or keep as a playlist. */
@Composable
internal fun EncoreDayDialog(day: LocalDate, source: EncoreDataSource, dispatch: HostCommandSink, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val songs by produceState<List<EncoreItem>?>(null, day, source) {
        value = try { source.encoreDay(day) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { emptyList() }
    }
    val words = day.format(cardDate)
    fun withTracks(use: (List<SongItem>) -> Unit) {
        val rows = songs.orEmpty()
        scope.launch { rows.mapNotNull { source.encoreTrack(it.key) }.takeIf { it.isNotEmpty() }?.let(use); onDismiss() }
    }
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true, width = EncoreCardTokens.width, paneTitle = words) {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("encore_day"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            Column {
                RiffText(words, style = RiffText.rowTitle.copy(fontSize = RiffDialog.titleSize))
                songs?.takeIf { it.isNotEmpty() }?.let { rows ->
                    RiffText("${rows.size} ${if (rows.size == 1) "song" else "songs"}, ${encoreShortTime(rows.sumOf { it.listenedMs })}", style = RiffText.subtitle, color = RiffColors.muted)
                }
            }
            val rows = songs
            when {
                rows == null -> CollectionLoadingRows(rows = 4)
                rows.isEmpty() -> RiffText("Nothing played that day.", style = RiffText.body, color = RiffColors.muted)
                else -> RiffLazyColumn(Modifier.fillMaxWidth().heightIn(max = EncoreCardTokens.dayListHeight)) {
                    items(rows.size, key = { rows[it].key }) { at ->
                        val item = rows[at]
                        Row(Modifier.fillMaxWidth().riffClickable(focusShape = RoundedCornerShape(RiffRadius.artwork), role = Role.Button, label = "Play ${item.title}") {
                                scope.launch { source.encoreTrack(item.key)?.let { dispatch(DesktopCommand.PlayTrack(it)) } }
                            }.padding(vertical = RiffSpace.tight), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(RiffDesktop.iconTarget).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(item.picture()))
                            Column(Modifier.weight(1f)) {
                                RiffText(item.title, style = RiffText.body, maxLines = 1)
                                RiffText(item.subtitle, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                            }
                            RiffText(if (item.plays == 1) "1 play" else "${item.plays} plays", style = RiffText.subtitle, color = RiffColors.muted)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End)) {
                RiffButton("Close", onDismiss, emphasis = ButtonEmphasis.Quiet)
                if (!rows.isNullOrEmpty()) {
                    RiffButton("Save as a playlist", { withTracks { dispatch(DesktopCommand.CreatePlaylistFromTracks(words, it)) } }, emphasis = ButtonEmphasis.Secondary)
                    RiffButton("Play", { withTracks { dispatch(DesktopCommand.PlayCollection(it)) } }, emphasis = ButtonEmphasis.Primary)
                }
            }
        }
    }
}

private fun EncoreItem.picture() = EmptyDesktopTrack.copy(id = "encore-art:$key", title = title, artworkUrl = artwork)

/** Feature 4: songs played often and then not for two months. The row is left out when there are none. */
@Composable
internal fun EncoreLovedPanel(songs: List<EncoreItem>, onPlay: (EncoreItem) -> Unit, onPlayAll: (List<EncoreItem>) -> Unit) {
    val corner = RoundedCornerShape(RiffRedesignEncore.oldCorner)
    EncoreDarkPanel(Modifier.fillMaxWidth().testTag("encore_loved")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                RiffText("Loved, then stopped", style = RiffRedesignEncore.sectionTitleStyle, color = RiffColors.white, tracked = false)
                RiffText("Songs you played often, but not in the last 60 days", style = RiffRedesignEncore.sectionSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignEncore.bodyAlpha), tracked = false, modifier = Modifier.padding(top = RiffRedesignEncore.sectionSubTop))
            }
            RiffButton("Play all", { onPlayAll(songs) }, emphasis = ButtonEmphasis.Secondary)
        }
        Row(Modifier.fillMaxWidth().padding(top = RiffRedesignEncore.oldTop).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            songs.forEach { item ->
                Column(Modifier.width(EncoreCardTokens.lovedCover).riffClickable(focusShape = corner, role = Role.Button, label = "Play ${item.title}") { onPlay(item) }) {
                    Box(Modifier.size(EncoreCardTokens.lovedCover).clip(corner).trackArtwork(item.picture()))
                    RiffText(item.title, style = RiffRedesignEncore.oldTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1, modifier = Modifier.padding(top = RiffRedesignEncore.oldTitleTop))
                    RiffText("${item.subtitle.ifBlank { "Song" }} \u00b7 ${item.plays} plays", style = RiffRedesignEncore.oldSubStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignEncore.factSmallAlpha), tracked = false, maxLines = 1)
                }
            }
        }
    }
}
