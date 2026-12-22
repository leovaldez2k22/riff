package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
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
            LocalDesktopWindow provides window,LocalGlassStyle provides desktopGlassStyle(state.glassQuality,state.glassIntensity,frosted=false,frost=ShownFrost)) {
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

/** H6: where the mini player's menu goes: under its button, or above it near the foot of the screen, always on the screen. */
internal fun miniMenuPosition(button:Rectangle,work:Rectangle,width:Int,height:Int):Point {
    val below=button.y+button.height
    val y=if(below+height<=work.y+work.height)below else button.y-height
    return Point((button.x+button.width-width).coerceIn(work.x,(work.x+work.width-width).coerceAtLeast(work.x)),
        y.coerceIn(work.y,(work.y+work.height-height).coerceAtLeast(work.y)))
}

/** H6 (23 December 2026): the mini player's song menu in a window of its own, as the tray's; its dialogs open inside it. */
@Composable internal fun MiniMenuWindow(host:DesktopHost,owner:java.awt.Window,anchor:androidx.compose.ui.geometry.Rect?,song:SongItem,
    onDismiss:()->Unit,onRestoreMain:()->Unit) {
    val state=host.snapshot
    val position=remember(owner,anchor) {
        val config=owner.graphicsConfiguration
        val insets=java.awt.Toolkit.getDefaultToolkit().getScreenInsets(config)
        val bounds=config.bounds
        val scale=config.defaultTransform.scaleX.coerceAtLeast(.5)
        val at=owner.locationOnScreen
        val button=if(anchor==null)Rectangle(at.x,at.y,owner.width,owner.height)else Rectangle(at.x+(anchor.left/scale).toInt(),at.y+(anchor.top/scale).toInt(),
            (anchor.width/scale).toInt(),(anchor.height/scale).toInt())
        miniMenuPosition(button,Rectangle(bounds.x+insets.left,bounds.y+insets.top,bounds.width-insets.left-insets.right,bounds.height-insets.top-insets.bottom),
            RiffRevamp.miniMenuWidth.value.toInt(),RiffRevamp.miniMenuHeight.value.toInt())
    }
    val windowState=rememberWindowState(position=WindowPosition.Absolute(position.x.dp,position.y.dp),
        size=androidx.compose.ui.unit.DpSize(RiffRevamp.miniMenuWidth,RiffRevamp.miniMenuHeight))
    Window(onCloseRequest=onDismiss,state=windowState,undecorated=true,transparent=true,resizable=false,
        alwaysOnTop=true,title="Song options",onPreviewKeyEvent={event->
            if(event.type==KeyEventType.KeyDown&&event.key==Key.Escape){onDismiss();true}else false
        }) {
        val dismiss by rememberUpdatedState(onDismiss)
        DisposableEffect(window) {
            val listener=object:WindowAdapter(){override fun windowLostFocus(event:WindowEvent){if(event.oppositeWindow==null||event.oppositeWindow.owner!==window)dismiss()}}
            window.addWindowFocusListener(listener)
            onDispose{window.removeWindowFocusListener(listener)}
        }
        CompositionLocalProvider(LocalDesktopHost provides host,LocalArtworkRepository provides host.artworkRepository,
            LocalDesktopWindow provides window,LocalGlassStyle provides desktopGlassStyle(state.glassQuality,state.glassIntensity,frosted=false,frost=ShownFrost)) {
            RiffTheme(state.reducedMotion,motionPaceFrom(state.motionPace)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(RiffMenu.corner))) {
                    val glow=remember { mutableStateOf(LivingGlow(plumGlow,RiffOpacity.opaque)) }
                    RiffShellSurface({song},state.glassQuality,glow) {
                        MiniMenuContent(song,host::dispatch,onDismiss,onRestoreMain)
                    }
                }
            }
        }
    }
}

/** The menu's rows; one that opens a dialog shows it here, with a way back. */
@Composable internal fun MiniMenuContent(song:SongItem,dispatch:HostCommandSink,onDismiss:()->Unit,onRestoreMain:()->Unit) {
    var sheet by remember{mutableStateOf<String?>(null)}
    var adding by remember{mutableStateOf(false)}
    val copyLink=rememberSongLinkCopy(dispatch)
    val sleep=collectHostSlice<String?>(null){sleepRemainingLabel(it.sleep)}
    val stats=collectHostSlice(true){it.showStatsForNerds}
    // A row closes the menu first and then opens its dialog; here the dialog takes the rows' place instead.
    var stay by remember{mutableStateOf(false)}
    Column(Modifier.fillMaxSize().riffVerticalScroll(rememberScrollState()).padding(vertical=RiffGlassRoles.menuPadding)) {
        val open=sheet
        if(open==null)PlayerSongMenuRows(song,dispatch,null,sleep,stats,copyLink,
            onDismissMenu={javax.swing.SwingUtilities.invokeLater{if(!stay)onDismiss();stay=false}},onNavigateAway=onRestoreMain,
            onSheet={stay=true;sheet=it},onAddTo={stay=true;adding=true})
        else {
            RiffGlassMenuRow(playerSheetTitle(open),RiffIcons.Back,compact=true){sheet=null}
            PlayerSheetBody(open,song,null,dispatch)
        }
    }
    if(adding)PlaylistChooser(song,{adding=false;onDismiss()},dispatch)
}

/** Also rendered by the headless gallery: live song, transport controls, actions, and sleep choices. */
@Composable internal fun RiffTrayContent(state:HostSnapshot,dispatch:HostCommandSink,onOpen:()->Unit,onQuit:()->Unit,onMini:()->Unit={dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact))}) {
    var sleep by remember{mutableStateOf(false)}
    // T11.2: the two-tone output shape and the queue's next song, read from the snapshot the tray already has.
    val outputKind = activeOutputKind(state)
    val upNext = upNextEntries(state,2)
    val pins = state.speedDialPins.take(3)
    val owner = state.accountToken?.scope ?: com.musicglass.data.Scopes.GUEST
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
                    // T11.2: one compact Up Next line, no extra row when the queue has nothing after this song.
                    upNext.firstOrNull()?.let{entry->
                        RiffText("Up next \u00b7 ${entry.song.title}",color=RiffColors.muted,style=RiffText.subtitle,
                            modifier=Modifier.testTag("tray_up_next"))
                    }
                }
                OutputDeviceGlyph(outputKind,Modifier.size(RiffSpace.icon).testTag("tray_output"),
                    tint=RiffColors.muted)
            }
            // T11.2: quick Speed Dial jumps, only when the listener has pinned any; plain tinted pills, no new blur layer.
            if(pins.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=RiffSpace.block)
                    .testTag("tray_speed_dial"),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),
                    verticalAlignment=Alignment.CenterVertically) {
                    RiffText("Speed dial",color=RiffColors.muted,style=RiffText.subtitle)
                    pins.forEach{card->
                        Box(Modifier.height(TrayChip).clip(RoundedCornerShape(RiffRadius.pill))
                            .background(RiffColors.white.copy(alpha=RiffOpacity.selected))
                            .riffClickable(label="Play ${card.title} from Speed dial",hover=HoverKind.Row){
                                playSpeedDialCard(card,owner,dispatch)
                            }.padding(horizontal=RiffSpace.item),contentAlignment=Alignment.Center) {
                            RiffText(card.title,style=RiffText.subtitle)
                        }
                    }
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

private val TrayChip = Riff050.Tray.chip
