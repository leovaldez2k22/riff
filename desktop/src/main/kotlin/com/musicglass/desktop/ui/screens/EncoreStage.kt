package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.musicglass.data.encore.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 0.50.0 Phase 8 (T7.4): loads the retained Encore summary and shows the interactive heap page. The weekly goal is
 * Encore's own setting and lives with this page's visit; the genre lookup's progress is the owner's Privacy setting
 * reported back, never changed from here.
 */
@Composable internal fun EncoreStage(
    state: EncoreScreenState,
    source: EncoreDataSource,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    onOpenCloseup: ((EncoreCloseupRequest?) -> Unit)? = null,
    externalCloseupOpen: Boolean = false,
) {
    val today=LocalDate.now()
    val first=EncorePeriod.firstDayOfWeek()
    var range by remember { mutableStateOf(EncoreRange.Week) }
    var anchor by remember { mutableStateOf(today) }
    var historyStart by remember { mutableStateOf<LocalDate?>(null) }
    var summary by remember { mutableStateOf<EncoreSummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Read again when Encore's own numbers change, so a song played now leaves the row.
    val loved by produceState(emptyList<EncoreItem>(), source, summary?.plays, state.initialized) {
        value = try { source.encoreForgotten() } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (_: Exception) { emptyList() }
    }
    var openDay by remember { mutableStateOf<LocalDate?>(null) }
    var yearOpen by remember { mutableStateOf(false) }
    val period=remember(range,anchor,historyStart){EncorePeriod.containing(range,anchor,first,historyStart)}
    LaunchedEffect(source,period,state.initialized,state.historyPrivacy){
        summary=null;error=null
        try{source.observeEncore(period).collect{value->summary=value;historyStart=value?.historyStart}}
        catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
        catch(failure:Exception){error="Encore could not read history: ${failure.message?.take(150)}"}
    }
    val window=LocalDesktopWindow.current
    val scope=rememberCoroutineScope()
    val genreState by source.genreLookupState.collectAsState()
    val genreProgress=when(val status=genreState){
        GenreLookupState.Idle->"Genres will be checked in the background."
        GenreLookupState.Off->"No eligible artists to look up."
        GenreLookupState.WaitingForUnmetered->"Genre lookup waits for an unmetered connection."
        is GenreLookupState.Updating->"MusicBrainz: ${status.checked} of ${status.total} checked."
        is GenreLookupState.Ready->"Cached MusicBrainz genres · ${status.tagged} tagged, ${status.ambiguous} ambiguous."
        is GenreLookupState.Failed->status.message
    }
    if(error!=null)RiffText(error!!,color=RiffColors.muted,modifier=modifier)
    val prior=period.previous()?.takeIf{historyStart?.let{start->it.end.isAfter(start)}==true}
    val openItem: (EncoreItem) -> Unit = { item ->
        when (item.kind) {
            EncoreKind.SONG -> scope.launch { source.encoreTrack(item.key)?.let { dispatch(DesktopCommand.PlayTrack(it)) } }
            EncoreKind.ARTIST -> dispatch(
                if (item.key.startsWith("id:")) DesktopCommand.BrowseProvider(item.key.removePrefix("id:"))
                else DesktopCommand.OpenArtistDetail("artist:${item.title}"),
            )
            EncoreKind.ALBUM -> dispatch(DesktopCommand.OpenAlbumDetail(encoreAlbumId(item)))
            else -> Unit
        }
    }
    val catalog = LocalDesktopCatalog.current
    val playItem: (EncoreItem) -> Unit = { item ->
        val online = if (item.kind == EncoreKind.ALBUM) encoreAlbumId(item).takeIf { it.startsWith("MPRE") }
            else item.key.removePrefix("id:").takeIf { item.kind == EncoreKind.ARTIST && it.startsWith("UC") }
        val onThisPc = catalog.albums.firstOrNull { item.kind == EncoreKind.ALBUM && it.id == encoreAlbumId(item) }?.tracks.orEmpty()
        when {
            online != null -> dispatch(DesktopCommand.PlayOnline(online, item.title))
            onThisPc.isNotEmpty() -> dispatch(DesktopCommand.PlayCollection(onThisPc))
            else -> openItem(item)
        }
    }
    val showItem: (EncoreItem) -> Unit = { item ->
        if (item.kind == EncoreKind.SONG) scope.launch { source.encoreTrack(item.key)?.let { dispatch(DesktopCommand.OpenSongAlbum(it)) } } else openItem(item)
    }
    EncoreRedesignPage(
        summary = summary,
        range = range,
        onRange = { range = it; anchor = today },
        periodLabel = encorePeriodWords(period, today),
        onPrevious = prior?.let { { anchor = it.start; range = it.range } },
        onNext = period.next(today)?.let { next -> { anchor = next.start; range = next.range } },
        onExportCsv = {
            val value = summary
            if (value != null) javax.swing.SwingUtilities.invokeLater {
                chooseDesktopSaveFile(window, "Save Encore CSV", "riff-encore-${value.period.start}.csv")?.let { file ->
                    scope.launch {
                        val saved = try {
                            val target = freeFile(file)
                            withContext(Dispatchers.IO) { DesktopEncoreExport.write(target, value, "csv", false) }
                            "Saved ${target.name}"
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (failure: Exception) {
                            "The CSV could not be saved: ${failure.message?.take(120) ?: "unknown error"}"
                        }
                        dispatch(DesktopCommand.OsCapabilityNotice(saved))
                    }
                }
            }
        },
        onOpenHome = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home)) },
        onOpenItem = openItem,
        onPlayItem = playItem,
        onShowItem = showItem,
        onOpenHistory = { dispatch(DesktopCommand.OpenHistory()) },
        onPlayTopSongs = { items ->
            scope.launch {
                val tracks = items.mapNotNull { source.encoreTrack(it.key) }
                if (tracks.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(tracks))
            }
        },
        onSaveTopPlaylist = { items ->
            scope.launch {
                val tracks = items.mapNotNull { source.encoreTrack(it.key) }
                if (tracks.isNotEmpty()) dispatch(DesktopCommand.CreatePlaylistFromTracks("Encore top ${tracks.size}", tracks))
            }
        },
        goalHours = state.goalHours,
        onGoalHours = { dispatch(DesktopCommand.SetEncoreGoal(it)) },
        loved = loved,
        onOpenDay = { openDay = it },
        onYearCards = summary?.takeIf { yearReady(it, today) }?.let { { yearOpen = true } },
        genresOn = state.historyPrivacy.genreLookup,
        genreProgress = genreProgress,
        modifier = modifier,
        onOpenCloseup = onOpenCloseup,
        externalCloseupOpen = externalCloseupOpen,
    )
    summary?.takeIf { yearOpen && yearReady(it, today) }?.let { year -> YearCardsDialog(year) { yearOpen = false } }
    openDay?.let { day -> EncoreDayDialog(day, source, dispatch) { openDay = null } }
}

/** The album's page: its YouTube Music id, which Encore keeps as the key of an album played from there, or its place in the library. */
internal fun encoreAlbumId(item: EncoreItem): String = item.key.takeIf { it.startsWith("MPRE") } ?: "album:${item.title}:${item.subtitle}"
