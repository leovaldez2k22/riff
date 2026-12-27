package com.musicglass.desktop

import androidx.compose.ui.input.key.*

internal data class KeyCombo(val key:Key,val ctrl:Boolean=false,val shift:Boolean=false,val alt:Boolean=false)
internal data class Shortcut(val id:String,val keys:KeyCombo,val label:String,val whenTyping:Boolean=false)
private const val JUMP="jump-"
internal object ShortcutRegistry {
    /** Feature 15: 1 to 9 jump to that many tenths of the song, and 0 to its start. */
    private val jumps=listOf(Key.Zero,Key.One,Key.Two,Key.Three,Key.Four,Key.Five,Key.Six,Key.Seven,Key.Eight,Key.Nine)
        .mapIndexed{tenths,key->Shortcut(JUMP+tenths,KeyCombo(key),"Seek through the song by tenths")}
    val all=jumps+listOf(
        Shortcut("play",KeyCombo(Key.Spacebar),"Play or pause"),Shortcut("save",KeyCombo(Key.L,ctrl=true),"Like or save locally"),
        Shortcut("next",KeyCombo(Key.DirectionRight,ctrl=true),"Next track"),Shortcut("previous",KeyCombo(Key.DirectionLeft,ctrl=true),"Previous track"),
        Shortcut("commands",KeyCombo(Key.K,ctrl=true),"Find, play or give an order",true),Shortcut("seek-back",KeyCombo(Key.DirectionLeft),"Seek back 5 seconds"),
        Shortcut("seek-forward",KeyCombo(Key.DirectionRight),"Seek forward 5 seconds"),Shortcut("seek-back-far",KeyCombo(Key.DirectionLeft,shift=true),"Seek back 30 seconds"),
        Shortcut("seek-forward-far",KeyCombo(Key.DirectionRight,shift=true),"Seek forward 30 seconds"),
        Shortcut("open",KeyCombo(Key.O,ctrl=true),"Open audio file",true),Shortcut("volume-up",KeyCombo(Key.DirectionUp,ctrl=true),"Volume up 5%"),
        Shortcut("volume-down",KeyCombo(Key.DirectionDown,ctrl=true),"Volume down 5%"),Shortcut("mini",KeyCombo(Key.M,ctrl=true),"Mini player",true),
        Shortcut("mute",KeyCombo(Key.M,ctrl=true,shift=true),"Mute or restore volume"),Shortcut("settings",KeyCombo(Key.Comma,ctrl=true),"Settings",true),
        Shortcut("shuffle",KeyCombo(Key.S,ctrl=true),"Toggle shuffle"),Shortcut("quit",KeyCombo(Key.Q,ctrl=true),"Quit",true),
        Shortcut("repeat",KeyCombo(Key.R,ctrl=true),"Cycle repeat"),Shortcut("back",KeyCombo(Key.DirectionLeft,alt=true),"Back",true),
        Shortcut("forward",KeyCombo(Key.DirectionRight,alt=true),"Forward",true),Shortcut("queue",KeyCombo(Key.J,ctrl=true),"Toggle queue"),
        Shortcut("escape",KeyCombo(Key.Escape),"Close overlay, then back",true),Shortcut("lyrics",KeyCombo(Key.L,ctrl=true,shift=true),"Toggle lyrics"),
        Shortcut("lyrics-offset-down",KeyCombo(Key.LeftBracket,alt=true),"Decrease lyric offset by 0.1s"),Shortcut("lyrics-offset-up",KeyCombo(Key.RightBracket,alt=true),"Increase lyric offset by 0.1s"),
        Shortcut("replay-peak",KeyCombo(Key.R,ctrl=true,alt=true),"Jump to most replayed"),
        Shortcut("refresh",KeyCombo(Key.F5),"Refresh"),
        Shortcut("search",KeyCombo(Key.F,ctrl=true),"Search",true),
        Shortcut("search-slash",KeyCombo(Key.Slash),"Search"),
        Shortcut("help",KeyCombo(Key.F1),"Keyboard shortcuts",true)
    )
    fun find(keys:KeyCombo,typing:Boolean)=all.firstOrNull{it.keys==keys&&(!typing||it.whenTyping)}
    /** One help row per action, its combinations together: "Search  Ctrl+F, /". */
    fun helpRows():List<Pair<String, String>> = all.groupBy{it.label}.map{(label,rows)->label to if(rows.first().id.startsWith(JUMP))"0 to 9" else rows.joinToString(", "){describe(it)}}+("Repeat a part of the song" to "Shift+drag the seek line")
    fun describe(shortcut:Shortcut):String=buildList {
        if(shortcut.keys.ctrl)add("Ctrl");if(shortcut.keys.alt)add("Alt");if(shortcut.keys.shift)add("Shift")
        add(when(shortcut.keys.key){Key.DirectionLeft->"Left";Key.DirectionRight->"Right";Key.DirectionUp->"Up";Key.DirectionDown->"Down";Key.Spacebar->"Space";Key.Escape->"Esc";Key.Comma->",";Key.Slash->"/";Key.LeftBracket->"[";Key.RightBracket->"]";else->shortcut.keys.key.toString().removePrefix("Key: ")})
    }.joinToString("+")
    fun match(event:KeyEvent,typing:Boolean):Shortcut?=if(event.type!=KeyEventType.KeyDown)null else find(KeyCombo(event.key,event.isCtrlPressed,event.isShiftPressed,event.isAltPressed),typing)
    fun execute(id:String,s:HostSnapshot,position:Long,dispatch:(DesktopCommand)->Unit,onSearch:()->Unit={},onOpen:()->Unit={},onQuit:()->Unit={dispatch(DesktopCommand.Quit)},onHelp:()->Unit={},onCommands:()->Unit=onSearch):Boolean {
        fun seek(delta:Long)=dispatch(DesktopCommand.SeekTo((position+delta).coerceIn(0,s.currentTrack.durationMs.coerceAtLeast(0))))
        if(id.startsWith(JUMP)){
            val song=s.asPresented().currentTrack
            if(song.durationMs<=0||song.isLive)return false
            dispatch(DesktopCommand.SeekTo(song.durationMs*id.removePrefix(JUMP).toInt()/10));return true
        }
        when(id) {
            "lyrics-offset-down","lyrics-offset-up"->{val loaded=s.lyricsState as? LyricsLoadState.Loaded?:return false;if(s.lyricsTrackId!=s.currentTrack.id||s.lyricsTrackScope!=s.currentTrack.scope)return false;dispatch(lyricsNudgeCommand(s.currentTrack,loaded,if(id=="lyrics-offset-up")100 else -100))}
            "replay-peak"->{val peak=s.replayTarget()?:return false;dispatch(DesktopCommand.JumpToReplayPeak(peak))}
            "refresh"->dispatch(DesktopCommand.RefreshPage)
            "play"->dispatch(DesktopCommand.TogglePlayPause);"save"->dispatch(if(canLikeOnAccount(s.currentTrack,s)&&s.accountToken!=null)DesktopCommand.AccountWrite(AccountWriteAction.Like(s.currentTrack,s.accountLikes[s.currentTrack.accountVideoId()]!=true,s.accountToken))else if(s.currentTrack.scope.startsWith("account_"))DesktopCommand.SetRoute(WorkspaceRoute.Account)else DesktopCommand.ToggleSavedTrack(s.currentTrack))
            "next"->dispatch(DesktopCommand.NextTrack);"previous"->dispatch(DesktopCommand.PreviousTrack)
            "commands"->onCommands();"search"->onSearch();"search-slash"->onSearch();"open"->onOpen();"quit"->onQuit();"help"->onHelp()
            "seek-back"->seek(-SEEK_STEP_MS);"seek-forward"->seek(SEEK_STEP_MS);"seek-back-far"->seek(-SEEK_FAR_MS);"seek-forward-far"->seek(SEEK_FAR_MS)
            "volume-up"->{
                val current = s.remotePhoneOutput()?.now?.volume?.takeIf { it >= 0f } ?: s.volume
                dispatch(DesktopCommand.SetVolume((current+.05f).coerceAtMost(1f)))
            }
            "volume-down"->{
                val current = s.remotePhoneOutput()?.now?.volume?.takeIf { it >= 0f } ?: s.volume
                dispatch(DesktopCommand.SetVolume((current-.05f).coerceAtLeast(0f)))
            }
            "mute"->{
                val current = s.remotePhoneOutput()?.now?.volume?.takeIf { it >= 0f } ?: s.volume
                dispatch(DesktopCommand.SetVolume(if(current>0)0f else .8f))
            }
            "mini"->dispatch(DesktopCommand.SetWindowMode(if(s.windowMode==WindowMode.Main)WindowMode.MiniCompact else WindowMode.Main))
            "settings"->dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings));"shuffle"->dispatch(DesktopCommand.ToggleShuffle)
            "repeat"->dispatch(DesktopCommand.ToggleRepeat);"queue"->dispatch(DesktopCommand.ToggleInspector(InspectorTab.Queue));"lyrics"->dispatch(DesktopCommand.ToggleInspector(InspectorTab.Lyrics))
            "back"->if(s.canNavigateBack)dispatch(DesktopCommand.NavigateBack)else return false
            "forward"->if(s.canNavigateForward)dispatch(DesktopCommand.NavigateForward)else return false
            "escape"->when {
                s.loopPart!=null->dispatch(DesktopCommand.StopLoop)
                s.notificationMessage!=null->dispatch(DesktopCommand.DismissNotification())
                s.inspectorTab!=InspectorTab.None->dispatch(DesktopCommand.ToggleInspector(s.inspectorTab))
                s.canNavigateBack->dispatch(DesktopCommand.NavigateBack)
                s.currentRoute==WorkspaceRoute.Discover->dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home))
                else->return false
            }
            else->return false
        }
        return true
    }
}
