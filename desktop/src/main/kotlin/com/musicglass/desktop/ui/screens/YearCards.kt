package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import com.musicglass.data.TrackRecord
import com.musicglass.data.encore.*
import java.awt.EventQueue
import java.io.File
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlinx.coroutines.*

/*
 * Feature 55: the year in pictures. The numbers are Encore's own, read from this PC; nothing is sent anywhere. The cards
 * are made only from a year with enough in it, so a thin one is never dressed up.
 */
internal const val YEAR_CARD_WIDTH = 1080
internal const val YEAR_CARD_HEIGHT = 1350
internal const val YEAR_MIN_PLAYS = 300
internal const val YEAR_MIN_MS = 20 * 3_600_000L
internal const val YEAR_MIN_DAYS = 90L

internal data class YearLine(val title: String, val detail: String, val artwork: String? = null)
/** One picture. [big] is its large figure or name; [lines] is its list. */
internal data class YearCard(val heading: String, val big: String, val small: String = "", val lines: List<YearLine> = emptyList(), val artwork: String? = null, val ranked: Boolean = false)

/** Whether [summary], a year of Encore, holds enough for pictures: many plays, many hours, and months of history. */
internal fun yearReady(summary: EncoreSummary, today: LocalDate): Boolean {
    if (summary.period.range != EncoreRange.Year || summary.plays < YEAR_MIN_PLAYS || summary.listenedMs < YEAR_MIN_MS) return false
    val from = maxOf(summary.period.start, summary.historyStart ?: return false)
    return ChronoUnit.DAYS.between(from, minOf(summary.period.end, today.plusDays(1))) >= YEAR_MIN_DAYS
}

private fun hours(ms: Long) = if (ms >= 3_600_000L) counted(ms / 3_600_000L, "hour") else counted(ms / 60_000L, "minute")
private fun clockHour(hour: Int) = when (hour) { 0 -> "midnight"; 12 -> "noon"; in 1..11 -> "$hour in the morning"; in 13..17 -> "${hour - 12} in the afternoon"; in 18..21 -> "${hour - 12} in the evening"; else -> "${hour - 12} at night" }

/** The year's cards, each only when there is something to say. */
internal fun yearCards(summary: EncoreSummary): List<YearCard> = buildList {
    val year = summary.period.start.year.toString()
    val songs = summary.top(EncoreKind.SONG); val artists = summary.top(EncoreKind.ARTIST); val albums = summary.top(EncoreKind.ALBUM)
    val heading = if (summary.running) "$year so far" else "Your $year"
    add(YearCard(heading, hours(summary.listenedMs), "of music", listOf(
        YearLine(counted(summary.plays, "play"), counted(summary.songs, "different song")), YearLine(counted(summary.artists, "artist"), counted(summary.albums, "album"))), songs.firstOrNull()?.artwork))
    songs.firstOrNull()?.let { add(YearCard("Song of the year", it.title, "${it.subtitle} \u00b7 ${counted(it.plays, "play")}", artwork = it.artwork)) }
    if (songs.size >= 3) add(YearCard("Top songs", "", lines = songs.take(5).map { YearLine(it.title, it.subtitle, it.artwork) }, artwork = songs.first().artwork, ranked = true))
    if (artists.size >= 3) add(YearCard("Top artists", "", lines = artists.take(5).map { YearLine(it.title, hours(it.listenedMs), it.artwork) }, artwork = artists.first().artwork ?: songs.firstOrNull()?.artwork, ranked = true))
    albums.firstOrNull()?.let { add(YearCard("Album of the year", it.title, "${it.subtitle} \u00b7 ${hours(it.listenedMs)}", artwork = it.artwork)) }
    val habits = listOfNotNull(
        summary.goldenHour?.let { YearLine("Most music around ${clockHour(it)}", "Your golden hour") },
        summary.habits.streakDays.takeIf { it >= 3 }?.let { YearLine("$it days in a row", "Longest run with music every day") },
        summary.habits.mostRepeatedTitle?.takeIf { summary.habits.mostRepeatedPlays >= 5 }?.let { YearLine(it, "${counted(summary.habits.mostRepeatedPlays, "play")} in one day") },
        summary.calendar.maxByOrNull { it.value }?.takeIf { it.value >= 3_600_000L }?.let { (day, ms) -> YearLine("${day.dayOfMonth} ${day.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}", "Your fullest day, ${hours(ms)}") },
    )
    if (habits.size >= 2) add(YearCard("Your habits", "", lines = habits, artwork = albums.firstOrNull()?.artwork ?: songs.firstOrNull()?.artwork))
}

@Composable
internal fun YearCardFace(card: YearCard, pictures: Map<String, ImageBitmap>, tone: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(Brush.linearGradient(listOf(lerp(tone, Color.Black, YearCardTokens.topShade), RiffLyricCard.night))).padding(YearCardTokens.pad),
        verticalArrangement = Arrangement.SpaceBetween) {
        RiffText(card.heading, style = RiffText.headline.copy(fontSize = YearCardTokens.heading, lineHeight = YearCardTokens.heading), color = RiffColors.white, maxLines = 1)
        val cover = card.artwork?.let(pictures::get)
        if (!card.ranked && cover != null) Image(cover, null, Modifier.size(if (card.lines.isEmpty()) YearCardTokens.cover else YearCardTokens.coverSmall)
            .clip(RoundedCornerShape(YearCardTokens.corner)), contentScale = ContentScale.Crop)
        if (card.big.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(YearCardTokens.gap)) {
            RiffText(card.big, style = RiffText.headline.copy(fontSize = YearCardTokens.big, lineHeight = YearCardTokens.bigLine), color = RiffColors.white, maxLines = 2)
            if (card.small.isNotEmpty()) RiffText(card.small, style = RiffText.body.copy(fontSize = YearCardTokens.detail, lineHeight = YearCardTokens.line), color = RiffColors.white.copy(alpha = RiffLyricCard.softAlpha), maxLines = 2)
        }
        if (card.lines.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(YearCardTokens.rowGap)) {
            card.lines.forEachIndexed { at, line ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(YearCardTokens.gap)) {
                    line.artwork?.let(pictures::get)?.let { Image(it, null, Modifier.size(YearCardTokens.rowCover).clip(RoundedCornerShape(YearCardTokens.corner)), contentScale = ContentScale.Crop) }
                    Column(Modifier.weight(1f)) {
                        RiffText(if (card.ranked) "${at + 1}. ${line.title}" else line.title, style = RiffText.headline.copy(fontSize = YearCardTokens.row, lineHeight = YearCardTokens.line), color = RiffColors.white, maxLines = 1)
                        RiffText(line.detail, style = RiffText.body.copy(fontSize = YearCardTokens.detail, lineHeight = YearCardTokens.line), color = RiffColors.white.copy(alpha = RiffLyricCard.softAlpha), maxLines = 1)
                    }
                }
            }
        }
        RiffText("Riff", style = RiffText.headline.copy(fontSize = RiffLyricCard.brand), color = RiffColors.white.copy(alpha = RiffLyricCard.softAlpha))
    }
}

private val yearImages = java.util.concurrent.Executors.newSingleThreadExecutor { task -> Thread(task, "RiffYearCards").apply { isDaemon = true } }.asCoroutineDispatcher()
/** A card as a PNG; the scene lives and dies on one thread. */
internal suspend fun renderYearCard(card: YearCard, pictures: Map<String, ImageBitmap>, tone: Color): ByteArray = withContext(yearImages) {
    val scene = ImageComposeScene(YEAR_CARD_WIDTH, YEAR_CARD_HEIGHT, Density(1f), coroutineContext.minusKey(MonotonicFrameClock)) { RiffTheme(true) { YearCardFace(card, pictures, tone, Modifier.fillMaxSize()) } }
    try {
        repeat(3) { yield(); scene.render(System.nanoTime()).close() }
        scene.render(System.nanoTime()).use { image -> checkNotNull(image.encodeToData()).use { it.bytes } }
    } finally { scene.close() }
}

/** The year's pictures one by one, to keep one or all of them. */
@Composable
internal fun YearCardsDialog(summary: EncoreSummary, onDismiss: () -> Unit) {
    val cards = remember(summary) { yearCards(summary) }
    val year = summary.period.start.year
    var at by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope(); val window = LocalDesktopWindow.current; val repository = LocalArtworkRepository.current
    val tone = LocalAccent.current
    val covers = remember { mutableMapOf<String, ImageBitmap>() }
    suspend fun pictures(card: YearCard): Map<String, ImageBitmap> {
        (card.lines.mapNotNull { it.artwork } + listOfNotNull(card.artwork)).distinct().filter { it !in covers && it.isNotBlank() }.forEach { source ->
            try {
                val record = TrackRecord("guest", "art:" + com.musicglass.data.SqliteLibraryRepository.digest(source), "Artwork",
                    artworkKey = source.takeIf { it.matches(Regex("[0-9a-f]{64}")) }, artworkUrl = source.takeIf { repository?.fetches(it) == true })
                repository?.let { obtainDecoded(it, record, YearCardTokens.coverPixels) }?.let { covers[source] = it.second }
            } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) {}
        }
        return covers.toMap()
    }
    val shown by produceState<ImageBitmap?>(null, at) {
        value = null
        value = try { renderYearCard(cards[at], pictures(cards[at]), tone).let { bytes -> org.jetbrains.skia.Image.makeFromEncoded(bytes).use { it.toComposeImageBitmap() } } }
        catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { status = "This picture could not be made."; null }
    }
    fun go(by: Int) { at = (at + by).coerceIn(cards.indices); status = "" }
    fun save(chosen: List<Int>) {
        if (busy) return
        busy = true; status = ""
        scope.launch {
            status = try {
                val target = suspendCancellableCoroutine<File?> { wait -> EventQueue.invokeLater { if (wait.isActive) wait.resume(runCatching { chooseDesktopSaveFile(window, "Save the year's pictures", "riff-$year${if (chosen.size == 1) "-${chosen.first() + 1}" else ""}.png") }.getOrNull()) } }
                if (target == null) "" else {
                    chosen.forEach { index ->
                        val file = if (chosen.size == 1) target else File(target.parentFile, "${target.nameWithoutExtension}-${index + 1}.png")
                        val bytes = renderYearCard(cards[index], pictures(cards[index]), tone)
                        withContext(Dispatchers.IO) { DesktopEncoreExport.writeBytes(freeFile(file), bytes, replace = false) }
                    }
                    if (chosen.size == 1) "Picture saved" else "${chosen.size} pictures saved"
                }
            } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { "The picture could not be saved there." } finally { busy = false }
        }
    }
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true, width = YearCardTokens.dialog, paneTitle = "Your $year in pictures", keyHandler = { event ->
        if (event.type != KeyEventType.KeyDown) false else when (event.key) {
            Key.DirectionRight -> { go(1); true }
            Key.DirectionLeft -> { go(-1); true }
            Key.Escape -> { onDismiss(); true }
            else -> false
        }
    }) {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("year_cards"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    RiffText("Your $year in pictures", style = RiffText.sectionHeading, maxLines = 1)
                    RiffText("${cards[at].heading}, ${at + 1} of ${cards.size}", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                }
                RiffIconButton(RiffIcons.ChevronLeft, "Picture before", enabled = at > 0) { go(-1) }
                RiffIconButton(RiffIcons.ChevronRight, "Next picture", enabled = at < cards.lastIndex) { go(1) }
            }
            Box(Modifier.fillMaxWidth().height(YearCardTokens.preview), contentAlignment = Alignment.Center) {
                shown?.let { Image(it, cards[at].heading, Modifier.fillMaxHeight().clip(RoundedCornerShape(RiffRadius.card)), contentScale = ContentScale.Fit) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffText(if (busy) "Saving\u2026" else status, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1, modifier = Modifier.weight(1f))
                RiffButton("Save this one", { save(listOf(at)) }, enabled = !busy, emphasis = ButtonEmphasis.Quiet)
                RiffButton("Save all", { save(cards.indices.toList()) }, enabled = !busy, emphasis = ButtonEmphasis.Quiet)
                RiffButton("Close", onDismiss, emphasis = ButtonEmphasis.Primary)
            }
        }
    }
}
