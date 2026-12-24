package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STATION_TYPING_MS = 350L

/** What the station list shows now. [failed] is said in words; stations that came before it stay. */
private data class StationShelf(val query: StationQuery, val rows: List<WorldStation> = emptyList(), val loading: Boolean = true, val failed: Boolean = false, val more: Boolean = false)

/** Feature 57: radio stations of the world by country, kind of music and name. A station plays like any live station. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorldRadioDialog(radio: WorldRadio, dispatch: HostCommandSink, homeCountry: String = Locale.getDefault().country, onDismiss: () -> Unit) {
    var country by remember { mutableStateOf(homeCountry.uppercase().takeIf { it.matches(Regex("[A-Z]{2}")) }.orEmpty()) }
    var genre by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf("") }
    var choosing by remember { mutableStateOf(false) }
    var again by remember { mutableIntStateOf(0) }
    val query = StationQuery(country, genre, typed.trim())
    var shelf by remember { mutableStateOf(StationShelf(query)) }
    val countries by produceState<List<ChartCountryOption>>(emptyList(), again) {
        if (value.isEmpty()) value = try { radio.countries() } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { emptyList() }
    }
    val scope = rememberCoroutineScope()
    suspend fun load(asked: StationQuery, before: List<WorldStation>) {
        shelf = StationShelf(asked, before, loading = true)
        shelf = try {
            val found = radio.stations(asked, before.size)
            StationShelf(asked, (before + found).distinctBy { it.id }, loading = false, more = found.isNotEmpty())
        } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { StationShelf(asked, before, loading = false, failed = true) }
    }
    LaunchedEffect(query, again) {
        if (query.name.isNotEmpty()) delay(STATION_TYPING_MS)
        load(query, emptyList())
    }
    val nowPlaying = collectHostSlice<String?>(null) { it.currentTrack.id.takeIf { id -> stationKeyId(id) != null } }
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true, width = CommandBoxTokens.width, paneTitle = "Radio stations of the world") {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("world_radio"), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RiffText(if (choosing) "Choose a country" else "Radio stations of the world", style = RiffText.sectionHeading, maxLines = 1, modifier = Modifier.weight(1f))
                if (choosing) RiffButton("Back", { choosing = false }, emphasis = ButtonEmphasis.Quiet)
            }
            if (choosing) CountryChoice(countries, country) { country = it; choosing = false }
            else {
                StationField(typed, "Find a station by name") { typed = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffChip(countries.firstOrNull { it.code == country }?.name ?: country.takeIf(String::isNotEmpty)?.let { Locale.of("", it).getDisplayCountry(Locale.ENGLISH) } ?: "Every country",
                        true, { choosing = true }, modifier = Modifier.testTag("world_country"))
                    STATION_GENRES.forEach { name -> RiffChip(name, genre == name, { genre = if (genre == name) "" else name }) }
                }
                RiffLazyColumn(Modifier.fillMaxWidth().height(WorldRadioTokens.listHeight).testTag("world_stations"), state = rememberRiffLazyListState()) {
                    items(shelf.rows.size, key = { shelf.rows[it].id }) { at ->
                        val station = shelf.rows[at]
                        StationRow(station, station.song().id == nowPlaying) { dispatch(DesktopCommand.PlayTrack(station.song())) }
                    }
                    item(key = "end") {
                        Box(Modifier.fillMaxWidth().padding(vertical = RiffSpace.item)) {
                            when {
                                shelf.loading -> if (shelf.rows.isEmpty()) CollectionLoadingRows(rows = 6) else RiffText("Looking for more\u2026", style = RiffText.subtitle, color = RiffColors.muted)
                                shelf.failed -> Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                                    RiffText("The station list did not answer.", style = RiffText.body, color = RiffColors.muted)
                                    RiffButton("Try again", { if (shelf.rows.isEmpty()) again++ else scope.launch { load(shelf.query, shelf.rows) } }, emphasis = ButtonEmphasis.Quiet)
                                }
                                shelf.rows.isEmpty() -> RiffText("No stations found here.", style = RiffText.body, color = RiffColors.muted, modifier = Modifier.testTag("world_none"))
                                shelf.more -> RiffButton("More stations", { scope.launch { load(shelf.query, shelf.rows) } }, emphasis = ButtonEmphasis.Quiet)
                                else -> {}
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RiffText("The list comes from radio-browser.info. Stations come and go.", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1, modifier = Modifier.weight(1f))
                RiffButton("Close", onDismiss, emphasis = ButtonEmphasis.Primary)
            }
        }
    }
}

@Composable
private fun StationRow(station: WorldStation, playing: Boolean, onPlay: () -> Unit) {
    val shape = RoundedCornerShape(RiffRadius.artwork)
    Row(Modifier.fillMaxWidth().height(WorldRadioTokens.rowHeight).riffClickable(focusShape = shape, role = Role.Button, label = "Play ${station.name}", onClick = onPlay)
        .padding(horizontal = RiffSpace.item).testTag("world_station"), horizontalArrangement = Arrangement.spacedBy(RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
        RiffIcon(RiffIcons.RadioWaves, tint = if (playing) LocalAccent.current else RiffColors.muted, modifier = Modifier.size(RiffSpace.icon))
        Column(Modifier.weight(1f)) {
            RiffText(station.name, style = RiffText.rowTitle, color = if (playing) LocalAccent.current else RiffColors.white, maxLines = 1)
            if (station.line.isNotEmpty()) RiffText(station.line, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        }
    }
}

@Composable
private fun CountryChoice(countries: List<ChartCountryOption>, chosen: String, onChoose: (String) -> Unit) {
    var filter by remember { mutableStateOf("") }
    val shown = remember(countries, filter) {
        (listOf(ChartCountryOption("", "Every country")) + countries.sortedBy { it.name.lowercase() }).filter { it.name.contains(filter.trim(), ignoreCase = true) }
    }
    StationField(filter, "Find a country") { filter = it }
    RiffLazyColumn(Modifier.fillMaxWidth().height(WorldRadioTokens.listHeight).testTag("world_countries"), state = rememberRiffLazyListState()) {
        items(shown.size, key = { shown[it].code.ifEmpty { "all" } }) { at ->
            val option = shown[at]
            Row(Modifier.fillMaxWidth().height(CommandBoxTokens.rowHeight).riffClickable(focusShape = RoundedCornerShape(RiffRadius.artwork), role = Role.Button, label = option.name) { onChoose(option.code) }
                .padding(horizontal = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                RiffText(option.name, style = RiffText.body, color = if (option.code == chosen) LocalAccent.current else RiffColors.white, maxLines = 1)
            }
        }
        if (countries.isEmpty()) item(key = "none") { RiffText("The list of countries is on its way.", style = RiffText.subtitle, color = RiffColors.muted) }
    }
}

@Composable
private fun StationField(value: String, hint: String, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffDesktop.controlRadius)).padding(RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) RiffText(hint, style = RiffText.body, color = RiffColors.muted)
        BasicTextField(value, { onChange(it.filter { c -> !c.isISOControl() }.take(80)) }, singleLine = true, textStyle = RiffText.body.copy(color = RiffColors.white),
            cursorBrush = SolidColor(LocalAccent.current), modifier = Modifier.fillMaxWidth().riffTypingField().semantics { contentDescription = hint })
    }
}
