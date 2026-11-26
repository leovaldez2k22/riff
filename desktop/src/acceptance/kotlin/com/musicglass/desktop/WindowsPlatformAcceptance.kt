package com.musicglass.desktop

import com.sun.jna.*
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*

/** Real WinRT/Win32 component acceptance. Hidden windows only; no player, sink, or audible output. */
object WindowsPlatformAcceptance {
    private interface Diagnostics:Library {fun rw_session_count():Int;fun rw_handle_count():Int;fun rw_instance_forward(scope:WString,bytes:ByteArray,size:Int):Int}
    @JvmStatic fun main(rawArgs:Array<String>)=runBlocking {
        val args=WindowsLaunchArguments.recover(rawArgs)
        if(args.firstOrNull()=="--instance-primary") {
            val directory=File(args[1]);val primary=checkNotNull(SingleInstance.acquire(directory,emptyList()))
            try {File(args[2]).writeText("ready");val received=withTimeout(25000){primary.incoming.first()}
                File(args[3]).writeText(JsonArray(received.map(::JsonPrimitive)).toString())
            }finally {primary.close()}
            return@runBlocking
        }
        if(args.firstOrNull()=="--instance-hold") {
            checkNotNull(SingleInstance.acquire(File(args[1]),emptyList())).use {File(args[2]).writeText("ready");delay(25000)}
            return@runBlocking
        }
        if(args.firstOrNull()=="--instance-race") {
            val instance=SingleInstance.acquire(File(args[1]),listOf(args[3]))
            if(instance==null)File(args[2]).writeText("secondary")
            else instance.use {check(withTimeout(25000){it.incoming.first()}==listOf(args[3]));File(args[2]).writeText("primary")}
            return@runBlocking
        }
        if(args.firstOrNull()=="--instance-secondary") {
            check(SingleInstance.acquire(File(args[1]),args.drop(2))==null);return@runBlocking
        }
        val output=File(args.single()).apply{mkdirs()}
        val diagnostics=Native.load(File(System.getProperty("riff.native.dir"),"riff_windows.dll").absolutePath,Diagnostics::class.java)
        val title="Riff Windows component ${UUID.randomUUID()}"
        val requests=CopyOnWriteArrayList<MediaRequest>()
        val art=File(output,"observer-art.png");ImageIO.write(WindowsTrayAdapter.launcherImage(),"png",art)
        val window=WindowsMessageThread("Riff SMTC hidden acceptance"){_,_,_->false}
        val session=NativeWindowsMediaSession()
        val collector=launch(Dispatchers.Default,start=CoroutineStart.UNDISPATCHED){session.requests.collect {requests.add(it)}}
        try {
            session.bind(Pointer.nativeValue(window.hwnd))
            session.publish(WindowsMediaSnapshot(title,"Acceptance artist","Acceptance album",432100,12345,OSPlaybackStatus.PAUSED,generation=1,shuffle=true,repeat=1))
            session.setArtwork(art,1);session.awaitIdle()
            check(session.capability.value==MediaCapability.Active){session.capability.value.toString()}
            fun observe(name:String,commands:Boolean):JsonObject {
                val command=mutableListOf(File(output,"windows-observer.exe").absolutePath,name)
                if(commands)command.add("--commands")
                val process=ProcessBuilder(command).redirectErrorStream(true).start()
                check(process.waitFor(25,TimeUnit.SECONDS)){process.destroyForcibly();"Observer deadline"}
                val text=process.inputStream.bufferedReader().readText();File(output,if(commands)"observer.json" else "observer-generation.json").writeText(text)
                check(process.exitValue()==0){"Observer failed: $text"};return Json.parseToJsonElement(text.trim()).jsonObject
            }
            val observed=observe(title,true)
            check(observed.getValue("status").jsonPrimitive.int==5) { "Controlled session must be Paused" }
            check(observed.getValue("positionMs").jsonPrimitive.long==12345L)
            check(observed.getValue("durationMs").jsonPrimitive.long==432100L)
            check(observed.getValue("thumbnailBytes").jsonPrimitive.long>0)
            // Parity register, MusicPlaybackService (2): the overlay shows Shuffle on and Repeat one (Track), and its presses reach Riff.
            check(observed.getValue("shuffle").jsonPrimitive.int==1){"Shuffle not shown: $observed"}
            check(observed.getValue("repeat").jsonPrimitive.int==1){"Repeat not shown: $observed"}
            withTimeout(5000){while(requests.size<5)delay(10)}
            check(requests.any{it.action==MediaAction.Shuffle&&it.positionMs==0L}){"Shuffle press: $requests"}
            check(requests.any{it.action==MediaAction.Repeat&&it.positionMs==2L}){"Repeat press: $requests"}
            check(requests.any{it.action==MediaAction.Play&&it.generation==1L})
            check(requests.any{it.action==MediaAction.Next&&it.generation==1L})
            check(requests.any{it.action==MediaAction.Seek&&it.positionMs==12345L&&it.generation==1L})
            session.publish(WindowsMediaSnapshot(title+" changed","Second artist","Second album",60000,5432,OSPlaybackStatus.PAUSED,generation=2))
            session.setArtwork(art,1);session.awaitIdle()
            val changed=observe(title+" changed",false)
            check(changed.getValue("thumbnailBytes").jsonPrimitive.long==0L){"Stale art survived generation fence"}
            check(changed.getValue("positionMs").jsonPrimitive.long==5432L)
            session.publish(WindowsMediaSnapshot(title+" unknown duration","Artist","Album",0,1000,OSPlaybackStatus.PAUSED,canSeek=false,generation=3))
            session.awaitIdle();check(session.capability.value==MediaCapability.Active)
            check(observe(title+" unknown duration",false).getValue("durationMs").jsonPrimitive.long==0L)
        }finally {session.close();collector.cancelAndJoin();window.close()}
        check(diagnostics.rw_session_count()==0)
        NativeWindowsMediaSession().use {invalid->invalid.bind(1);invalid.awaitIdle();check(invalid.capability.value is MediaCapability.Unavailable)}
        check(diagnostics.rw_session_count()==0)
        val baseline=diagnostics.rw_handle_count()
        repeat(12){WindowsMessageThread("Riff lifecycle $it"){_,_,_->false}.use {hidden->
            NativeWindowsMediaSession().use {media->media.bind(Pointer.nativeValue(hidden.hwnd));media.awaitIdle();check(media.capability.value==MediaCapability.Active)}
        }}
        check(diagnostics.rw_session_count()==0)
        val after=diagnostics.rw_handle_count();check(after-baseline<32){"Handle growth: $baseline -> $after"}
        val unicode=File(output,"forwarded-\u97f3\u697d-\u0930\u093f\u092b.mp3").apply{writeBytes(byteArrayOf(1,2,3))}
        val directory=File(output,"instance-${UUID.randomUUID()}")
        val ready=File(output,"instance-ready").apply{delete()};val receipt=File(output,"instance-receipt.json").apply{delete()}
        fun child(arguments:List<String>,log:String):Process {
            val argFile=File(output,"$log.args")
            fun quote(text:String)="\""+text.replace("\\","\\\\").replace("\"","\\\"")+"\""
            val command=listOf("-Driff.native.dir="+System.getProperty("riff.native.dir"),"-cp",System.getProperty("java.class.path"),WindowsPlatformAcceptance::class.java.name)
            argFile.writeText(command.joinToString("\n",transform=::quote))
            return ProcessBuilder(listOf(File(System.getProperty("java.home"),"bin/java.exe").absolutePath,"@"+argFile.absolutePath)+arguments).redirectErrorStream(true).redirectOutput(File(output,"$log.log")).start()
        }
        val primary=child(listOf("--instance-primary",directory.absolutePath,ready.absolutePath,receipt.absolutePath),"instance-primary")
        try {
            withTimeout(15000){while(!ready.exists()){check(primary.isAlive){File(output,"instance-primary.log").readText()};delay(20)}}
            val secondary=child(listOf("--instance-secondary",directory.absolutePath,unicode.absolutePath,"https://www.youtube.com/watch?v=dQw4w9WgXcQ"),"instance-secondary")
            check(secondary.waitFor(15,TimeUnit.SECONDS)&&secondary.exitValue()==0){File(output,"instance-secondary.log").readText()}
            check(primary.waitFor(15,TimeUnit.SECONDS)&&primary.exitValue()==0){File(output,"instance-primary.log").readText()}
            val values=Json.parseToJsonElement(receipt.readText()).jsonArray.map{it.jsonPrimitive.content}
            check(values==listOf(unicode.absolutePath,"https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        }finally {primary.destroyForcibly()}
        val raceDirectory=File(output,"race-${UUID.randomUUID()}")
        val raceOne=File(output,"race-one.txt").apply{delete()};val raceTwo=File(output,"race-two.txt").apply{delete()}
        val first=child(listOf("--instance-race",raceDirectory.absolutePath,raceOne.absolutePath,unicode.absolutePath),"race-one")
        val second=child(listOf("--instance-race",raceDirectory.absolutePath,raceTwo.absolutePath,unicode.absolutePath),"race-two")
        try {
            check(first.waitFor(30,TimeUnit.SECONDS)&&second.waitFor(30,TimeUnit.SECONDS))
            check(first.exitValue()==0&&second.exitValue()==0){"Cold-start race failed: "+File(output,"race-one.log").readText()+File(output,"race-two.log").readText()}
            check(setOf(raceOne.readText(),raceTwo.readText())==setOf("primary","secondary"))
        }finally {first.destroyForcibly();second.destroyForcibly()}
        val killedReady=File(output,"killed-ready").apply{delete()}
        val killed=child(listOf("--instance-hold",directory.absolutePath,killedReady.absolutePath),"instance-killed")
        try {withTimeout(15000){while(!killedReady.exists()){check(killed.isAlive);delay(20)}}}
        finally {killed.destroyForcibly();check(killed.waitFor(10,TimeUnit.SECONDS))}
        val malformedDirectory=File(output,"malformed-${UUID.randomUUID()}")
        SingleInstance.acquire(malformedDirectory,emptyList()).use {server ->
            check(server!=null)
            val scope=java.security.MessageDigest.getInstance("SHA-256").digest(malformedDirectory.canonicalPath.lowercase().toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
            val invalid="{\"version\":1,\"args\":[\"--execute\"]}".toByteArray(Charsets.UTF_8)
            suspend fun forward(bytes:ByteArray):Int=withTimeout(10000) {
                var result=0
                while(result==0){result=diagnostics.rw_instance_forward(WString(scope),bytes,bytes.size);if(result==0)delay(10)}
                result
            }
            check(forward(invalid)==-1)
            val valid=SingleInstance.encode(listOf(unicode.absolutePath))
            check(forward(valid)==1)
            check(forward(valid)==1)
            check(withTimeout(5000){server.incoming.first()}==listOf(unicode.absolutePath))
            check(withTimeoutOrNull(300){server.incoming.first()}==null) { "A retried acknowledged request was enqueued twice" }
        }
        // Terminated owner's OS mutex is immediately recoverable, and independent directories never collide.
        SingleInstance.acquire(directory,emptyList()).use {one->check(one!=null)
            SingleInstance.acquire(File(output,"independent-${UUID.randomUUID()}"),emptyList()).use {two->check(two!=null)}
        }
        File(output,"acceptance.json").writeText(buildJsonObject {
            put("realWinrtObserver",true);put("primitiveCallbacks",requests.size);put("staleArtworkRejected",true)
            put("sessionsAfterClose",diagnostics.rw_session_count());put("handlesBefore",baseline);put("handlesAfter",after)
            put("coldStartRace",true);put("killedOwnerRecovery",true);put("malformedPipeRejected",true);put("retriedRequestDeduplicated",true);put("separateJvmUnicodeForwarding",true);put("independentDataDirectories",true);put("audioStarted",false);put("visibleWindows",false)
        }.toString())
        println("WINDOWS_PLATFORM_ACCEPTANCE_PASS")
    }
}
