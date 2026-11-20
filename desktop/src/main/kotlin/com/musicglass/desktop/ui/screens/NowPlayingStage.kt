package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.musicglass.data.PageState

internal data class NowPlayingState(val track:SongItem,val previous:SongItem?,val next:SongItem?,val playing:Boolean,val buffering:Boolean,val canGoBack:Boolean,val entryId:String?,val previousId:String?,val nextId:String?,val revision:Long,val queueOpen:Boolean,val replay:ReplayPeakState?=null)
internal fun nowPlayingState(snapshot:HostSnapshot):NowPlayingState {
    val index=snapshot.queueEntries.indexOfFirst{it.queueId==snapshot.currentEntryId}
    return NowPlayingState(snapshot.currentTrack,snapshot.queueEntries.getOrNull(index-1)?.song,snapshot.queueEntries.getOrNull(index+1)?.song,snapshot.playWhenReady,snapshot.isBuffering,snapshot.canNavigateBack,snapshot.currentEntryId,snapshot.queueEntries.getOrNull(index-1)?.queueId,snapshot.queueEntries.getOrNull(index+1)?.queueId,snapshot.queueRevision,snapshot.inspectorTab==InspectorTab.Queue,snapshot.replayTarget())
}

@Composable internal fun NowPlayingStage(state:NowPlayingState,position:State<Long>,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val host=LocalDesktopHost.current
    val visualizerShown=host?.state?.collectAsState()?.value?.visualizerShown?:false
    val singAction=MenuAction("sing","Sing",RiffIcons.More){dispatch(DesktopCommand.OpenSing)}
    val visualizerAction=MenuAction("visualizer",if(visualizerShown)"Hide visualizer"else"Show visualizer",RiffIcons.More){dispatch(DesktopCommand.SetVisualizerShown(!visualizerShown))}
    val copyLink=rememberSongLinkCopy(dispatch)
    val token=host?.accounts?.token?.collectAsState()?.value
    val blocked=host?.state?.collectAsState()?.value?.neverPlayEntries.orEmpty()
    recompositionProbe("stage")
    if(state.track.id.isBlank()){StageStateView("Nothing playing","Choose music from Home, Search or your library.");return}
    RiffSongContextMenu(state.track,extraActions=listOf(singAction,visualizerAction)) {
        BoxWithConstraints(modifier.fillMaxSize().riffGlass(RiffGlassRole.Chrome).padding(RiffSpace.screenEdge)) {
            val wide=maxWidth>=RiffDesktop.playerWideThreshold
            val controlArea=RiffDesktop.playerControlArea+(if(visualizerShown)RiffVisualizer.height+RiffSpace.rowGap else RiffDesktop.zero)+if(state.replay==null)RiffDesktop.screenVerticalInset else RiffDesktop.screenVerticalInset+RiffDesktop.desktopRowHeight
            val art=minOf(if(wide)(maxWidth-RiffSpace.block)/2 else maxWidth,maxHeight-controlArea).coerceAtLeast(RiffDesktop.collectionArtworkCompact)
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    RiffIconButton(RiffIcons.Back,"Back",shortcut="Alt+Left"){dispatch(if(state.canGoBack)DesktopCommand.NavigateBack else DesktopCommand.SetRoute(WorkspaceRoute.Home))}
                    if(state.buffering)RiffText("Buffering…",color=RiffColors.muted)
                    var menu by remember{mutableStateOf(false)}
                    RiffIconButton(RiffIcons.More,"Track actions"){menu=true}
                    RiffMenuPopup(songActions(state.track,ActionContext(dispatch,neverPlay=blocked,accountToken=token,copyText=copyLink))+listOf(singAction,visualizerAction),expanded=menu){menu=false}
                }
                if(wide)Row(Modifier.fillMaxWidth().weight(1f),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    Column(Modifier.weight(1f).fillMaxHeight(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap,Alignment.CenterVertically)) {
                        DeckAndControls(state,position,dispatch,art)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)) {
                        RiffText("Lyrics",style=RiffText.sectionHeading)
                        Box(Modifier.weight(1f)){LyricsView(state.track,position,{dispatch(DesktopCommand.SeekTo(it))},surface=LyricsSurface.Player)}
                    }
                }else RiffLazyColumn(Modifier.fillMaxWidth().weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap),horizontalAlignment=Alignment.CenterHorizontally) {
                    item{DeckAndControls(state,position,dispatch,art)}
                    item{RiffText("Lyrics",style=RiffText.sectionHeading)}
                    item{Box(Modifier.fillMaxWidth().height(RiffDesktop.playerLyricsHeight)){LyricsView(state.track,position,{dispatch(DesktopCommand.SeekTo(it))},surface=LyricsSurface.Player)}}
                }
            }
        }
    }
}
@Composable private fun DeckAndControls(state:NowPlayingState,position:State<Long>,dispatch:HostCommandSink,art:androidx.compose.ui.unit.Dp) {
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)) {
        var dragging by remember(state.entryId){mutableStateOf(false)}
        PlayerDeck(state.previous,state.track,state.next,{state.nextId?.let{dispatch(DesktopCommand.PlayQueueEntry(it,state.revision))}},{state.previousId?.let{dispatch(DesktopCommand.PlayQueueEntry(it,state.revision))}},
            {position.value},{dispatch(DesktopCommand.SeekTo(it))},Modifier.fillMaxWidth().height(art),state.entryId.orEmpty(),{dragging=it})
        var overflowing by remember(state.track.id){mutableStateOf(false)}
        val density=LocalDensity.current;val motion=LocalMotionPolicy.current
        val scrolls=playerTitleScrolls(motion.reduced,density.fontScale,true,state.queueOpen,dragging)
        // Recovery R3.8: centred when it fits; the marquee still starts from the beginning when it scrolls.
        val align=if(overflowing)androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Center
        RiffText(state.track.title,style=RiffText.headline,maxLines=if(density.fontScale>=1.5f)2 else 1,textAlign=align,
            modifier=Modifier.fillMaxWidth().playerTitleMarquee(scrolls,overflowing),onTextLayout={overflowing=it.hasVisualOverflow})
        RiffText(state.track.artist,style=RiffText.body,color=RiffColors.muted,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        // The cluster is centred in the full width and the speed chip sits at the end, so the play button never moves.
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.align(Alignment.Center),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block),verticalAlignment=Alignment.CenterVertically) {
                RiffIconButton(RiffIcons.Previous,"Previous track",enabled=state.previous!=null){dispatch(DesktopCommand.PreviousTrack)}
                RiffPrimaryPlayButton(state.playing){dispatch(DesktopCommand.TogglePlayPause)}
                RiffIconButton(RiffIcons.Next,"Next track",enabled=state.next!=null){dispatch(DesktopCommand.NextTrack)}
            }
            Box(Modifier.align(Alignment.CenterEnd)){PlaybackSpeedChip()}
        }
        val shown=LocalDesktopHost.current?.state?.collectAsState()?.value?.visualizerShown?:false
        val lyricHost=LocalDesktopHost.current
        VisualizerStrip(shown)
        PlayerTimeline(position,state.track.durationMs,{dispatch(DesktopCommand.SeekTo(it))},state.replay?.positionMs,
            state.replay?.let{target->{dispatch(DesktopCommand.JumpToReplayPeak(target))}},probeName="player-time",
            seekLyric={ms->val s=lyricHost?.state?.value;seekLyricLine((s?.lyricsState as? LyricsLoadState.Loaded)?.takeIf{s.lyricsTrackId==state.track.id},ms)})
    }
}
