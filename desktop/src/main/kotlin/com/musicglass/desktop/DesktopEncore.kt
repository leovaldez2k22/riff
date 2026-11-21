package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.musicglass.data.encore.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Desktop containers around the actual Android Encore rules, tokens, chart geometry and motion. */
@Composable internal fun DesktopEncoreStage(state:EncoreScreenState,host:EncoreDataSource,dispatch:HostCommandSink,modifier:Modifier=Modifier){
    var selectingHistory by remember{mutableStateOf(false)}
    if(selectingHistory){SelectionHistoryStage(host,dispatch){selectingHistory=false};return}
    val dialogOwner=LocalDesktopWindow.current
    val genreState by host.genreLookupState.collectAsState()
    var selectedGenre by remember{mutableStateOf<String?>(null)}
    val today=LocalDate.now();val first=EncorePeriod.firstDayOfWeek()
    var range by remember{mutableStateOf(EncoreRange.Week)}
    var anchor by remember{mutableStateOf(today)}
    var historyStart by remember{mutableStateOf<LocalDate?>(null)}
    val period=remember(range,anchor,historyStart){EncorePeriod.containing(range,anchor,first,historyStart)}
    var summary by remember(period){mutableStateOf<com.musicglass.data.encore.EncoreSummary?>(null)}
    var error by remember(period){mutableStateOf<String?>(null)}
    var story by remember{mutableStateOf<com.musicglass.data.encore.EncoreSummary?>(null)}
    var sort by remember{mutableStateOf(EncoreSort.Minutes)}
    var kind by remember{mutableStateOf(EncoreKind.SONG)}
    LaunchedEffect(state.historyPrivacy.genreLookup){if(!state.historyPrivacy.genreLookup&&kind=="genre"){kind="song";selectedGenre=null}}
    var requestedDetail by remember{mutableStateOf<Pair<String,String>?>(null)}
    var detail by remember{mutableStateOf<EncoreHistory?>(null)}
    var detailError by remember{mutableStateOf<String?>(null)}
    LaunchedEffect(requestedDetail){
        detail=null;detailError=null
        requestedDetail?.let{(type,key)->try{detail=host.encoreHistory(type,key);if(detail==null)detailError="No retained listening history for this item."}
            catch(cancel:CancellationException){throw cancel}catch(failure:Exception){detailError="Could not read item history: ${failure.message?.take(120)}"}}
    }
    var expanded by remember(period,kind,sort){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var exportStatus by remember{mutableStateOf<String?>(null)}
    var pendingExport by remember{mutableStateOf<Triple<java.io.File,String,com.musicglass.data.encore.EncoreSummary>?>(null)}
    fun save(file:java.io.File,format:String,value:com.musicglass.data.encore.EncoreSummary,replace:Boolean=false){scope.launch{
        try{withContext(Dispatchers.IO){DesktopEncoreExport.write(file,value,format,replace)};exportStatus="Saved ${file.name}"}
        catch(cancel:CancellationException){throw cancel}
        catch(failure:Exception){exportStatus="Export failed: ${failure.message?.take(150)}"}
    }}
    fun chooseExport(format:String,value:com.musicglass.data.encore.EncoreSummary){
        javax.swing.SwingUtilities.invokeLater{
            chooseDesktopSaveFile(dialogOwner,"Export Encore locally","riff-encore-${value.period.range.name.lowercase()}-${value.period.start}.$format")?.let{file->
                if(file.exists())pendingExport=Triple(file,format,value)else save(file,format,value)
            }
        }
    }
    LaunchedEffect(host,period,state.initialized,state.historyPrivacy){
        try{host.observeEncore(period).collect{value->summary=value;historyStart=value?.historyStart}}
        catch(cancel:CancellationException){throw cancel}
        catch(failure:Exception){error="Encore could not read history: ${failure.message?.take(150)}"}
    }
    fun open(value:EncorePeriod){range=value.range;anchor=value.start}
    requestedDetail?.let{androidx.compose.ui.window.Popup(alignment=Alignment.Center,onDismissRequest={requestedDetail=null},properties=androidx.compose.ui.window.PopupProperties(focusable=true)){
        RiffLazyColumn(Modifier.widthIn(max=RiffDesktop.historyWidth).heightIn(max=RiffDesktop.historyHeight).clip(RoundedCornerShape(RiffDesktop.panelRadius)).background(RiffColors.ink).padding(RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffDesktop.rowInset)){
            item{RiffButton("Close history",{requestedDetail=null})}
            val value=detail
            if(value==null)item{RiffText(detailError?:"Reading your history…", style=RiffText.body, color=RiffColors.muted)}
            else{
                item{RiffText(value.title, style=RiffText.headline, color=White);RiffText("Since ${value.firstDay} · ${counted(value.plays, "play")} · ${encoreTime(value.listenedMs)}", style=RiffText.body, color=RiffColors.muted);value.rankThisYear?.let{RiffText("Rank $it this year", style=RiffText.body, color=RiffColors.pink)}}
                item{DesktopEncoreBars(value.bars, EncorePeriod(EncoreRange.All,value.firstDay,today.plusDays(1))){next->requestedDetail=null;open(next)}}
            }
        }
    }}
    story?.let{shown->DesktopEncoreStories(shown, {story=null}){next->
        range=next.range;anchor=next.start
        scope.launch{host.observeEncore(next).filterNotNull().first().let{story=it;dispatch(DesktopCommand.MarkEncoreStorySeen(it.period))}}
    }}
    val artistPhotos=rememberEncoreArtistPhotos(summary,host)
    // Live audit (21 November 2026): the list ends clear of the player bar, like every other page; its last row of cards
    // sat under the bar and could not be scrolled into view.
    RiffLazyColumn(modifier.fillMaxSize().padding(horizontal=RiffDesktop.screenHorizontalInset,vertical=RiffDesktop.screenVerticalInset),contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),verticalArrangement=Arrangement.spacedBy(RiffDesktop.largeArtworkRadius)){
        if(host.selectionHistoryAvailable)item{RiffButton("Listening history",{selectingHistory=true})}
        item{RiffText("Encore", style=RiffText.largeTitle, color=RiffColors.white);RiffText("Your listening, kept on this computer", style=RiffText.body, color=RiffColors.muted)}
        item{RiffTabs(listOf("Day","Week","Month","Year","All time"),range.ordinal,{range=EncoreRange.entries[it];anchor=today},"encore-range")}
        item{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            val prior=period.previous()?.takeIf{historyStart?.let{start->it.end.isAfter(start)}==true}
            if(prior!=null)RiffButton("‹ Previous",{open(prior)})else Spacer(Modifier.width(RiffDesktop.encoreArtwork))
            RiffText(if(range==EncoreRange.All)"All time"else "${period.start} — ${period.end.minusDays(1)}", style=RiffText.body, color=RiffColors.white)
            val next=period.next(today)
            if(next!=null)RiffButton("Next ›",{open(next)})else Spacer(Modifier.width(RiffDesktop.encoreArtwork))
        }}
        if(error!=null)item{RiffText(error!!, style=RiffText.body, color=RiffColors.muted)}
        val current=summary
        if(current==null&&error==null)item{RiffText("Reading listening history…", style=RiffText.body, color=RiffColors.muted)}
        if(current!=null){
            if(current.empty)item{RiffText(if(!state.historyPrivacy.saveHistory)"Listening history is off in Privacy and data."else"Play music to build your Encore. Episodes are not included.", style=RiffText.body, color=RiffColors.muted)}
            else{
                item{Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
                    RiffText(encoreTime(current.listenedMs), style=RiffText.headline.copy(fontSize=RiffEncore.headline), color=RiffColors.white)
                    RiffText("${counted(current.plays, "play")} · ${counted(current.songs, "song")} · ${counted(current.artists, "artist")} · ${counted(current.albums, "album")}", style=RiffText.body, color=RiffColors.muted, maxLines=3)
                    current.previousListenedMs?.let{before->RiffText("${if(current.listenedMs>=before)"▲"else"▼"} ${encoreTime(kotlin.math.abs(current.listenedMs-before))} against the previous period", style=RiffText.body, color=RiffColors.muted, maxLines=3)}
                    current.historyStart?.let{RiffText("History available since $it. Artist credits each receive the full heard time.", style=RiffText.subtitle, color=RiffColors.muted)}
                }}
                item{Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
                    RiffButton(if("${current.period.range}:${current.period.start}" in state.encoreSeen)"Watch Encore again"else"● Watch your Encore",{story=current;dispatch(DesktopCommand.MarkEncoreStorySeen(current.period))})
                    RiffButton("Export CSV",{chooseExport("csv",current)})
                    RiffButton("Export JSON",{chooseExport("json",current)})
                }}
                pendingExport?.let{pending->item{Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
                    RiffText("Replace ${pending.first.name}?", style=RiffText.body, color=RiffColors.white)
                    Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
                        RiffButton("Replace",{pendingExport=null;save(pending.first,pending.second,pending.third,true)})
                        RiffButton("Cancel",{pendingExport=null})
                    }
                }}}
                exportStatus?.let{message->item{RiffText(message, style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)}}
                item{DesktopEncoreBars(current.bars, period, ::open)}
                item{BoxWithConstraints(Modifier.fillMaxWidth()){
                    if(maxWidth>=RiffDesktop.encorePanelWidth)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)){
                        Box(Modifier.width(RiffDesktop.chartHeight)){DesktopEncoreClock(current.hours)}
                        Column(Modifier.weight(1f)){current.weekHours?.let{DesktopEncoreWeekHeat(it, first)}}
                    }else Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.panelRadius)){
                        DesktopEncoreClock(current.hours);current.weekHours?.let{DesktopEncoreWeekHeat(it, first)}
                    }
                }}
                if(current.calendar.isNotEmpty())item{
                    RiffText("Listening calendar", style=RiffText.settingsRow, color=RiffColors.white)
                    DesktopEncoreCalendar(current.calendar,::open)
                }
                val genreItems=current.top("genre",sort)
                val kinds=if(state.historyPrivacy.genreLookup&&genreItems.isNotEmpty())listOf("song","album","artist","genre")else listOf("song","album","artist")
                item{RiffTabs(if(kinds.size==4)listOf("Songs","Albums","Artists","Genres")else listOf("Songs","Albums","Artists"),kinds.indexOf(kind).coerceAtLeast(0),{kind=kinds[it]},"encore-top-kind")}
                if(state.historyPrivacy.genreLookup)item{RiffText(when(val status=genreState){GenreLookupState.Idle->"Genres will be checked in the background";GenreLookupState.Off->"No eligible artists to look up";GenreLookupState.WaitingForUnmetered->"Genre lookup waits for an unmetered connection";is GenreLookupState.Updating->"MusicBrainz: ${status.checked} checked";is GenreLookupState.Ready->"Cached MusicBrainz genres · ambiguous names stay unassigned";is GenreLookupState.Failed->status.message}, style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)}
                if(kind=="genre"&&genreItems.isNotEmpty())item{DesktopEncoreGenreChart(genreItems){selectedGenre=it}}
                if(kind=="genre"&&selectedGenre!=null)item{
                    var facts by remember(current){mutableStateOf<Map<String,List<String>>?>(null)}
                    LaunchedEffect(current){facts=host.encoreGenreFacts(current.top("artist").map{it.title})}
                    RiffText("Artists in $selectedGenre", style=RiffText.settingsRow, color=White)
                    if(facts==null)RiffText("Reading cached artist facts…", style=RiffText.body, color=RiffColors.muted)
                    else current.top("artist").filter{selectedGenre in facts?.get(it.title).orEmpty()}.forEach{RiffText(it.title, style=RiffText.body, color=RiffColors.muted)}
                }
                item{Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
                    RiffChip("Minutes",sort==EncoreSort.Minutes,{sort=EncoreSort.Minutes})
                    RiffChip("Plays",sort==EncoreSort.Plays,{sort=EncoreSort.Plays})
                }}
                items((if(kind==EncoreKind.ARTIST)current.top(kind,sort).withArtistPhotos(artistPhotos,current.top(EncoreKind.SONG,sort))else current.top(kind,sort)).take(if(expanded)100 else 5),key={it.key}){item->
                    Row(Modifier.fillMaxWidth().padding(vertical=RiffDesktop.compactGap),horizontalArrangement=Arrangement.spacedBy(RiffDesktop.compactInset),verticalAlignment=Alignment.CenterVertically){
                        RiffText("${current.top(kind,sort).indexOf(item)+1}", style=RiffText.body, color=RiffColors.muted)
                        item.artwork?.let{url->Box(Modifier.size(RiffSpace.listArtwork).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(encoreArtworkSong(item,url)))}
                        Column(Modifier.weight(1f)){
                            RiffText(item.title, style=RiffText.body, color=RiffColors.white)
                            RiffText("${item.subtitle} · ${counted(item.plays, "play")} · ${encoreTime(item.listenedMs)}", style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)
                            if(current.previousListenedMs!=null)RiffText(if(!item.wasRanked)"New in this comparison"else when{(item.movement?:0)>0->"▲ ${item.movement}";(item.movement?:0)<0->"▼ ${-(item.movement?:0)}";else->"Same rank"}, style=RiffText.subtitle, color=RiffColors.muted)
                        }
                        Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)){
                            if(kind==EncoreKind.SONG)RiffButton("Play",{scope.launch{val track=host.encoreTrack(item.key);if(track!=null)dispatch(DesktopCommand.PlayTrack(track))else exportStatus="This track is no longer in the library."}})
                            if(kind!="genre")RiffButton("Your history",{requestedDetail=kind to item.key})
                        }
                    }
                }
                if(!expanded&&current.top(kind,sort).size>5)item{RiffButton("See all",{expanded=true})}
                item{Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
                    RiffText("Listening habits", style=RiffText.settingsRow, color=RiffColors.white)
                    RiffText("${current.habits.streakDays} day streak · at least 10 minutes a day", style=RiffText.body, color=RiffColors.muted)
                    RiffText("Longest retained session: ${counted(current.habits.longestSessionPlays, "play")} · ${encoreTime(current.habits.longestSessionMs)}", style=RiffText.body, color=RiffColors.muted, maxLines=3)
                    current.habits.discovery?.let{RiffText("New artists: ${(it*100).toInt()}% of credited artist time", style=RiffText.body, color=RiffColors.muted)}
                    current.habits.completion?.let{RiffText("Finished ${(it*100).toInt()}% of recorded endings", style=RiffText.body, color=RiffColors.muted)}
                    current.habits.mostRepeatedTitle?.let{RiffText("Most repeated: $it · ${counted(current.habits.mostRepeatedPlays, "play")} in one day", style=RiffText.body, color=RiffColors.muted)}
                    current.personality?.let{RiffText(when(it){EncorePersonality.NightOwl->"Night owl · over 40% between 22:00 and 04:00";EncorePersonality.EarlyBird->"Early bird · over 30% between 05:00 and 09:00";EncorePersonality.Loyal->"Loyal · top artist over 25% of listening";EncorePersonality.Explorer->"Explorer · over 30% new artists"}, style=RiffText.body, color=RiffColors.pink)}
                    if(current.milestones.isNotEmpty())RiffText("Milestones: "+current.milestones.joinToString{it.name}, style=RiffText.body, color=RiffColors.pink)
                    RiffText("Session detail follows history retention. Completion and remote playback-source statistics appear only when genuinely recorded.", style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)
                }}
            }
        }
    }
}

internal fun encoreTime(ms:Long):String=when{ms>=3600000->"${ms/3600000} h ${(ms/60000)%60} m";ms>=60000->"${ms/60000} m ${(ms/1000)%60} s";else->"${ms/1000} s"}
private fun barWords(bar:EncoreBar)="${bar.start}${bar.hour?.let{" · %02d:00".format(it)}.orEmpty()} · ${encoreTime(bar.listenedMs)}"
@Composable private fun encoreGrowth(key:Any):Float{
    val motion=LocalMotionPolicy.current;val value=remember(key){Animatable(if(motion.reduced)1f else 0f)}
    LaunchedEffect(key,motion.reduced){if(motion.reduced)value.snapTo(1f)else value.animateTo(1f,GlassMotion.timed(GlassMotion.ambientMs,motion))}
    return value.value
}
@Composable private fun DesktopEncoreBars(bars:List<EncoreBar>, period:EncorePeriod, onOpen:(EncorePeriod)->Unit){
    if(bars.isEmpty())return
    var selected by remember(period){mutableStateOf<Int?>(null)}
    val growth=encoreGrowth(period);val max=bars.maxOf{it.listenedMs}.coerceAtLeast(1).toFloat()
    val shown=selected?.let{bars.getOrNull(it)}?:bars.maxByOrNull{it.listenedMs}
    Column{
        RiffText(shown?.let(::barWords).orEmpty(), style=RiffText.subtitle, color=RiffColors.muted)
        Box(Modifier.fillMaxWidth().height(RiffEncore.chart).pointerInput(bars){detectHorizontalDragGestures(onDragStart={selected=(it.x/size.width*bars.size).toInt().coerceIn(0,bars.lastIndex)}){change,_->selected=(change.position.x/size.width*bars.size).toInt().coerceIn(0,bars.lastIndex)}}){
            Canvas(Modifier.fillMaxSize()){
                val slot=size.width/bars.size;val gap=minOf(RiffEncore.barGap.toPx(),slot*.5f)
                bars.forEachIndexed{i,bar->
                    val width=(slot-gap).coerceAtLeast(.5f);val corner=CornerRadius(minOf(RiffEncore.barCorner.toPx(),width/2))
                    drawRoundRect(RiffColors.white.copy(alpha=RiffOpacity.border),Offset(i*slot+gap/2,0f),Size(width,size.height),corner)
                    val height=(bar.listenedMs/max*size.height*growth).coerceAtLeast(if(bar.listenedMs>0)2f else 0f)
                    if(height>0)drawRoundRect(if(bar==shown)RiffColors.pink else RiffColors.white.copy(alpha=RiffOpacity.highlight),Offset(i*slot+gap/2,size.height-height),Size(width,height),corner)
                }
            }
            Row(Modifier.fillMaxSize()){bars.forEachIndexed{i,bar->Box(Modifier.weight(1f).fillMaxHeight().semantics{contentDescription=barWords(bar);stateDescription=if(i==selected)"Selected"else""}.riffClickable(role=Role.Button){selected=i;bar.opens?.let(onOpen)})}}
        }
    }
}
@Composable internal fun DesktopEncoreClock(hours:LongArray){
    var selected by remember{mutableStateOf<Int?>(null)};val top=hours.maxOrNull()?.coerceAtLeast(1)?.toFloat()?:1f
    val shown=selected?:hours.withIndex().filter{it.value>0}.maxByOrNull{it.value}?.index
    val growth=encoreGrowth(Unit)
    Column(horizontalAlignment=Alignment.CenterHorizontally){
        Box(Modifier.size(RiffEncore.clock),contentAlignment=Alignment.Center){
            Canvas(Modifier.fillMaxSize().pointerInput(hours.toList()){detectTapGestures{point->val angle=(kotlin.math.atan2(point.y-size.height/2,point.x-size.width/2)+Math.PI/2+2*Math.PI)%(2*Math.PI);selected=(angle/(2*Math.PI)*24).toInt().coerceIn(0,23)}}){
                val outer=size.minDimension/2;val inner=outer*RiffEncore.clockHole
                for(hour in 0..23){
                    val length=(outer-inner)*(hours[hour]/top)*growth
                    val base=inner+(outer-inner)/2
                    drawArc(RiffColors.white.copy(alpha=RiffOpacity.border),hour*15f-89.2f,13.4f,false,Offset(center.x-base,center.y-base),Size(base*2,base*2),style=Stroke(outer-inner))
                    if(length>0){val r=inner+length/2;drawArc(if(hour==shown)RiffColors.pink else RiffColors.white.copy(alpha=RiffOpacity.highlight),hour*15f-89.2f,13.4f,false,Offset(center.x-r,center.y-r),Size(r*2,r*2),style=Stroke(length))}
                }
                for(mark in listOf(0,6,12,18)){
                    val angle=mark/24.0*2*Math.PI-Math.PI/2
                    drawCircle(RiffColors.muted,2f,Offset(center.x+(inner*.82f*kotlin.math.cos(angle)).toFloat(),center.y+(inner*.82f*kotlin.math.sin(angle)).toFloat()))
                }
            }
            if(shown!=null)Column(horizontalAlignment=Alignment.CenterHorizontally){RiffText("%02d:00".format(shown), style=RiffText.settingsRow, color=RiffColors.white);RiffText(encoreTime(hours[shown]), style=RiffText.subtitle, color=RiffColors.muted)}
        }
        Row(Modifier.riffHorizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)){
            hours.forEachIndexed{hour,heard->Box(Modifier.semantics{contentDescription="Hour $hour · ${encoreTime(heard)}"}.riffClickable{selected=hour}.padding(RiffDesktop.microInset)){RiffText("$hour", style=RiffText.subtitle, color=RiffColors.muted)}}
        }
    }
}
@Composable private fun DesktopEncoreWeekHeat(rows:List<LongArray>, first:DayOfWeek){
    val top=rows.maxOf{it.maxOrNull()?:0}.coerceAtLeast(1).toFloat();var chosen by remember{mutableStateOf<Pair<Int,Int>?>(null)}
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)){
        RiffText("Peak hours", style=RiffText.settingsRow, color=RiffColors.white)
        rows.forEachIndexed{r,hours->Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.width(RiffDesktop.compactArtwork)){RiffText(first.plus(r.toLong()).getDisplayName(java.time.format.TextStyle.SHORT,Locale.getDefault()), style=RiffText.subtitle, color=RiffColors.muted)}
            hours.forEachIndexed{hour,ms->Box(Modifier.weight(1f).aspectRatio(1f).padding(RiffDesktop.hairline).clip(RoundedCornerShape(RiffEncore.cellCorner)).background(if(chosen==r to hour)RiffColors.pink else RiffColors.white.copy(alpha=if(ms>0)RiffOpacity.hover+RiffOpacity.strong*ms/top else RiffOpacity.border)).semantics{contentDescription="${first.plus(r.toLong())}, $hour:00 · ${encoreTime(ms)}"}.riffClickable{chosen=r to hour})}
        }}
        chosen?.let{(r,h)->RiffText("${first.plus(r.toLong())}, %02d:00 · %s".format(h,encoreTime(rows[r][h])), style=RiffText.subtitle, color=RiffColors.muted)}
    }
}
@Composable internal fun DesktopEncoreCalendar(days:Map<LocalDate, Long>, onOpen:(EncorePeriod)->Unit){
    val first=days.keys.minOrNull()?:return;val last=days.keys.maxOrNull()?:return
    val top=days.values.maxOrNull()?.coerceAtLeast(1)?.toFloat()?:1f
    var chosen by remember{mutableStateOf<LocalDate?>(null)}
    val weeks=remember(first,last){generateSequence(first.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))){it.plusWeeks(1)}.takeWhile{!it.isAfter(last)}.toList()}
    Column{
        Row(Modifier.fillMaxWidth().riffHorizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(RiffDesktop.detailGap)){
            weeks.forEach{week->Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.detailGap)){
                repeat(7){index->val day=week.plusDays(index.toLong());val ms=days[day]?:0L
                    Box(Modifier.size(RiffDesktop.compactInset).clip(RoundedCornerShape(RiffEncore.cellCorner)).background(if(day==chosen)RiffColors.pink else RiffColors.white.copy(alpha=if(ms>0)RiffOpacity.hover+RiffOpacity.strong*ms/top else RiffOpacity.border)).semantics{contentDescription="$day · ${encoreTime(ms)}"}.riffClickable{chosen=day;onOpen(EncorePeriod(EncoreRange.Day,day,day.plusDays(1)))})
                }
            }}
        }
        chosen?.let{RiffText("$it · ${encoreTime(days[it]?:0)}", style=RiffText.subtitle, color=RiffColors.muted)}
    }
}

@Composable private fun DesktopEncoreGenreChart(items:List<EncoreItem>, onSelect:(String)->Unit){
    var selected by remember{mutableStateOf<String?>(null)}
    val shown=items.take(6);val total=shown.sumOf{it.listenedMs}.coerceAtLeast(1).toFloat()
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        Canvas(Modifier.size(RiffEncore.donut).semantics{contentDescription="Known genres from ranked artists"}.pointerInput(shown){detectTapGestures{point->
            val angle=((kotlin.math.atan2(point.y-size.height/2,point.x-size.width/2)*180/Math.PI+450)%360).toFloat();var boundary=0f
            for(item in shown){boundary+=item.listenedMs/total*360;if(angle<boundary){selected=item.key;onSelect(item.key);break}}
        }}){
            var start=-90f;val width=RiffEncore.donutStroke.toPx()
            shown.forEachIndexed{index,item->val sweep=item.listenedMs/total*360
                drawArc(if(item.key==selected)White else Pink.copy(alpha=(1f-index*RiffOpacity.storyRingFade).coerceAtLeast(RiffOpacity.storyRingFloor)),start,(sweep-1).coerceAtLeast(0f),false,Offset(width/2,width/2),Size(size.width-width,size.height-width),style=Stroke(width));start+=sweep
            }
        }
        shown.forEach{item->RiffButton("${item.title} · ${encoreTime(item.listenedMs)}",{selected=item.key;onSelect(item.key)})}
        RiffText("Known genres for ranked artists; each artist's time is split across its first two genres.", style=RiffText.subtitle, color=RiffColors.muted)
    }
}
