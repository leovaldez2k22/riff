package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.musicglass.data.encore.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** R4.18: loads the retained Encore summary and shows the calm page. */
@Composable internal fun EncoreStage(state:EncoreScreenState,source:EncoreDataSource,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val today=LocalDate.now()
    val first=EncorePeriod.firstDayOfWeek()
    var range by remember { mutableStateOf(EncoreRange.Week) }
    var anchor by remember { mutableStateOf(today) }
    var historyStart by remember { mutableStateOf<LocalDate?>(null) }
    var summary by remember { mutableStateOf<EncoreSummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val period=remember(range,anchor,historyStart){EncorePeriod.containing(range,anchor,first,historyStart)}
    LaunchedEffect(source,period,state.initialized,state.historyPrivacy){
        summary=null;error=null
        try{source.observeEncore(period).collect{value->summary=value;historyStart=value?.historyStart}}
        catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
        catch(failure:Exception){error="Encore could not read history: ${failure.message?.take(150)}"}
    }
    val window=LocalDesktopWindow.current
    val scope=rememberCoroutineScope()
    if(error!=null)RiffText(error!!,color=RiffColors.muted,modifier=modifier)
    val prior=period.previous()?.takeIf{historyStart?.let{start->it.end.isAfter(start)}==true}
    EncorePage(summary=summary,range=range,onRange={range=it;anchor=today},
        periodLabel=encorePeriodWords(period,today),
        onPrevious=prior?.let{{anchor=it.start;range=it.range}},
        onNext=period.next(today)?.let{next->{anchor=next.start;range=next.range}},
        onExportCsv={
            val value=summary
            if(value!=null)javax.swing.SwingUtilities.invokeLater{
                chooseDesktopSaveFile(window,"Save Encore CSV","riff-encore-${value.period.start}.csv")?.let{file->
                    scope.launch{try{withContext(Dispatchers.IO){DesktopEncoreExport.write(file,value,"csv",false)}}catch(_:Exception){}}
                }
            }
        },modifier=modifier,
        onOpenHome={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home))},
        // Encore markup, change 4: a song plays, an artist or album opens.
        onOpenItem={item->when(item.kind){
            EncoreKind.SONG->scope.launch{source.encoreTrack(item.key)?.let{dispatch(DesktopCommand.PlayTrack(it))}}
            EncoreKind.ARTIST->dispatch(if(item.key.startsWith("id:"))DesktopCommand.BrowseProvider(item.key.removePrefix("id:"))
                else DesktopCommand.OpenArtistDetail("artist:${item.title}"))
            EncoreKind.ALBUM->dispatch(DesktopCommand.OpenAlbumDetail("album:${item.title}:${item.subtitle}"))
            else->Unit
        }})
}
