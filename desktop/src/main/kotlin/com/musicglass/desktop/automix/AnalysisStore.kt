package com.musicglass.desktop.automix

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import java.security.MessageDigest

/**
 * Automix (engine report, stage A): each song's analysed end and start, kept in Riff's desktop data directory so a song is analysed once,
 * not each time it plays. One small file per part (about 4 KB for a tail), in Riff's own files, never backed up or
 * sent anywhere. Raise [ANALYSIS_VERSION] when the analysis changes, and the old files are read as missing.
 */
internal const val ANALYSIS_VERSION = 1
/**
 * Automix stage 4: a build with the beat model keeps its analyses apart, so stage 2's beats are not read as the model's.
 * The model runs only for Automix (owner, 31 Oct): Smart and the silence skip write [ANALYSIS_VERSION] files even then.
 */
internal const val ANALYSIS_VERSION_MODEL = 2
/** The most parts kept; past it the least recently used go. About 12 MB. */
internal const val ANALYSIS_KEEP = 3_000

internal class AnalysisStore(private val dir: File, private val keep: Int = ANALYSIS_KEEP, private val version: Int = ANALYSIS_VERSION) {
    private fun file(key: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
        return File(dir, digest.joinToString("") { "%02x".format(it) } + ".env")
    }

    /**
     * [key]'s analysis ("<media id>:tail" or ":head"), or null when it was never kept or is from an older analysis.
     * [beatModel]: only an analysis with the model's beats will do (Automix); otherwise one with stage 2's will too.
     */
    fun read(key: String, beatModel: Boolean = true): TrackEnvelope? {
        val f = file(key)
        if(f.length()>131072)return null
        val bytes = try { f.readBytes() } catch (_: IOException) { return null }
        val light = { decodeEnvelope(bytes, key, ANALYSIS_VERSION) }
        val learned = { decodeEnvelope(bytes, key, ANALYSIS_VERSION_MODEL) }
        val envelope = decodeEnvelope(bytes, key, version) ?:
            (if (!beatModel && version == ANALYSIS_VERSION) learned()?.let { TrackEnvelope(it.startMs, it.loudnessDb, it.lowDb, it.durationMs) } else null) ?:
            (if (beatModel) null else light()) ?: run {
            // A light reader must not delete a valid learned analysis needed on a later Automix play.
            if (light() == null && learned() == null) f.delete()
            return null
        }
        // Used: it goes to the back of the line for pruning.
        f.setLastModified(System.currentTimeMillis())
        return envelope
    }

    /** [beatModel]: [envelope]'s beats are the model's. */
    @Synchronized fun write(key:String,envelope:TrackEnvelope,beatModel:Boolean=true,current:()->Unit={}) {
        // Host download priming and worker analysis may share this directory across JVMs.
        synchronized(dir.canonicalPath.intern()){
            try{
                dir.mkdirs()
                java.nio.channels.FileChannel.open(File(dir,"analysis.lock").toPath(),java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.WRITE).use{lockFile->lockFile.lock().use{
                    current()
                    val f=file(key)
                    if(!beatModel&&f.isFile&&f.length()<=131072&&decodeEnvelope(f.readBytes(),key,ANALYSIS_VERSION_MODEL)!=null)return
                    val part=File(dir,f.name+"."+java.util.UUID.randomUUID()+".part")
                    try{
                        val encoded=encodeEnvelope(envelope,key,if(beatModel)version else ANALYSIS_VERSION);require(encoded.size<=131072)
                        java.nio.channels.FileChannel.open(part.toPath(),java.nio.file.StandardOpenOption.CREATE_NEW,java.nio.file.StandardOpenOption.WRITE).use{channel->val bytes=java.nio.ByteBuffer.wrap(encoded);while(bytes.hasRemaining()){current();channel.write(bytes)};channel.force(true)}
                        current();java.nio.file.Files.move(part.toPath(),f.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);prune()
                    }finally{java.nio.file.Files.deleteIfExists(part.toPath())}
                }}
            }catch(_:IOException){}
        }
    }

    private fun prune() {
        val files = dir.listFiles { f -> f.name.endsWith(".env") } ?: return
        if (files.size <= keep) return
        files.sortedBy { it.lastModified() }.take(files.size - keep).forEach { it.delete() }
    }

    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}

private const val MAGIC = 0x52414E31 // "RAN1"

internal fun encodeEnvelope(e: TrackEnvelope, key: String, version: Int = ANALYSIS_VERSION): ByteArray = ByteArrayOutputStream().also { bytes ->
    DataOutputStream(bytes).use { out ->
        out.writeInt(MAGIC); out.writeInt(version); out.writeUTF(key)
        out.writeLong(e.startMs); out.writeLong(e.durationMs)
        out.writeInt(e.loudnessDb.size); e.loudnessDb.forEach(out::writeFloat); e.lowDb.forEach(out::writeFloat)
        val beats = e.beats
        out.writeBoolean(beats != null)
        if (beats != null) {
            out.writeDouble(beats.bpm); out.writeFloat(beats.confidence); out.writeFloat(beats.downbeatConfidence)
            out.writeInt(beats.beatsMs.size); beats.beatsMs.forEach(out::writeLong)
            out.writeInt(beats.downbeatsMs.size); beats.downbeatsMs.forEach(out::writeLong)
        }
    }
}.toByteArray()

/** Null for a file of another analysis version, another key (a hash clash), or one cut short. */
internal fun decodeEnvelope(bytes: ByteArray, key: String, version: Int = ANALYSIS_VERSION): TrackEnvelope? = try {
    if(bytes.size>131072)return null
    DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        if (input.readInt() != MAGIC || input.readInt() != version || input.readUTF() != key) return null
        val start = input.readLong(); val duration = input.readLong()
        val n = input.readInt().takeIf { it in 0..100_000 } ?: return null
        val loudness = FloatArray(n) { input.readFloat() }; val low = FloatArray(n) { input.readFloat() }
        val beats = if (input.readBoolean()) {
            val bpm = input.readDouble(); val confidence = input.readFloat(); val downbeat = input.readFloat()
            val b = input.readInt().takeIf { it in 0..10_000 } ?: return null
            val beatsMs = LongArray(b) { input.readLong() }
            val d = input.readInt().takeIf { it in 0..10_000 } ?: return null
            BeatGrid(bpm, beatsMs, LongArray(d) { input.readLong() }, confidence, downbeat)
        } else null
        if(input.available()!=0||start<0||duration<=0||start>duration||loudness.any{!it.isFinite()}||low.any{!it.isFinite()})return null
        if(beats!=null&&(!beats.bpm.isFinite()||beats.bpm !in 20.0..400.0||!beats.confidence.isFinite()||beats.confidence !in 0f..1f||!beats.downbeatConfidence.isFinite()||beats.downbeatConfidence !in 0f..1f||beats.beatsMs.any{it<start||it>duration}||beats.downbeatsMs.any{it<start||it>duration}))return null
        fun ordered(values:LongArray):Boolean{for(i in 1 until values.size)if(values[i]<=values[i-1])return false;return true}
        if(beats!=null&&(!ordered(beats.beatsMs)||!ordered(beats.downbeatsMs)))return null
        TrackEnvelope(start, loudness, low, duration, beats)
    }
} catch (_: IOException) { null }

/** How much of a song is read for its key and tempo, and from where: 30 s from 40 % of the way in. */
internal const val DJ_WINDOW_MS = 30_000L
internal const val DJ_WINDOW_AT = .4
/** The most songs kept; past it the ones analysed longest ago go. About 150 KB. */
internal const val DJ_KEEP = 3_000
/** Raise when the analysis changes: older lines are read as not analysed. */
internal const val DJ_ANALYSIS_VERSION = 1

/** One song's analysis: its tempo and key when found (with how sure), when it was made and how long it took. */
internal data class DjRecord(val bpm: Double?, val bpmConfidence: Float, val key: MusicalKey?, val keyCorrelation: Double,
                             val keyLead: Double, val atMs: Long, val tookMs: Long) {
    val facts: DjFacts get() = DjFacts(bpm, key)
}

/**
 * The analyses, in one small text file in Riff's own files (never backed up, exported or sent). Each line is a song's
 * media id and its figures; a line from another version, or one that cannot be read, counts as not analysed.
 */
internal class DjAnalysisStore(private val file: File, private val keep: Int = DJ_KEEP) {
    private var records: MutableMap<String, DjRecord>? = null

    @Synchronized private fun loaded(): MutableMap<String, DjRecord> = records ?: LinkedHashMap<String, DjRecord>().also { map ->
        try { file.forEachLine { line -> parse(line)?.let { (id, record) -> map[id] = record } } } catch (_: IOException) { }
        if (map.size > keep) map.entries.sortedBy { it.value.atMs }.take(map.size-keep).forEach { map.remove(it.key) }
        records = map
    }

    @Synchronized fun read(mediaId: String): DjRecord? = loaded()[mediaId]

    @Synchronized fun write(mediaId: String, record: DjRecord) {
        val map = loaded()
        map.remove(mediaId); map[mediaId] = record
        if (map.size > keep) map.entries.sortedBy { it.value.atMs }.take(map.size - keep).forEach { map.remove(it.key) }
        try {
            file.parentFile?.mkdirs()
            val part = File(file.parentFile, file.name + ".part")
            part.writeText(map.entries.joinToString("") { (id, r) -> line(id, r) + "\n" })
            java.nio.file.Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } catch (_: IOException) { } // Not kept: analysed again next time.
    }

    @Synchronized fun clear() { records = LinkedHashMap(); file.delete() }

    private fun line(id: String, r: DjRecord) = listOf(DJ_ANALYSIS_VERSION.toString(), id.replace('\t', ' '), r.bpm?.let { "%.2f".format(Locale.ROOT, it) }.orEmpty(),
        "%.3f".format(Locale.ROOT, r.bpmConfidence), r.key?.tonic?.toString().orEmpty(), r.key?.let { if (it.minor) "m" else "M" }.orEmpty(),
        "%.4f".format(Locale.ROOT, r.keyCorrelation), "%.4f".format(Locale.ROOT, r.keyLead), r.atMs.toString(), r.tookMs.toString()).joinToString("\t")

    private fun parse(line: String): Pair<String, DjRecord>? {
        val f = line.split('\t')
        if (f.size != 10 || f[0] != DJ_ANALYSIS_VERSION.toString() || f[1].isEmpty()) return null
        val tonic = f[4].toIntOrNull()
        val key = if (tonic != null && tonic in 0..11 && f[5] in setOf("m", "M")) MusicalKey(tonic, f[5] == "m") else null
        if (f[2].isNotEmpty() && f[2].toDoubleOrNull()?.let { it.isFinite() && it > 0 } != true) return null
        return f[1] to DjRecord(f[2].toDoubleOrNull(), f[3].toFloatOrNull() ?: return null, key, f[6].toDoubleOrNull() ?: return null,
            f[7].toDoubleOrNull() ?: return null, f[8].toLongOrNull() ?: return null, f[9].toLongOrNull() ?: return null)
    }
}


/** DJ reuses confident beats without changing Smart/silence envelope readers or their LRU. */
internal fun cachedDjTempos(directory:File):Map<String,Double> {
    val found=mutableMapOf<String,Pair<Int,Double>>()
    for(file in directory.listFiles{f->f.name.endsWith(".env")}?.sortedByDescending{it.lastModified()}?.take(ANALYSIS_KEEP).orEmpty()){
        if(file.length()>131072)continue
        val bytes=try{file.readBytes()}catch(_:IOException){continue}
        val key=try{DataInputStream(ByteArrayInputStream(bytes)).use{it.readInt();it.readInt();it.readUTF()}}catch(_:IOException){continue}
        val rank=when{key.endsWith(":windows-f32-s16-v1:tail")->0;key.endsWith(":windows-f32-s16-v1:head")->1;else->continue}
        val record=decodeEnvelope(bytes,key,ANALYSIS_VERSION_MODEL)?:decodeEnvelope(bytes,key,ANALYSIS_VERSION)?:continue
        val bpm=record.beats?.takeIf{it.confidence>=BEAT_CONFIDENCE}?.bpm?:continue
        val sha=key.substringBefore(':')
        if(found[sha]?.first?.let{it<=rank}!=true)found[sha]=rank to bpm
    }
    return found.mapValues{it.value.second}
}
internal fun cachedDjTempo(directory:File,sha:String):Double?=cachedDjTempos(directory)[sha]
