@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class,androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

/** [MiniExpanded] (audit F9): the expanded mini-player keeps the lines and folds every tool into one menu. */
internal enum class LyricsSurface{Inspector,Player,Mini,MiniExpanded}
/** Recovery R3.8: the timing tool's tooltip, e.g. "Lyrics timing: +0.2 s". */
internal fun lyricsTimingLabel(offsetMs:Long):String {
    val seconds=offsetMs/1000f
    val amount=if(seconds==seconds.toInt().toFloat())"${seconds.toInt()}" else "$seconds"
    return "Lyrics timing: ${if(offsetMs>0)"+" else ""}$amount s"
}
private fun Long?.orZero()=this?:0L
private data class LyricsViewSnapshot(val lyricsState:LyricsLoadState,val lyricsTrackId:String?,val lyricsTrackScope:String?,val playing:Boolean,val currentEntryId:String?,val blur:Boolean,val selection:LyricsSourceSelection,val translation:Boolean)
private fun HostSnapshot.lyricsViewSnapshot()=LyricsViewSnapshot(lyricsState,lyricsTrackId,lyricsTrackScope,isPlaying&&!isBuffering,currentEntryId,lyricsBlur,lyricsSelection,lyricsTranslation)
@Composable
internal fun LyricsView(currentTrack: SongItem, position: State<Long>, onSeek: (Long) -> Unit,frameSource:LyricsFrameSource=ComposeLyricsFrameSource,surface:LyricsSurface=LyricsSurface.Inspector, remote: Boolean = false) {
    if (remote) {
        RemotePhoneLyrics(currentTrack, position, onSeek, frameSource, surface)
        return
    }
    // PLAN.md Task 3.2: only this composable reads the clock, so a tick recomposes it and not the shell.
    val host=LocalDesktopHost.current
    val hostState=host?.let{remember(it){it.state.map{snapshot->snapshot.lyricsViewSnapshot()}.distinctUntilChanged()}.collectAsState(it.snapshot.lyricsViewSnapshot()).value}
    LaunchedEffect(currentTrack.id,currentTrack.scope){host?.dispatch(DesktopCommand.LoadLyrics)}
    val lyricState=hostState?.lyricsState?.takeIf{hostState.lyricsTrackId==currentTrack.id&&hostState.lyricsTrackScope==currentTrack.scope}?:LyricsLoadState.Idle
    val loaded=lyricState as? LyricsLoadState.Loaded
    val playing=hostState?.playing==true
    val timed=loaded?.document?.timed?:currentTrack.lyrics.any{it.startMs>=0}
    val visible=LocalLyricsVisible.current
    val refreshRate=LocalUiRefreshRate.current
    var frameNanos by remember(currentTrack.scope,currentTrack.id){mutableLongStateOf(System.nanoTime())}
    LaunchedEffect(host,currentTrack.scope,currentTrack.id,playing,timed,visible,frameSource){
        if(playing&&timed&&visible)while(isActive)frameNanos=frameSource.nextFrameNanos()
    }
    val presentedPosition:()->Long={
        LyricsPresentationClock.position(host?.clockAnchor?.value,hostState?.currentEntryId,playing,frameNanos,position.value,currentTrack.durationMs)+loaded?.offsetMs.orZero()+if(playing)lyricDisplayLeadMs(refreshRate)else 0
    }
    CompositionLocalProvider(LocalCandidateDispatch provides {id:String->host?.dispatch(DesktopCommand.SelectLyricsCandidate(id))}){LyricsPanel(currentTrack,loaded,lyricState,presentedPosition,onSeek,{offset,mode->
        if(loaded!=null)host?.dispatch(lyricsPreferenceCommand(currentTrack,loaded,offset,mode))
    },{host?.dispatch(DesktopCommand.RetryLyrics)},surface,onNudge={delta->if(loaded!=null)host?.dispatch(lyricsNudgeCommand(currentTrack,loaded,delta))},translationEnabled=hostState?.translation,onTranslationEnabled=host?.let {h->{enabled:Boolean->h.dispatch(DesktopCommand.SetLyricsTranslation(enabled))}},blurEnabled=hostState?.blur?:true,sourceSelection=hostState?.selection?:LyricsSourceSelection(),onChooseSource=host?.let { h -> {source:String?->h.dispatch(DesktopCommand.ChooseLyricsSource(source,currentTrack.id,currentTrack.scope))} })}
}
@Composable
private fun RemotePhoneLyrics(
    track: SongItem,
    position: State<Long>,
    onSeek: (Long) -> Unit,
    frameSource: LyricsFrameSource,
    surface: LyricsSurface,
) {
    val host = LocalDesktopHost.current
    var attempt by remember(track.id) { mutableIntStateOf(0) }
    var status by remember(track.id, attempt) { mutableStateOf<LyricsLoadState>(LyricsLoadState.Loading) }
    val remoteState = host?.let { h ->
        remember(h) {
            h.state.map { s -> Triple(s.lyricsPhoneOutput(), s.remoteSeek, s.lyricsBlur) }.distinctUntilChanged()
        }.collectAsState(Triple(h.snapshot.lyricsPhoneOutput(), h.snapshot.remoteSeek, h.snapshot.lyricsBlur)).value
    }
    val output = remoteState?.first
    val seek = remoteState?.second
    val blur = remoteState?.third ?: true
    LaunchedEffect(host, track.id, attempt) {
        val document = host?.lookupLyricsForPhone(track)
        status = if (document != null) LyricsLoadState.Loaded(document, DESKTOP_LYRICS_OFFSET_MS)
            else LyricsLoadState.Failed("No lyrics found for this song.")
    }
    val loaded = status as? LyricsLoadState.Loaded
    val playing = output?.now?.playing == true
    val timed = loaded?.document?.timed ?: track.lyrics.any { it.startMs >= 0 }
    val visible = LocalLyricsVisible.current
    val refreshRate = LocalUiRefreshRate.current
    val latestOutput by rememberUpdatedState(output)
    val latestSeek by rememberUpdatedState(seek)
    val smoother = remember(output?.peerId) { com.musicglass.sync.RemotePositionSmoother() }
    var smoothPositionMs by remember(track.id, output?.peerId) { mutableLongStateOf(position.value) }
    LaunchedEffect(output?.peerId, playing, timed, visible, frameSource) {
        if (output == null) return@LaunchedEffect
        fun tick(nowNanos: Long) {
            val cur = latestOutput ?: return
            val pending = latestSeek
            smoothPositionMs = smoother.sampleMs(
                now = cur.now,
                receivedAtNanos = cur.receivedAtNanos,
                nowNanos = nowNanos,
                pendingSeekSongId = pending?.songId,
                pendingSeekPosMs = pending?.positionMs ?: 0L,
                pendingSeekAtNanos = pending?.sentAtNanos ?: 0L,
            )
        }
        tick(System.nanoTime())
        if (playing && timed && visible) {
            while (isActive) {
                // Keep clock domain identical to receivedAtNanos (System.nanoTime) while frame-pacing with Compose.
                frameSource.nextFrameNanos()
                tick(System.nanoTime())
            }
        }
    }
    val presentedPosition: () -> Long = {
        val base = if (latestOutput != null && playing && timed && visible) smoothPositionMs else position.value
        base + (loaded?.offsetMs ?: 0L) + if (playing) lyricDisplayLeadMs(refreshRate) else 0L
    }
    LyricsPanel(track, loaded, status, presentedPosition, onSeek,
        { offset, mode -> loaded?.let { status = it.copy(offsetMs = offset, romanMode = mode) } },
        onRetry = { attempt++ }, surface = surface, blurEnabled = blur)
}

internal fun lyricsPreferenceCommand(track:SongItem,loaded:LyricsLoadState.Loaded,offset:Long,mode:LyricsRomanMode=loaded.romanMode)=
    DesktopCommand.SetLyricsPreferences(offset.coerceIn(-5000,5000),mode!=LyricsRomanMode.Original,mode,track.id,track.scope,loaded.documentId.takeIf{it.isNotBlank()})

internal fun lyricsNudgeCommand(track:SongItem,loaded:LyricsLoadState.Loaded,delta:Long)=lyricsPreferenceCommand(track,loaded,loaded.offsetMs).copy(deltaMs=delta)

/** One presentation component shared by the inspector, full player and compact lyric surface. */
@Composable internal fun LyricsPanel(track:SongItem,loaded:LyricsLoadState.Loaded?,status:LyricsLoadState,position:()->Long,onSeek:(Long)->Unit,
    onPreferences:(Long,LyricsRomanMode)->Unit,onRetry:()->Unit,surface:LyricsSurface=LyricsSurface.Inspector,onLineComposition:((Int)->Unit)?=null,onNudge:(Long)->Unit={delta->if(loaded!=null)onPreferences((loaded.offsetMs+delta).coerceIn(-5000,5000),loaded.romanMode)},blurEnabled:Boolean=true,sourceSelection:LyricsSourceSelection=LyricsSourceSelection(),onChooseSource:((String?)->Unit)?=null,initialTranslation:String?=null,translationEnabled:Boolean?=null,onTranslationEnabled:((Boolean)->Unit)?=null) {
    val candidateDispatch=LocalCandidateDispatch.current
    val document=loaded?.document
    val lyrics=remember(document,track.lyrics){document?.let{if(it.timed)withInstrumentalGaps(it.lines)else it.lines}?:track.lyrics}
    val languages=remember(document){lyricsTranslationOrder(document?.translationLanguages.orEmpty(),listOf(java.util.Locale.getDefault()))}
    var translation by remember(track.scope,track.id){mutableStateOf(initialTranslation)}
    var localTranslation by remember {mutableStateOf(initialTranslation!=null)}
    val language=if(translationEnabled?:localTranslation)translation?.takeIf {it in languages}?:languages.firstOrNull()else null
    val timed=document?.timed?:lyrics.any{it.startMs>=0}
    // UI-06: one stable clock lambda for every line. Its target is updated each recomposition, but the lambda itself
    // never changes identity, so a frame tick redraws the karaoke sweep without recomposing its BasicText.
    val positionState=rememberUpdatedState(position)
    val latestPosition:()->Long=remember { { positionState.value() } }
    // Owner, 22 November 2026: an instrumental stretch is current too, or its three dots never open on this page.
    val activeIndices by remember(lyrics,timed){derivedStateOf{if(timed)activeLyricLinesWithGap(lyrics,latestPosition())else emptyList()}}
    val scrollIndex by remember(lyrics,timed){derivedStateOf{if(timed)activeLyricLines(lyrics,latestPosition()).firstOrNull()?:startedLyricLine(lyrics,latestPosition())else -1}}
    if(surface==LyricsSurface.Mini){
        val text by remember(loaded,lyrics){derivedStateOf{miniLyricText(loaded,latestPosition()-(loaded?.offsetMs?:0),lyrics)}}
        text?.let{value->Column{value.lineSequence().take(2).forEach{RiffText(it,style=RiffText.body,color=LocalAccent.current,maxLines=1)}}}
        return
    }
    val key=track.scope+":"+track.id+":"+(loaded?.documentId?:"")
    var timing by remember(key){mutableStateOf(false)};var sharing by remember(key){mutableStateOf(false)};var sharePopup by remember(key){mutableStateOf(false)}
    var anchor by remember(key){mutableIntStateOf(-1)};var selection by remember(key){mutableStateOf<IntRange?>(null)}
    val shareableIndices=remember(lyrics){lyrics.indices.filter{lyricShareText(lyrics[it])!=null}}
    val shareable=remember(lyrics){shareableIndices.map{lyrics[it]}}
    LaunchedEffect(shareable.size){
        if(shareable.isEmpty()){sharing=false;sharePopup=false;anchor=-1;selection=null}
        else{
            if(anchor>=shareable.size)anchor=shareable.lastIndex
            selection=selection?.let{r->if(r.first>=shareable.size)null else r.first..minOf(r.last,shareable.lastIndex)}
            if(selection==null)sharePopup=false
        }
    }
    val listState=rememberLazyListState();val follow=remember(track.scope,track.id){LyricsFollowState()}
    val userScroll=remember(follow){object:NestedScrollConnection{override fun onPostScroll(consumed:Offset,available:Offset,source:NestedScrollSource):Offset{if(source==NestedScrollSource.UserInput&&consumed.y!=0f)follow.onUserScroll();return Offset.Zero}}}
    LaunchedEffect(track.scope,track.id){listState.scrollToItem(0)}
    val viewportHeight=listState.layoutInfo.viewportSize.height;val motion=LocalMotionPolicy.current
    val padding=with(LocalDensity.current){(viewportHeight*RiffLyrics.fadeTop).toDp()}.coerceAtLeast(RiffDesktop.screenHorizontalInset)
    // Lyrics markup (owner, 21 November 2026): in the player the sung line sits in the middle of the column.
    // A followed line's top lands at the list's top padding minus this offset.
    val centred=surface==LyricsSurface.Player
    val topPad=if(centred)with(LocalDensity.current){(viewportHeight/2).toDp()}.coerceAtLeast(padding) else padding
    val lineHalf=with(LocalDensity.current){(RiffLyricsPage.textLine/2).roundToPx()}
    val followOffset=with(LocalDensity.current){topPad.roundToPx()}-if(centred)viewportHeight/2-lineHalf else viewportHeight/3
    LaunchedEffect(scrollIndex,follow.following,viewportHeight,motion.reduced,sharing){if(follow.following&&!sharing&&scrollIndex in lyrics.indices&&viewportHeight>0){
        if(motion.reduced)listState.scrollToItem(scrollIndex,followOffset)else listState.animateScrollToItem(scrollIndex,followOffset)
    }}
    val blur=lyricsBlurOn(blurEnabled&&LocalGlassStyle.current.quality==GlassQuality.Full,motion.reduced,timed,follow.following,sharing)
    Column(Modifier.fillMaxSize().onPreviewKeyEvent{event->
        val delta=if(event.type==KeyEventType.KeyDown)lyricsOffsetKey(event.key,event.isAltPressed)else null
        if(delta!=null&&loaded!=null){onNudge(delta);true}else false
    }){
        when(status){
            LyricsLoadState.Loading->RiffText("Loading lyrics…",color=RiffColors.muted)
            LyricsLoadState.NoLyrics->RiffText("No lyrics found. Put a matching .lrc, .ttml or .txt beside a local audio file.",color=RiffColors.muted,maxLines=3)
            is LyricsLoadState.Failed->RiffText(status.message,color=RiffColors.muted,maxLines=3)
            is LyricsLoadState.Ambiguous->{RiffText("Choose the matching recording (${status.count})");Column(Modifier.heightIn(max=RiffDesktop.playerControlArea).riffVerticalScroll(rememberScrollState())){
                status.candidates.forEach{candidate->RiffButton("${candidate.title} · ${candidate.artist} · ${formatDuration(candidate.durationMs)}",{candidateDispatch?.invoke(candidate.id)},emphasis=ButtonEmphasis.Quiet)}}}
            else->Unit
        }
        if(surface==LyricsSurface.MiniExpanded) {
            // Audit F9: one tools button, so the small window's height goes to the lyrics.
            var tools by remember(key){mutableStateOf(false)};var toolsAnchor by remember{mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)}
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd) {
                Box(Modifier.onGloballyPositioned{toolsAnchor=it.boundsInWindow()}) {
                    RiffIconButton(RiffIcons.More,"Lyrics tools"){tools=true}
                }
                if(tools)RiffMenuPopup(miniLyricsTools(loaded!=null,languages.isNotEmpty(),language!=null,
                    onTiming={timing=true},
                    onTranslation={val next=nextLyricsTranslation(languages,language);translation=next;localTranslation=next!=null;onTranslationEnabled?.invoke(next!=null)},
                    onRefresh=onRetry),buttonAnchor=toolsAnchor){tools=false}
            }
        } else {
        // Owner, 22 November 2026: with lyrics shown, Refresh is an icon beside Select lines; the button stays for a retry.
        if(loaded==null&&status !in listOf(LyricsLoadState.Idle,LyricsLoadState.Loading))RiffButton("Retry lyrics",onRetry,icon=RiffIcons.Refresh)
        if(loaded!=null){
            if(onChooseSource==null)RiffText(loaded.document.source+if(loaded.cached)" · cached"else "",style=RiffText.subtitle,color=RiffColors.muted)
            if(loaded.findingFiner)RiffText("Finding finer timing…",style=RiffText.subtitle,color=RiffColors.muted)
            if(loaded.document.instrumental)RiffText("This recording has no sung lyrics",color=RiffColors.muted)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                // Recovery R3.8: these were text pills; they are icon buttons whose tooltip carries the current value.
                RiffIconButton(RiffIcons.Timer,lyricsTimingLabel(loaded.offsetMs)){timing=true}
                if(languages.isNotEmpty())RiffIconButton(RiffIcons.Translate,"Translation: "+(language?.let(::lyricLanguageName)?:"Off"),selected=language!=null){val next=nextLyricsTranslation(languages,language);translation=next;localTranslation=next!=null;onTranslationEnabled?.invoke(next!=null)}
                if(lyricsCanRomanize(lyrics))RiffIconButton(RiffIcons.Romanize,"Romanisation: "+loaded.romanMode.name,selected=loaded.romanMode!=LyricsRomanMode.Original){onPreferences(loaded.offsetMs,loaded.romanMode.next)}
                if(shareable.isNotEmpty())RiffIconButton(if(sharing)RiffIcons.Close else RiffIcons.Check,if(sharing)"Cancel selection"else "Select lines",selected=sharing){sharing=!sharing;anchor=-1;selection=null}
                if(sharing&&selection!=null)RiffIconButton(RiffIcons.Share,"Share ${selection!!.count()} lines"){sharePopup=true}
                if(status !in listOf(LyricsLoadState.Idle,LyricsLoadState.Loading))RiffIconButton(RiffIcons.Refresh,"Refresh lyrics",onClick=onRetry)
            }
        }
        if(onChooseSource!=null && track.title.isNotBlank() && track.artist.isNotBlank() && track.durationMs>0)
            LyricsSourceControl(track,document?.source,sourceSelection,onChooseSource,document?.sourceUrl)
        }
        RiffLazyColumn(state=listState,edgeFade=false,onUserScroll=follow::onUserScroll,modifier=Modifier.weight(1f).fillMaxWidth().nestedScroll(userScroll).lyricsEdgeFade(),contentPadding=PaddingValues(vertical=topPad)){
            // Audit F10: each sung line carries its own gap below, so a collapsed instrumental gap takes no room at all.
            itemsIndexed(lyrics,key={index,line->"$index-${line.startMs}"}){index,line->
                val selectedIndex=shareableIndices.indexOf(index);val chosen=sharing&&selection?.contains(selectedIndex)==true
                LyricsPanelLine(line,index,index in activeIndices,scrollIndex,blur,sharing,chosen,loaded?.romanMode?:LyricsRomanMode.Original,latestPosition,motion,onLineComposition,language,roomy=surface==LyricsSurface.Player){
                    if(sharing){if(selectedIndex>=0){if(anchor<0)anchor=selectedIndex;selection=lyricShareSelection(anchor,selectedIndex,shareable.size)}}
                    else if(line.startMs>=0){follow.onLineTap();onSeek((line.startMs-(loaded?.offsetMs?:0)).coerceAtLeast(0))}
                }
            }
        }
        if(!follow.following)RiffButton("Resume follow",{follow.onResume()},emphasis=ButtonEmphasis.Quiet)
    }
    if(timing&&loaded!=null)LyricsTiming(loaded,{timing=false},onNudge){onPreferences(it,loaded.romanMode)}
    if(sharePopup&&selection!=null)LyricsShareTools(shareable.slice(selection!!),track){sharePopup=false}
}
internal val LocalCandidateDispatch=staticCompositionLocalOf<((String)->Unit)?>{null}
@Composable private fun LyricsPanelLine(line:LyricLine,index:Int,active:Boolean,focus:Int,blur:Boolean,sharing:Boolean,chosen:Boolean,mode:LyricsRomanMode,
    position:()->Long,motion:MotionPolicy,onComposed:((Int)->Unit)?,translationLanguage:String?,roomy:Boolean=false,onTap:()->Unit){
    if(onComposed!=null)SideEffect{onComposed(index)}
    // UI-06: the backing-vocal boundary is derived from a stable clock; the line's draw pass reads the clock itself.
    val clockState=rememberUpdatedState(position)
    val latestClock:()->Long=remember { { clockState.value() } }
    val backingActive by remember(line){derivedStateOf{line.backing?.let{latestClock() in it.startMs..it.endMs}==true}}
    val radius=lyricLineBlur(index,focus,active,blur)
    if(line.gap) {
        Box(Modifier.fillMaxWidth().semantics{selected=active}
            .then(if(active&&!sharing&&line.startMs>=0)Modifier.clickable(interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()},
                indication=null,onClick=onTap) else Modifier)) {LyricGapRow(line,active,latestClock,motion)}
        return
    }
    Column(Modifier.fillMaxWidth().padding(bottom=if(roomy)RiffLyricsPage.lineGap else RiffSpace.item).semantics{selected=if(sharing)chosen else active}.graphicsLayer{alpha=if(sharing&&!chosen).4f else 1f}
        .background(if(chosen)LocalAccent.current.copy(alpha=RiffLyricCard.chosenAlpha)else Color.Transparent,androidx.compose.foundation.shape.RoundedCornerShape(RiffLyrics.chosenCorner))
        .then(if(radius.value>0)Modifier.blur(radius,BlurredEdgeTreatment.Unbounded)else Modifier)
        .riffClickable(enabled=sharing||line.startMs>=0,onClick=onTap)){
        if(line.gap)LyricGapRow(line,active,latestClock,motion)
        else {
            if(mode!=LyricsRomanMode.Romanized||line.romanized==null){
                if(line.startMs<0)RiffText(line.text,style=RiffText.settingsRow,color=RiffColors.white,maxLines=20)
                else KaraokeLine(line,active,backingActive,latestClock,motion,"desktop-backing-$index",roomy=roomy)
            }
            if(mode!=LyricsRomanMode.Romanized)translationLanguage?.let {language->line.translations[language]?.let {LyricsTranslationAid(it,language,active)}}
            if(mode!=LyricsRomanMode.Original&&line.romanized!=null){
                RiffText(line.romanized,style=RiffText.body.copy(fontSize=if(mode==LyricsRomanMode.Both)RiffLyrics.romanUnder else RiffLyrics.text,lineHeight=if(mode==LyricsRomanMode.Both)RiffLyrics.romanUnderLine else RiffLyrics.textLine),color=RiffColors.white.copy(alpha=if(mode==LyricsRomanMode.Both)RiffLyrics.romanUnderAlpha else 1f),maxLines=10)
                if(line.romanizedAuto)RiffText("Auto",style=RiffText.subtitle,color=RiffColors.muted)
            }
            if(mode==LyricsRomanMode.Romanized)translationLanguage?.let {language->line.translations[language]?.let {LyricsTranslationAid(it,language,active)}}
        }
    }
}
internal fun lyricLineBlur(index:Int,focus:Int,active:Boolean,enabled:Boolean):Dp=if(!enabled||active||focus<0)Dp(0f) else when(kotlin.math.abs(index-focus)){0->Dp(0f);1->RiffLyrics.blurNear;2->RiffLyrics.blurMid;else->RiffLyrics.blurFar}
internal fun lyricsBlurOn(setting:Boolean,reduced:Boolean,timed:Boolean,following:Boolean,sharing:Boolean)=setting&&!reduced&&timed&&following&&!sharing
internal fun Modifier.lyricsEdgeFade()=graphicsLayer{compositingStrategy=CompositingStrategy.Offscreen}.drawWithContent{drawContent();drawRect(Brush.verticalGradient(0f to Color.Transparent,RiffLyrics.fadeTop to Color.Black,RiffLyrics.fadeBottom to Color.Black,1f to Color.Transparent),blendMode=androidx.compose.ui.graphics.BlendMode.DstIn)}
@Composable internal fun LyricGapRow(line:LyricLine,active:Boolean,position:()->Long,motion:MotionPolicy){
    val open by animateFloatAsState(if(active)1f else 0f,if(active)GlassMotion.timed(GlassMotion.screenMs,motion)else GlassMotion.exit(GlassMotion.screenMs,motion),label="lyric gap")
    Box(Modifier.fillMaxWidth().height(RiffLyrics.gapRow)){
        Canvas(Modifier.fillMaxWidth().height(RiffLyrics.gapRow).then(if(active)Modifier.semantics{contentDescription="Instrumental"}else Modifier)){
            val progress=((position()-line.startMs).toFloat()/(line.endMs-line.startMs).coerceAtLeast(1)).coerceIn(0f,1f)
            val leave=if(motion.reduced)1f else ((line.endMs-position()).toFloat()/RiffLyrics.gapExitMs).coerceIn(0f,1f)
            val breath=if(motion.reduced)1f else 1f+RiffLyrics.gapBreath*kotlin.math.sin((position()-line.startMs)*2.0*kotlin.math.PI/RiffLyrics.gapBreathMs).toFloat()
            val scale=(RiffLyrics.gapRestScale+(1-RiffLyrics.gapRestScale)*open)*(.6f+.4f*leave)*breath
            repeat(3){dot->val radius=RiffLyrics.gapDot.toPx()/2*scale;drawCircle(RiffColors.white.copy(alpha=(RiffLyrics.gapDotRest+(1-RiffLyrics.gapDotRest)*lyricGapDotFill(progress,dot))*open*leave),radius,Offset(radius+dot*(RiffLyrics.gapDot+RiffLyrics.gapDotSpace).toPx(),size.height/2))}
        }
    }
}

internal fun nextLyricsTranslation(languages:List<String>,shown:String?):String?=languages.getOrNull((shown?.let(languages::indexOf)?:-1)+1)
internal fun lyricLanguageName(tag:String):String=java.util.Locale.forLanguageTag(tag).getDisplayLanguage(java.util.Locale.getDefault()).ifBlank {tag}.replaceFirstChar {it.titlecase(java.util.Locale.getDefault())}
@Composable private fun LyricsTranslationAid(text:String,language:String,active:Boolean) {
    RiffText(text,style=RiffText.body.copy(fontSize=RiffLyrics.romanUnder,lineHeight=RiffLyrics.romanUnderLine),
        color=if(active)RiffColors.white.copy(alpha=RiffLyrics.romanUnderAlpha)else RiffColors.muted,
        modifier=Modifier.semantics {contentDescription="Translation $language"},maxLines=Int.MAX_VALUE)
}
@Composable internal fun LyricsSourceControl(track:SongItem,shown:String?,selection:LyricsSourceSelection,onChoose:(String?)->Unit,sourceUrl:String?=null,openPage:((String)->Unit)?=null) {
    val uri=androidx.compose.ui.platform.LocalUriHandler.current
    var picking by remember(track.scope,track.id){mutableStateOf(false)}
    var pageError by remember(track.scope,track.id){mutableStateOf(false)}
    RiffButton(shown?:"Source for this song",{picking=true},emphasis=ButtonEmphasis.Quiet)
    if(selection.loading)RiffText("Looking in ${selection.source}…",style=RiffText.subtitle,color=RiffColors.muted,maxLines=2)
    selection.fallback?.let {reason->RiffText("${selection.fallbackSource}: "+if(reason==LyricsFallback.Miss)"No match; using Automatic."else "Could not connect; using Automatic.",style=RiffText.subtitle,color=RiffColors.muted,maxLines=3)}
    if(pageError)RiffText("Could not open source page.",color=RiffColors.muted,maxLines=2)
    if(picking)RiffMenuPopup(lyricsSourceMenu(track,selection,sourceUrl?.takeIf(::lyricsSourcePage)?.let {url-> {pageError=runCatching {if(openPage!=null)openPage(url)else uri.openUri(url)}.isFailure;picking=false} }){onChoose(it);picking=false},showDisabled=true) {picking=false}
}
internal fun lyricsSourceMenu(track:SongItem,selection:LyricsSourceSelection,openPage:(()->Unit)?=null,onChoose:(String?)->Unit):List<MenuAction> =
    (listOf<String?>(null)+lyricsSourceChoices(track)).map {source->
        val missed=source in selection.missed
        MenuAction("source:"+(source?:"automatic"),source?:"Automatic",shortcut=when {missed->"No match";source==selection.source->"Selected";else->null},enabled=!missed){onChoose(source)}
    } + listOfNotNull(openPage?.let {MenuAction("source-page","Open source page",RiffIcons.Open,run=it)})
internal fun lyricsSourcePage(url:String):Boolean=runCatching {val u=java.net.URI(url);u.scheme=="https" && u.userInfo==null && u.port==-1 && u.host in setOf("betterlyrics.org","lrclib.net","lrc.red","music.163.com","music.youtube.com","lyrics.ovh")}.getOrDefault(false)

/** Audit F9: the expanded mini-player's lyric tools, in one menu. */
internal fun miniLyricsTools(loaded:Boolean,translatable:Boolean,translating:Boolean,onTiming:()->Unit,onTranslation:()->Unit,
    onRefresh:()->Unit):List<MenuAction> = buildList {
    if(loaded)add(MenuAction("timing","Lyrics timing",RiffIcons.Timer,run=onTiming))
    if(loaded&&translatable)add(MenuAction("translation",if(translating)"Hide translation" else "Show translation",RiffIcons.Translate,run=onTranslation))
    add(MenuAction("refresh",if(loaded)"Refresh lyrics" else "Retry lyrics",RiffIcons.Refresh,run=onRefresh))
}
