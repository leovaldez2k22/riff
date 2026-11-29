package com.musicglass.desktop

import com.sun.jna.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import java.io.File
import java.net.URI
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal val musicSignInDomains=listOf("youtube.com","google.com","googleusercontent.com","gstatic.com")+googleCountryDomains
internal fun allowedMusicSignInUrl(text:String):Boolean=runCatching {
    require(text.length<=8192);val u=URI(text);val h=u.host?.lowercase(java.util.Locale.ROOT)?:return false
    u.scheme=="https"&&u.userInfo==null&&u.port in setOf(-1,443)&&musicSignInDomains.any{h==it||h.endsWith(".$it")}
}.getOrDefault(false)
internal fun musicSignInStartUrl(changing:Boolean):String {
    val handoff="https://music.youtube.com/signin?action_handle_signin=true&app=desktop&next=%2F"
    return "https://accounts.google.com/${if(changing)"AccountChooser"else"ServiceLogin"}?service=youtube&continue="+java.net.URLEncoder.encode(handoff,Charsets.UTF_8)
}
/** True for Google's own account pages (any listed country host), where the owner chooses or signs in. */
internal fun googleAccountsPage(text:String):Boolean=runCatching {
    val u=URI(text);val h=u.host?.lowercase(java.util.Locale.ROOT)?:return false
    u.scheme=="https"&&u.userInfo==null&&(h=="accounts.google.com"||googleCountryDomains.any{h=="accounts.$it"})
}.getOrDefault(false)
/**
 * Android SignInFlow.shouldVerifyFinishedSignIn (Q18-013): sign-in finishes by itself once Google hands back to
 * YouTube Music's home page. When changing account a cached Google session must not finish it silently: only after
 * Google's own page loaded in this attempt. Otherwise Continue to Riff ([DesktopAccountRuntime.finish]) stays the way on.
 */
internal fun shouldFinishMusicSignIn(text:String,changingAccount:Boolean,choseOnGoogle:Boolean):Boolean=runCatching {
    val u=URI(text)
    (!changingAccount||choseOnGoogle)&&u.scheme=="https"&&u.userInfo==null&&u.host=="music.youtube.com"&&u.port in setOf(-1,443)&&u.rawPath.orEmpty() in setOf("","/")
}.getOrDefault(false)
internal fun selectedMusicAccount(text:String):String?=runCatching {
    val u=URI(text);if(u.scheme!="https"||u.userInfo!=null||u.host !in setOf("music.youtube.com","www.youtube.com"))return null
    val values=u.rawQuery.orEmpty().split('&').filter{it.substringBefore('=')=="authuser"}.map{java.net.URLDecoder.decode(it.substringAfter('=',""),Charsets.UTF_8)}
    values.singleOrNull()?.takeIf{it.matches(Regex("[0-9]{1,2}"))&&it.toInt() in 0..31}
}.getOrNull()
internal fun browserMusicCandidate(payload:String,selected:String?):MusicSession?=runCatching {
    require(payload.toByteArray().size<=65536);val o=Json.parseToJsonElement(payload).jsonObject
    val source=URI(o.getValue("source").jsonPrimitive.content);require(source.scheme=="https"&&source.host=="music.youtube.com"&&source.userInfo==null&&source.port in setOf(-1,443))
    val raw=o.getValue("config");val config=if(raw is JsonPrimitive)Json.parseToJsonElement(raw.content).jsonObject else raw.jsonObject
    val index=config.getValue("a").jsonPrimitive.content;require(selected==null||selected==index)
    val sync=config.getValue("d").jsonPrimitive.content.substringBefore("||").trim()
    MusicSession(o.getValue("cookie").jsonPrimitive.content,config["v"]?.jsonPrimitive?.contentOrNull,sync,index)
}.getOrNull()
internal sealed interface MusicBrowserEvent {
    class Navigation(val url:String):MusicBrowserEvent
    class Loaded(val url:String):MusicBrowserEvent
    data class Failed(val reason:String):MusicBrowserEvent
    data object Closed:MusicBrowserEvent
}
internal interface MusicBrowserAttempt {
    suspend fun nextCandidate():MusicSession
    fun capture()
    suspend fun stop()
}
internal interface MusicSignInBrowser:AutoCloseable {
    val available:Boolean
    fun open(owner:Long,changingAccount:Boolean,event:(MusicBrowserEvent)->Unit):MusicBrowserAttempt
    suspend fun clearData()
}
/** Deletes only this Riff instance's owned browser folder, never another browser's profile. */
internal suspend fun clearOwnedMusicBrowserData(directory:File) {
    val base=directory.canonicalFile.toPath();val target=File(directory,"webview2-profile").canonicalFile.toPath()
    require(target.parent==base)
    if(!Files.exists(target))return
    val realBase=base.toRealPath();require(target.toRealPath().startsWith(realBase))
    var failure:Exception?=null
    repeat(30){
        try{Files.walkFileTree(target,object:SimpleFileVisitor<Path>(){
            override fun preVisitDirectory(dir:Path,attrs:BasicFileAttributes):FileVisitResult{require(dir.toRealPath().startsWith(realBase));return FileVisitResult.CONTINUE}
            override fun visitFile(file:Path,attrs:BasicFileAttributes):FileVisitResult{require(file.toRealPath().startsWith(realBase));Files.delete(file);return FileVisitResult.CONTINUE}
            override fun postVisitDirectory(dir:Path,error:java.io.IOException?):FileVisitResult{if(error!=null)throw error;Files.delete(dir);return FileVisitResult.CONTINUE}
        });return}catch(e:Exception){failure=e;delay(100)}
    }
    throw java.io.IOException("Riff could not clear its browser data",failure)
}
internal class NativeMusicSignInBrowser(private val directory:File):MusicSignInBrowser {
    private interface Api:Library {
        fun riff_webview_available(loader:WString):Int
        fun riff_webview_begin(loader:WString,folder:WString,url:WString,owner:Pointer,callback:BrowserCallback):Long
        fun riff_webview_capture(id:Long)
        fun riff_webview_close(id:Long)
    }
    private interface BrowserCallback:Callback {fun invoke(kind:Int,data:WString?):Int}
    private val nativeDirectory=File(System.getProperty("riff.windows.native.dir")?:System.getProperty("riff.native.dir")?:"desktop/build/native").absoluteFile
    private val loader=File(nativeDirectory,"WebView2Loader.dll")
    private val api by lazy {check(loader.isFile&&java.security.MessageDigest.getInstance("SHA-256").digest(loader.readBytes()).joinToString(""){"%02x".format(it)}=="8427b1fc58ec707813e5c0a51eb5d69397bb333250a7b891be4d3b123f1e0f1c");Native.load(File(nativeDirectory,"riff_webview.dll").path,Api::class.java)}
    override val available get()=DesktopOs.isWindows&&!java.awt.GraphicsEnvironment.isHeadless()&&runCatching{api.riff_webview_available(WString(loader.path))==1}.getOrDefault(false)
    private val current=AtomicReference<Attempt?>()
    private inner class Attempt(owner:Long,changing:Boolean,private val event:(MusicBrowserEvent)->Unit):MusicBrowserAttempt {
        private val candidates=Channel<MusicSession>(1);private val closed=CompletableDeferred<Unit>();private val closing=AtomicBoolean()
        private var selected:String?=null
        private val callback=object:BrowserCallback {
            override fun invoke(kind:Int,data:WString?):Int {
                val text=data?.toString().orEmpty()
                try{when(kind){
                    1->{if(!allowedMusicSignInUrl(text))return 0;selectedMusicAccount(text)?.let{selected=it};event(MusicBrowserEvent.Navigation(text));return 1}
                    2->event(MusicBrowserEvent.Loaded(text))
                    3->{val candidate=browserMusicCandidate(text,selected);if(candidate!=null)candidates.trySend(candidate)else event(MusicBrowserEvent.Failed("The selected Music account could not be confirmed. Finish setup, then try Continue to Riff."))}
                    4->event(MusicBrowserEvent.Failed(if(text=="navigation_failed")"Google’s page did not load. Try again."else if(text=="startup_failed")"The sign-in browser could not start."else"Finish Google setup, then try Continue to Riff."))
                    5->{candidates.close();closed.complete(Unit);current.compareAndSet(this@Attempt,null);if(!closing.get())event(MusicBrowserEvent.Closed)}
                }}catch(_:Exception){return 0}
                return 0
            }
        }
        private val id=api.riff_webview_begin(WString(loader.path),WString(File(directory,"webview2-profile").absolutePath),WString(musicSignInStartUrl(changing)),Pointer(owner),callback)
        init{check(id!=0L){"The sign-in browser could not start"}}
        override suspend fun nextCandidate()=candidates.receive()
        override fun capture(){api.riff_webview_capture(id)}
        override suspend fun stop(){closing.set(true);if(!closed.isCompleted){api.riff_webview_close(id);withTimeout(10000){closed.await()}};current.compareAndSet(this,null)}
        fun requestClose(){closing.set(true);api.riff_webview_close(id)}
    }
    override fun open(owner:Long,changingAccount:Boolean,event:(MusicBrowserEvent)->Unit):MusicBrowserAttempt {
        check(!java.awt.GraphicsEnvironment.isHeadless()&&owner!=0L&&available){"A real Riff window and the WebView2 Runtime are required"}
        check(current.get()==null){"A sign-in attempt is already open"}
        return Attempt(owner,changingAccount,event).also{current.set(it)}
    }
    override suspend fun clearData(){current.get()?.stop();clearOwnedMusicBrowserData(directory)}
    override fun close(){current.get()?.requestClose()}
}
