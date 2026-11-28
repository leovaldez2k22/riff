package com.musicglass.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal fun checkedSingReference(value:String?):String?=value?.also{require(it.matches(Regex("[0-9a-f]{64}/[0-9a-f]{64}"))){"Invalid Sing reference"}}
internal fun singReference(song:SongItem,descriptors:Map<String,DurableAudioSource> = emptyMap()):String?{
    if(!song.available||song.isEpisode||song.isLive||song.id.isBlank())return null
    val source=audioSourceKey(song)
    val local=descriptors[source] as? DurableAudioSource.Local
    if(!song.playbackSource.startsWith("youtube:")&&local==null)return null
    val fingerprint=local?.sha256.orEmpty()
    return singIdentity(song.scope)+"/"+singIdentity("2|"+SING_MODEL_SHA+"|"+song.scope+"|"+song.id+"|"+source+"|"+fingerprint)
}
internal fun singStoreFor(root:File,reference:String):SingStore{checkedSingReference(reference);return SingStore(File(root,reference.substringBefore('/')))}
internal fun singStoreId(reference:String)=checkedSingReference(reference)!!.substringAfter('/')

/** An opaque transfer has known cancellation and cleanup paths on both sides of the private pipe. */
internal class SingTransfer(directory:File,val token:String){
    val directory=directory.canonicalFile
    init{require(java.util.UUID.fromString(token).toString()==token)}
    val file=File(this.directory,"sing-source-$token.audio")
    val snapshot=File(this.directory,"analysis-input-$token")
    private val cancelled=File(this.directory,"sing-source-$token.cancel")
    fun current(){if(cancelled.exists()||Thread.currentThread().isInterrupted)throw InterruptedException("Sing source transfer cancelled")}
    fun begin(){directory.mkdirs();current();check(!Files.isSymbolicLink(file.toPath())&&!Files.isSymbolicLink(snapshot.toPath()))}
    /** Known completion can remove the marker; uncertain timeouts leave it for the worker/exit cleanup. */
    fun release(completed:Boolean=true){
        directory.mkdirs()
        if(!completed)cancelled.writeBytes(ByteArray(0))
        Files.deleteIfExists(file.toPath());Files.deleteIfExists(snapshot.toPath())
        if(completed)Files.deleteIfExists(cancelled.toPath())
    }
    fun copyFrom(source:File){
        current()
        if(source.canonicalFile==snapshot.canonicalFile)Files.move(snapshot.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE)
        else source.inputStream().use{input->file.outputStream().use{out->val bytes=ByteArray(65536);while(true){current();val n=input.read(bytes);if(n<0)break;out.write(bytes,0,n)}}}
        current()
    }
    fun input():SingInput{
        current();check(file.isFile&&!Files.isSymbolicLink(file.toPath())&&file.canonicalFile.parentFile==directory)
        return SingInput(file){release()}
    }
    companion object{
        fun cleanup(directory:File){directory.listFiles()?.filter{it.name.matches(Regex("(sing-source-[0-9a-f-]{36}\\.(audio|cancel)|analysis-input-[0-9a-f-]{36})"))}?.forEach{Files.deleteIfExists(it.toPath())}}
    }
}
