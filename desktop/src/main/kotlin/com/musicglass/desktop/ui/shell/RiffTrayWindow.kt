package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/** Keep a tray panel inside the monitor's usable area, including a taskbar on any edge. AWT uses logical screen units. */
internal fun trayPanelPosition(point:Point,work:Rectangle,width:Int,height:Int)=Point(
    (point.x-width).coerceIn(work.x,(work.x+work.width-width).coerceAtLeast(work.x)),
    (point.y-height).coerceIn(work.y,(work.y+work.height-height).coerceAtLeast(work.y)))

@Composable internal fun RiffTrayWindow(host:DesktopHost,state:HostSnapshot,point:Point,onDismiss:()->Unit,
    onOpen:()->Unit,onMini:()->Unit,onQuit:()->Unit) {
    val position=remember(point) {
        val configs=java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map{it.defaultConfiguration}
        val config=configs.firstOrNull{it.bounds.contains(point)}?:configs.first()
        val insets=java.awt.Toolkit.getDefaultToolkit().getScreenInsets(config)
        val bounds=config.bounds
        trayPanelPosition(point,Rectangle(bounds.x+insets.left,bounds.y+insets.top,
            bounds.width-insets.left-insets.right,bounds.height-insets.top-insets.bottom),
            RiffRevamp.trayWidth.value.toInt(),RiffRevamp.trayHeight.value.toInt())
    }
    val windowState=rememberWindowState(position=WindowPosition.Absolute(position.x.dp,position.y.dp),
        size=androidx.compose.ui.unit.DpSize(RiffRevamp.trayWidth,RiffRevamp.trayHeight))
    Window(onCloseRequest=onDismiss,state=windowState,undecorated=true,transparent=true,resizable=false,
        alwaysOnTop=true,title="Riff controls",onPreviewKeyEvent={event->
            if(event.type==KeyEventType.KeyDown&&event.key==Key.Escape){onDismiss();true}else false
        }) {
        val dismiss by rememberUpdatedState(onDismiss)
        DisposableEffect(window) {
            val listener=object:WindowAdapter(){override fun windowLostFocus(event:WindowEvent){dismiss()}}
            window.addWindowFocusListener(listener)
            onDispose{window.removeWindowFocusListener(listener)}
        }
        CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
            LocalDesktopWindow provides window,LocalGlassStyle provides desktopGlassStyle(state.glassQuality,state.glassIntensity,state.frostedGlass,state.frostIntensity)) {
            RiffTheme(state.reducedMotion,motionPaceFrom(state.motionPace)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(RiffMenu.corner))) {
                    val glow=remember { mutableStateOf(LivingGlow(plumGlow,RiffOpacity.opaque)) }
                    RiffShellSurface({state.currentTrack},state.glassQuality,glow) {
                        RiffTrayContent(state,host::dispatch,onOpen,onQuit,onMini)
                    }
                }
            }
        }
    }
}

/** Also rendered by the headless gallery: live song, transport controls, actions, and sleep choices. */
@Composable internal fun RiffTrayContent(state:HostSnapshot,dispatch:HostCommandSink,onOpen:()->Unit,onQuit:()->Unit,onMini:()->Unit={dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact))}) {
    var sleep by remember{mutableStateOf(false)}
    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(RiffMenu.corner))
        .riffGlass(RiffGlassRole.Popup).riffVerticalScroll(rememberScrollState()).padding(vertical=RiffSpace.item),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
        if(sleep) {
            RiffGlassMenuRow("Back",RiffIcons.Back){sleep=false}
            Box(Modifier.fillMaxWidth().padding(RiffSpace.block)){SleepTimerTools()}
        }else{
            Row(Modifier.fillMaxWidth().padding(RiffSpace.block),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                Box(Modifier.size(RiffPlayerBar.artwork).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(state.currentTrack))
                Column(Modifier.weight(1f)) {
                    RiffText(state.currentTrack.title.ifBlank{"Nothing playing"},style=RiffText.rowTitle)
                    RiffText(state.currentTrack.artist,color=RiffColors.muted,style=RiffText.subtitle)
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
                RiffIconButton(if(state.isCurrentTrackSaved)RiffIcons.likeFilled else RiffIcons.like,"Like") {
                    val song=state.currentTrack
                    val token=state.accountToken
                    if(canLikeOnAccount(song,state)&&token!=null)
                        dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Like(song,!state.isCurrentTrackSaved,token)))
                    else dispatch(DesktopCommand.ToggleSavedTrack(song))
                }
                RiffIconButton(RiffIcons.Previous,"Previous"){dispatch(DesktopCommand.PreviousTrack)}
                RiffIconButton(if(state.playWhenReady)RiffIcons.Pause else RiffIcons.Play,if(state.playWhenReady)"Pause"else"Play"){dispatch(DesktopCommand.TogglePlayPause)}
                RiffIconButton(RiffIcons.Next,"Next"){dispatch(DesktopCommand.NextTrack)}
                RiffIconButton(RiffIcons.Repeat,"Repeat",selected=state.repeatMode!=RepeatMode.Off){dispatch(DesktopCommand.ToggleRepeat)}
            }
            RiffGlassMenuDivider()
            RiffGlassMenuRow("Open Riff",RiffIcons.Open){onOpen()}
            RiffGlassMenuRow("Mini-player",RiffIcons.Mini){onMini()}
            RiffGlassMenuRow(state.sleep.let{plan->sleepRemainingLabel(plan)?.let{"Sleep timer · $it"}?:"Sleep timer"},RiffIcons.Timer){sleep=true}
            RiffGlassMenuDivider()
            RiffGlassMenuRow("Quit Riff",RiffIcons.Close){onQuit()}
        }
    }
}
