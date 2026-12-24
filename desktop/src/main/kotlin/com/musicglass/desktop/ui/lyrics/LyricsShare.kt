@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.*
import java.awt.EventQueue
import java.awt.Window
import java.awt.datatransfer.*
import java.io.File
import javax.imageio.ImageIO
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val LYRIC_SHARE_MAX_LINES=5
internal enum class LyricCardLook{Cover,Dark,Pink,Aurora}
internal fun lyricShareText(line:LyricLine):String?=line.text.trim().ifBlank{line.backing?.text?.trim().orEmpty()}.takeIf{it.isNotBlank()&&!line.gap}
internal fun lyricShareSelection(anchor:Int,tapped:Int,lineCount:Int,max:Int=LYRIC_SHARE_MAX_LINES):IntRange {
    require(lineCount>0&&max in 1..LYRIC_SHARE_MAX_LINES)
    val safeAnchor=anchor.coerceIn(0,lineCount-1)
    val target=tapped.coerceIn(0,lineCount-1)
    return if(target>=safeAnchor)safeAnchor..minOf(target,safeAnchor+max-1)else maxOf(target,safeAnchor-max+1)..safeAnchor
}
@Composable internal fun LyricsShareCard(lines:List<String>,track:SongItem,look:LyricCardLook,modifier:Modifier=Modifier){
    val colors=when(look){
        LyricCardLook.Cover->listOf(androidx.compose.ui.graphics.lerp(track.dominantColor,Color.Black,.55f),RiffLyricCard.coverShade)
        LyricCardLook.Dark->listOf(RiffLyricCard.ink,RiffLyricCard.night)
        LyricCardLook.Pink->listOf(RiffLyricCard.pinkTop,RiffLyricCard.pinkBottom)
        LyricCardLook.Aurora->listOf(RiffLyricCard.auroraBlue,RiffLyricCard.auroraPink,RiffLyricCard.ink)
    }
    val ink=if(look==LyricCardLook.Pink)RiffLyricCard.ink else Color.White
    Column(modifier.background(Brush.linearGradient(colors)).padding(RiffLyricCard.pad),verticalArrangement=Arrangement.SpaceBetween){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){RiffIcon(RiffIcons.Logo,tint=ink,modifier=Modifier.size(RiffLyricCard.pad));RiffText("Riff",style=RiffText.headline.copy(fontSize=RiffLyricCard.brand),color=ink)}
        Column(verticalArrangement=Arrangement.spacedBy(RiffLyricCard.gap)){lines.forEach{RiffText(it,style=RiffText.headline.copy(fontSize=if(lines.sumOf{it.length}>320)RiffLyrics.backing else RiffLyricCard.text,lineHeight=if(lines.sumOf{it.length}>320)RiffLyrics.backingLine else RiffLyricCard.textLine),color=ink,maxLines=20)}}
        Column{RiffText(track.title,style=RiffText.rowTitle,color=ink,maxLines=2);RiffText(track.artist,style=RiffText.body,color=ink.copy(alpha=RiffLyricCard.softAlpha),maxLines=2)}
    }
}
private val lyricsImageDispatcher=java.util.concurrent.Executors.newSingleThreadExecutor{task->Thread(task,"RiffLyricsImage").apply{isDaemon=true}}.asCoroutineDispatcher()
/** Scene creation, composition, raster and disposal all stay on one owner thread. */
internal suspend fun renderShareImage(lines:List<LyricLine>,track:SongItem,style:LyricCardLook,directory:File=File(DesktopPaths.root,"shared-lyrics")):File=withContext(lyricsImageDispatcher){
    val text=lines.mapNotNull(::lyricShareText)
    require(text.size in 1..LYRIC_SHARE_MAX_LINES&&text.all{it.length<=300}&&text.sumOf{it.length}<=1500){"Choose up to five short lyric lines"}
    directory.mkdirs();check(directory.isDirectory)
    val height=if(text.sumOf{it.length}>320)maxOf(1080,300+text.sumOf{((it.codePointCount(0,it.length)+39)/40)*27}+72)else 1080
    val scene=ImageComposeScene(1080,height,Density(1f),coroutineContext.minusKey(MonotonicFrameClock)){RiffTheme(true){LyricsShareCard(text,track,style,Modifier.fillMaxSize())}}
    val bytes=try{repeat(5){yield();scene.render(System.nanoTime()).close()};scene.render(System.nanoTime()).use{image->checkNotNull(image.encodeToData()).use{it.bytes}}}finally{scene.close()}
    ensureActive()
    val file=File(directory,"riff-lyrics-${java.util.UUID.randomUUID()}.png")
    try{file.writeBytes(bytes)}catch(error:Throwable){file.delete();throw error}
    val parent=directory.canonicalFile
    directory.listFiles()?.filter{it.isFile&&it.name.startsWith("riff-lyrics-")&&it.extension=="png"&&it.canonicalFile.parentFile==parent}?.sortedByDescending{it.lastModified()}?.drop(12)?.forEach{it.delete()}
    file
}
internal class LyricImageTransferable(private val image:java.awt.Image):Transferable {
    override fun getTransferDataFlavors()=arrayOf(DataFlavor.imageFlavor)
    override fun isDataFlavorSupported(flavor:DataFlavor)=flavor==DataFlavor.imageFlavor
    override fun getTransferData(flavor:DataFlavor):Any {if(!isDataFlavorSupported(flavor))throw UnsupportedFlavorException(flavor);return image}
}
/*
 * Audit W14 (22 November 2026): Copy decoded the card, and Save read and wrote it, on the window's event thread, so a slow
 * drive froze the window. The event thread now only shows the picker and hands the clipboard its image; the decode and
 * the file copy run on a worker.
 */
internal interface LyricsShareActions {
    fun copy(file:File)
    fun save(file:File,suggested:String):Boolean
    /** Off the event thread: the card decoded for the clipboard. */
    fun prepareCopy(file:File):Any?=null
    /** On the event thread: hands [prepared] to the clipboard; false when this implementation has no such step. */
    fun copyPrepared(prepared:Any?):Boolean=false
    /** On the event thread: the destination chosen, or null when cancelled; null too when [save] does it all. */
    fun chooseSave(suggested:String):File?=null
}
internal val LocalLyricsShareDirectory=staticCompositionLocalOf<File?>{null}
internal val LocalLyricsShareActions=staticCompositionLocalOf<LyricsShareActions?>{null}
internal class AwtLyricsShareActions(private val owner:Window?):LyricsShareActions {
    override fun copy(file:File){check(EventQueue.isDispatchThread());val image=checkNotNull(ImageIO.read(file));java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(LyricImageTransferable(image),null)}
    override fun prepareCopy(file:File):Any?=checkNotNull(ImageIO.read(file))
    override fun copyPrepared(prepared:Any?):Boolean{check(EventQueue.isDispatchThread());java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(LyricImageTransferable(prepared as java.awt.Image),null);return true}
    override fun chooseSave(suggested:String):File?{check(EventQueue.isDispatchThread());return chooseDesktopSaveFile(owner,"Save lyric image",suggested)}
    override fun save(file:File,suggested:String):Boolean {
        check(EventQueue.isDispatchThread())
        val target=chooseDesktopSaveFile(owner,"Save lyric image",suggested)?:return false
        DesktopEncoreExport.writeBytes(target,file.readBytes(),replace=false)
        return true
    }
}
private suspend fun <T> onLyricsAwt(action:()->T):T=suspendCancellableCoroutine{continuation->EventQueue.invokeLater{if(continuation.isActive)try{continuation.resume(action())}catch(error:Exception){continuation.resumeWithException(error)}}}
@Composable internal fun LyricsShareTools(lines:List<LyricLine>,track:SongItem,onDismiss:()->Unit){
    val directory=LocalLyricsShareDirectory.current?:File(DesktopPaths.root,"shared-lyrics")
    val clipboard=androidx.compose.ui.platform.LocalClipboardManager.current
    var look by remember{mutableStateOf(LyricCardLook.Cover)};var status by remember{mutableStateOf<String?>(null)};var busy by remember{mutableStateOf(false)}
    var preview by remember{mutableStateOf<ImageBitmap?>(null)}
    LaunchedEffect(lines,track.id,look){try{val file=renderShareImage(lines,track,look,directory);preview=withContext(Dispatchers.IO){file.inputStream().use{loadImageBitmap(it)}}}catch(cancel:CancellationException){throw cancel}catch(_:Exception){status="The selected lines are too long for a card"}}
    val scope=rememberCoroutineScope();val owner=LocalDesktopWindow.current;val actions=LocalLyricsShareActions.current?:remember(owner){AwtLyricsShareActions(owner)}
    fun export(copy:Boolean){if(busy)return;busy=true;scope.launch{try{
        val file=renderShareImage(lines,track,look,directory)
        val suggested="Riff lyrics ${track.title.filter{it.isLetterOrDigit()||it==' '}.take(40)}.png"
        val success=if(copy){
            val prepared=withContext(Dispatchers.IO){actions.prepareCopy(file)}
            onLyricsAwt{if(!actions.copyPrepared(prepared))actions.copy(file);true}
        }else if(actions is AwtLyricsShareActions){
            val target=onLyricsAwt{actions.chooseSave(suggested)}
            if(target==null)false else{withContext(Dispatchers.IO){DesktopEncoreExport.writeBytes(freeFile(target),file.readBytes(),replace=false)};true}
        }else onLyricsAwt{actions.save(file,suggested)}
        status=if(!success)"Save cancelled"else if(copy)"Image copied"else "Image saved"
    }catch(cancel:CancellationException){throw cancel}catch(error:Exception){status=if(error is IllegalArgumentException)"Choose up to five lines with no more than 300 characters each."else if(error.message?.contains("already exists")==true)"That file exists. Choose a new filename."else if(copy)"Could not copy image. Try again."else "Could not save image. Choose another location."}finally{busy=false}}}
    Popup(alignment=Alignment.Center,onDismissRequest={if(!busy)onDismiss()},properties=PopupProperties(focusable=true)){
        Column(Modifier.comesAndGoes(sheet=true).widthIn(max=RiffDesktop.dialogWidth).riffGlass(RiffGlassRole.Popup,RoundedCornerShape(RiffLyrics.cardCorner)).padding(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffLyrics.sheetGap)){
            RiffText("Share lyrics",style=RiffText.sectionHeading)
            preview?.let{Image(it,"Lyric card preview",Modifier.fillMaxWidth().height(RiffLyricCard.previewHeight),contentScale=ContentScale.Fit)}
            Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){LyricCardLook.entries.forEach{value->RiffChip(value.name,value==look,{if(!busy)look=value})}}
            Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){RiffButton(if(busy)"Preparing image…"else "Copy image",{export(true)});RiffButton("Copy text",{status=try{clipboard.setText(androidx.compose.ui.text.AnnotatedString(lyricsText(lines,null)));"Text copied"}catch(_:Exception){"Could not copy the text. Try again."}});RiffButton("Save as…",{export(false)});RiffButton("Done",{if(!busy)onDismiss()},emphasis=ButtonEmphasis.Primary)}
            status?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
        }
    }
}
