package com.musicglass.desktop

import java.io.File
import kotlinx.serialization.json.*

/*
 * Parity audit, 22 November 2026: Android's DiagnosticEvent.kt and the crash half of ExitDiagnostics.kt (Q15, Q15A).
 * Desktop had neither: its export removed paths, addresses and secret-named keys, but kept any other text, and an
 * uncaught exception left no record. Android's exit reasons come from ApplicationExitInfo, which Windows has no
 * equivalent of; Windows Error Reporting stays the system's own.
 */

private val shapeNumber=Regex("-?[0-9]{1,15}(\\.[0-9]{1,6})?")
private val shapeWord=Regex("[a-z][a-z0-9_+]{0,31}")
private val shapeCode=Regex("[A-Z][A-Z0-9_]{0,47}")
private val shapeClass=Regex("[A-Z][A-Za-z0-9]{1,47}")

/**
 * Android's rule for a kept value: a number, or one short word, code or class name (up to five joined by `>`), with
 * few digits, so a hexadecimal identifier or a device ID is not a word. Anything else, a title, an address, a message
 * or a line break, is not kept. The check is on shape, so it holds for text nobody foresaw.
 */
internal fun diagnosticShape(value:String):Boolean=value.isEmpty()||value.split('>').let{parts->
    parts.size<=5&&parts.all{p->p.length<=48&&(shapeNumber.matches(p)||(shapeWord.matches(p)&&p.count(Char::isDigit)<=3)||
        shapeCode.matches(p)||(shapeClass.matches(p)&&p.count(Char::isDigit)<=2))}
}

/** Which of Riff's processes: the window, or the audio worker that also runs the provider and its cipher. */
internal enum class DesktopProcessRole(val word:String) { App("app"), Worker("worker") }

private const val MAX_CAUSES=5
private const val MAX_FRAMES=6
internal const val MAX_CRASH_RECORDS=4
private const val MAX_CRASH_FILE_BYTES=8*1024
private const val HOUR_MS=60*60*1000L
private val causeName=Regex("[A-Za-z_$][A-Za-z0-9_$]{0,47}")
private val appFrame=Regex("[A-Za-z_$][A-Za-z0-9_$.]{0,95}\\.[A-Za-z_$<][A-Za-z0-9_$<>-]{0,63}:[0-9]{1,6}")
private val versionShape=Regex("[0-9][0-9.]{0,15}")
private val crashLine=Regex("uncaught at=([0-9]{1,15}) process=(app|worker) causes=([A-Za-z0-9_$>]{1,250}) count=([0-9]{1,6}) version=([0-9][0-9.]{0,15}|none) frames=(.{0,1200})")
internal const val DESKTOP_CODE_PACKAGE="com.musicglass.desktop"

/** One uncaught exception: class names outermost first, Riff's own frames, how often, the hour of the last. */
internal data class DesktopCrashRecord(val hour:Long,val role:DesktopProcessRole,val causes:List<String>,val frames:List<String>,val count:Int,val version:String) {
    val signature get()=causes.joinToString(">")+"|"+frames.joinToString(",")
    val stored get()="uncaught at=$hour process=${role.word} causes=${causes.joinToString(">")} count=$count version=$version frames=${frames.joinToString(",")}"
    fun json()=buildJsonObject{put("at",hour);put("process",role.word);put("causes",causes.joinToString(">"));put("count",count);put("version",version)
        put("frames",JsonArray(frames.map(::JsonPrimitive)))}
}

/** [error] reduced to class names and Riff's own frames, from the deepest cause that has any. A message is never read. */
internal fun reduceDesktopCrash(error:Throwable,role:DesktopProcessRole,now:Long,version:String?,appPackage:String=DESKTOP_CODE_PACKAGE):DesktopCrashRecord {
    val chain=generateSequence(error){it.cause?.takeIf{cause->cause!==it}}.take(MAX_CAUSES).toList()
    val causes=chain.map{(it.javaClass.simpleName.ifEmpty{it.javaClass.name.substringAfterLast('.')}).takeIf(causeName::matches)?:"Unnamed"}
    val prefix="$appPackage."
    fun framesOf(t:Throwable)=t.stackTrace.filter{it.className.startsWith(prefix)&&it.lineNumber>=0}
        .map{"${it.className.removePrefix(prefix)}.${it.methodName}:${it.lineNumber}"}.filter(appFrame::matches).take(MAX_FRAMES)
    val frames=chain.asReversed().map(::framesOf).firstOrNull{it.isNotEmpty()}.orEmpty()
    return DesktopCrashRecord(if(now<=0)0 else now-now%HOUR_MS,role,causes,frames,1,version?.takeIf(versionShape::matches)?:"none")
}

internal fun parseDesktopCrash(line:String):DesktopCrashRecord? {
    val g=crashLine.matchEntire(line)?.groupValues?:return null
    val causes=g[3].split('>');if(causes.size>MAX_CAUSES||!causes.all(causeName::matches))return null
    val frames=if(g[6].isEmpty())emptyList()else g[6].split(',');if(frames.size>MAX_FRAMES||!frames.all(appFrame::matches))return null
    return DesktopCrashRecord(g[1].toLong(),DesktopProcessRole.entries.first{it.word==g[2]},causes,frames,g[4].toInt(),g[5])
}

/** The same crash again raises the count and moves to the end; at most [MAX_CRASH_RECORDS] per process. */
internal fun addDesktopCrash(records:List<DesktopCrashRecord>,crash:DesktopCrashRecord):List<DesktopCrashRecord> {
    val same=records.firstOrNull{it.signature==crash.signature}
    val merged=same?.copy(hour=crash.hour,count=(same.count+1).coerceAtMost(999_999),version=crash.version)?:crash
    return (records.filter{it!==same}+merged).takeLast(MAX_CRASH_RECORDS)
}

/** One small file per process, written whole and renamed; each process writes only its own. Not backed up or exported but by the owner's Export. */
internal class DesktopCrashStore(private val directory:File) {
    private fun file(role:DesktopProcessRole)=File(directory,"crash-${role.word}.log")
    fun crashes():List<DesktopCrashRecord> =DesktopProcessRole.entries.flatMap(::of).sortedBy{it.hour}
    private fun of(role:DesktopProcessRole)=runCatching{val f=file(role);if(!f.isFile||f.length()>MAX_CRASH_FILE_BYTES)emptyList()else f.readLines(Charsets.UTF_8).mapNotNull(::parseDesktopCrash)}.getOrDefault(emptyList())
    fun add(record:DesktopCrashRecord) {
        val text=addDesktopCrash(of(record.role),record).joinToString("\n",postfix="\n"){it.stored}.takeIf{it.length<=MAX_CRASH_FILE_BYTES}?:return
        directory.mkdirs();val target=file(record.role);val temporary=File(directory,target.name+".tmp")
        temporary.writeText(text,Charsets.UTF_8)
        if(!temporary.renameTo(target)){target.delete();temporary.renameTo(target)}
    }
    fun clear(){DesktopProcessRole.entries.forEach{file(it).delete()}}
    companion object { fun default()=DesktopCrashStore(File(DesktopPaths.root,"diagnostics")) }
}

/** Records an uncaught exception, then hands it on unchanged to the handler that was there before. */
internal class DesktopCrashRecorder(private val store:()->DesktopCrashStore,private val role:DesktopProcessRole,private val version:()->String?,
    private val clock:()->Long,private val previous:Thread.UncaughtExceptionHandler?):Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread:Thread,error:Throwable) {
        try{store().add(reduceDesktopCrash(error,role,clock(),version()))}catch(_:Throwable){}
        if(previous!=null)previous.uncaughtException(thread,error)else error.printStackTrace()
    }
    companion object {
        fun install(role:DesktopProcessRole) {
            val current=Thread.getDefaultUncaughtExceptionHandler()
            if(current is DesktopCrashRecorder)return
            Thread.setDefaultUncaughtExceptionHandler(DesktopCrashRecorder(DesktopCrashStore::default,role,{runCatching{DesktopBuildIdentity.version()?.toString()}.getOrNull()},System::currentTimeMillis,current))
        }
    }
}

/** The owner's diagnostics export: the worker's values reduced by shape, and the crash records, already reduced when kept. */
internal fun diagnosticsReport(values:JsonObject,crashes:List<DesktopCrashRecord>):JsonObject=buildJsonObject {
    (redactDiagnostics(values) as JsonObject).forEach{(k,v)->put(k,v)}
    if(crashes.isNotEmpty())put("crashes",JsonArray(crashes.map{it.json()}))
}
