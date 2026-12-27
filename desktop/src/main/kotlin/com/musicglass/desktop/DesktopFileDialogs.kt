package com.musicglass.desktop
import androidx.compose.runtime.staticCompositionLocalOf
import java.awt.*
import java.io.File

internal val LocalDesktopWindow=staticCompositionLocalOf<Window?>{null}
/** Owner, 10 December 2026: a picture's full screen fills the screen with the window itself, as YouTube and the phone do. */
/** Whether a radio station fills the window; its messages then stand at the top, as over the players. */
internal val LocalStationOpen=staticCompositionLocalOf<androidx.compose.runtime.MutableState<Boolean>?>{null}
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

/**
 * H15: Windows' own folder window; Java's was used before. It runs on a thread of its own, as Windows asks, while the
 * window behind keeps drawing. Java's folder window is the fallback if Windows' cannot be opened.
 */
internal fun chooseDesktopFolder(owner:Window?,title:String,start:File?):File? {
    check(EventQueue.isDispatchThread()){"Folder picker must run on the AWT event thread"}
    val window=owner?:java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow?:Frame.getFrames().firstOrNull{it.isShowing}
    val handle=window?.let{runCatching{com.sun.jna.Native.getWindowPointer(it)}.getOrNull()}
    val loop=java.awt.Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
    val answer=java.util.concurrent.atomic.AtomicReference<WindowsFolderPicker.Answer>(WindowsFolderPicker.Answer.Unavailable)
    val done=java.util.concurrent.atomic.AtomicBoolean()
    Thread({
        try{answer.set(WindowsFolderPicker.pick(handle,title,start))}
        finally{done.set(true);EventQueue.invokeLater{loop.exit()}}
    },"folder-picker").apply{isDaemon=true;start()}
    if(!done.get())loop.enter()
    return when(val picked=answer.get()){
        is WindowsFolderPicker.Answer.Folder->picked.file
        WindowsFolderPicker.Answer.Cancelled->null
        WindowsFolderPicker.Answer.Unavailable->{
            val chooser=javax.swing.JFileChooser(start).apply{fileSelectionMode=javax.swing.JFileChooser.DIRECTORIES_ONLY;dialogTitle=title}
            if(chooser.showOpenDialog(window)==javax.swing.JFileChooser.APPROVE_OPTION)chooser.selectedFile else null
        }
    }
}
