package com.musicglass.desktop
import androidx.compose.runtime.staticCompositionLocalOf
import java.awt.*
import java.io.File

internal val LocalDesktopWindow=staticCompositionLocalOf<Window?>{null}
/** Owner, 10 December 2026: a picture's full screen fills the screen with the window itself, as YouTube and the phone do. */
internal val LocalWindowFullScreen=staticCompositionLocalOf<(Boolean)->Unit>{{}}
/** A real native save dialog owned by this Compose window, not Swing's unrelated shared hidden frame. */
internal fun chooseDesktopSaveFile(owner:Window?,title:String,filename:String):File?{
    check(EventQueue.isDispatchThread()){"File picker must run on the AWT event thread"}
    val dialog=when(owner){
        is Frame->FileDialog(owner,title,FileDialog.SAVE)
        is Dialog->FileDialog(owner,title,FileDialog.SAVE)
        else->error("The application window is unavailable")
    }
    return try{dialog.file=filename;dialog.isAlwaysOnTop=true;dialog.isVisible=true;dialog.files.firstOrNull()}finally{dialog.dispose()}
}

internal fun chooseDesktopM4aFile(owner:Window?,filename:String):File?=chooseDesktopSaveFile(owner,"Export as M4A",filename)

/** Open picker is invoked only by the owner; tests inject a chooser and never create a dialog. */
internal fun chooseDesktopOpenFile(owner:Window?,title:String,pattern:String="*.jsonl"):File? {
    check(EventQueue.isDispatchThread())
    val dialog=when(owner){is Frame->FileDialog(owner,title,FileDialog.LOAD);is Dialog->FileDialog(owner,title,FileDialog.LOAD);else->error("The application window is unavailable")}
    return try{dialog.file=pattern;dialog.isVisible=true;dialog.files.firstOrNull()}finally{dialog.dispose()}
}
