package com.musicglass.desktop

import com.sun.jna.*
import com.sun.jna.ptr.LongByReference
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.json.*

/** The OS owns the mutex lifetime; a crashed process leaves no lock file to remove. */
internal class SingleInstance private constructor(
    private val handle: Long,
    private val posixChannel: java.nio.channels.FileChannel? = null,
    private val posixLock: java.nio.channels.FileLock? = null,
) : AutoCloseable {
    private interface Api: Library {
        fun rw_instance_acquire(scope:WString,result:LongByReference):Int
        fun rw_instance_poll(handle:Long,buffer:Pointer,size:Int):Int
        fun rw_instance_reply(handle:Long,accepted:Int)
        fun rw_instance_forward(scope:WString,buffer:ByteArray,size:Int):Int
        fun rw_instance_close(handle:Long)
    }
    private val closed=AtomicBoolean()
    private val channel=Channel<List<String>>(128)
    val incoming=channel.receiveAsFlow()
    private val thread=if (handle != 0L) Thread({
        Memory(65536).use { buffer ->
            val acceptedIds=linkedSetOf<String>()
            try { while(!closed.get()) {
                val size=api.rw_instance_poll(handle,buffer,65536)
                if(size>0) {
                    val message=decodeMessage(buffer.getByteArray(0,size))
                    val accepted=message!=null&&(message.id in acceptedIds || channel.trySend(message.values).isSuccess)
                    if(accepted && message!=null) {
                        acceptedIds.add(message.id)
                        while(acceptedIds.size>128)acceptedIds.remove(acceptedIds.first())
                    }
                    api.rw_instance_reply(handle,if(accepted)1 else 0)
                } else Thread.sleep(250)
            } } finally { api.rw_instance_close(handle);channel.close() }
        }
    },"RiffSingleInstance").apply { isDaemon=true;start() } else null
    override fun close() {
        if (closed.compareAndSet(false, true)) {
            thread?.join(6000)
            if (thread == null) channel.close()
            runCatching { posixLock?.release() }
            runCatching { posixChannel?.close() }
        }
    }
    companion object {
        private val api:Api by lazy {
            val dir=System.getProperty("riff.windows.native.dir")?:System.getProperty("riff.native.dir")?:"desktop/build/native"
            Native.load(File(dir,"riff_windows.dll").absolutePath,Api::class.java)
        }
        private fun valid(values:List<String>)=values.size<=128&&values.all { value ->
            value.length<=32768&&!value.contains('\u0000')&&(com.musicglass.desktop.os.JumpTask.of(value)!=null||parseYouTubeLink(value)!=null||
                File(value).let { it.isAbsolute&&it.isFile&&it.extension.lowercase() in LibraryScanner.SUPPORTED })
        }
        /**
         * DESK-OS-01: what may be forwarded to the running app. A launch argument the app cannot open - a relative path,
         * a folder, a missing file, a trailing `--data-dir` - used to reach `require(valid(...))` in [encode] and throw
         * out of `main` before any window existed, so double-clicking a non-audio file silently failed to start Riff.
         */
        internal fun forwardable(values:List<String>):List<String> =
            values.filter { value -> valid(listOf(value)) }.take(128)
        private data class LaunchMessage(val id:String,val values:List<String>)
        internal fun encode(values:List<String>):ByteArray {
            require(valid(values)) { "Only existing absolute audio files and supported YouTube links may be forwarded" }
            val text=buildJsonObject { put("version",1);put("requestId",java.util.UUID.randomUUID().toString());put("args",JsonArray(values.map(::JsonPrimitive))) }.toString().toByteArray(Charsets.UTF_8)
            require(text.size<=65520) { "Launch arguments exceed the pipe limit" };return text
        }
        internal fun decode(bytes:ByteArray):List<String>?=decodeMessage(bytes)?.values
        private fun decodeMessage(bytes:ByteArray):LaunchMessage?=runCatching {
            require(bytes.size in 1..65520)
            val json=Json.parseToJsonElement(Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()).jsonObject
            require(json.keys==setOf("version","requestId","args")&&json.getValue("version").jsonPrimitive.int==1)
            val id=json.getValue("requestId").jsonPrimitive.content
            require(java.util.UUID.fromString(id).toString()==id)
            val values=json.getValue("args").jsonArray.map { it.jsonPrimitive.content }.also { require(valid(it)) }
            LaunchMessage(id,values)
        }.getOrNull()
        /** Null means the existing primary acknowledged this launch. No UI or player is constructed. */
        fun acquire(directory:File,values:List<String>):SingleInstance? {
            if (!DesktopOs.isWindows) {
                directory.mkdirs()
                val lockFile = File(directory, ".riff-instance.lock")
                val ch = runCatching {
                    java.nio.channels.FileChannel.open(
                        lockFile.toPath(),
                        java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.WRITE,
                    )
                }.getOrNull()
                val lock = runCatching { ch?.tryLock() }.getOrNull()
                if (ch != null && lock == null) {
                    runCatching { ch.close() }
                    return null
                }
                return SingleInstance(handle = 0L, posixChannel = ch, posixLock = lock)
            }
            // DESK-OS-01: drop what cannot be opened instead of failing to start.
            val message=encode(forwardable(values))
            val hash=MessageDigest.getInstance("SHA-256").digest(directory.canonicalPath.lowercase().toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
            return when(val primary=awaitPrimaryInstance(hash,message,
                acquire={ scope,result -> api.rw_instance_acquire(scope,result) },
                forward={ scope,bytes,size -> api.rw_instance_forward(scope,bytes,size) })) {
                is PrimaryInstance.Acquired -> SingleInstance(primary.handle)
                PrimaryInstance.Forwarded -> null
            }
        }
    }
}

/** BOOT-07: the wait ended with the primary still not answering, so a second launch can say what happened. */
internal class SingleInstanceTimeout(message:String):IllegalStateException(message)

/** What waiting for the primary decided. */
internal sealed interface PrimaryInstance {
    /** This process is the primary; [handle] is its OS mutex. */
    class Acquired(val handle:Long):PrimaryInstance
    /** The primary acknowledged the forwarded launch, so this process shows nothing. */
    data object Forwarded:PrimaryInstance
}

/**
 * BOOT-07: polls for the primary and forwards this launch once, exactly as the Windows API expects. The API calls and
 * the clock are parameters so a test can drive an unresponsive primary without the native library.
 */
internal fun awaitPrimaryInstance(
    hash:String,
    message:ByteArray,
    acquire:(WString,LongByReference)->Int,
    forward:(WString,ByteArray,Int)->Int,
    sleep:(Long)->Unit={ Thread.sleep(it) },
    clock:()->Long=System::nanoTime,
    timeoutNanos:Long=10_000_000_000L,
):PrimaryInstance {
    val scopeName=WString(hash)
    val result=LongByReference()
    val deadline=clock()+timeoutNanos
    while(clock()<deadline) {
        result.value=0L;val status=acquire(scopeName,result)
        check(status>=0) { "Single-instance acquisition failed: ${status.toUInt().toString(16)}" }
        if(status==0)return PrimaryInstance.Acquired(result.value)
        val sent=forward(scopeName,message,message.size)
        if(sent==1)return PrimaryInstance.Forwarded
        check(sent>=0) { "The primary rejected the forwarded launch" }
        sleep(10)
    }
    throw SingleInstanceTimeout("The existing Riff process did not acknowledge the launch within ${timeoutNanos/1_000_000} ms")
}
