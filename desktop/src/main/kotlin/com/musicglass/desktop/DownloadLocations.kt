package com.musicglass.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import kotlinx.serialization.json.*

/** Existing jobs keep their directory. A folder choice affects only newly requested identities. */
internal class DownloadLocations(private val root:File) {
    private val index=File(root,"locations.json")
    private var selected=root.canonicalPath
    private val folders=linkedMapOf<String,String>()
    val selectedFolder:String @Synchronized get()=target()
    init {
        if(index.isFile) {
            require(index.length()<=MAX_INDEX_BYTES){"Download location index is too large"}
            val json=Json.parseToJsonElement(index.readText(Charsets.UTF_8)).jsonObject
            selected=json.getValue("selected").jsonPrimitive.content
            json.getValue("jobs").jsonObject.forEach{(key,value)->require(key.matches(Regex("[a-f0-9]{64}")));folders[key]=value.jsonPrimitive.content}
            require(folders.size<=MAX_FOLDERS)
        }
    }
    // Owner pass, 27 November 2026: the chosen folder was an old preview build's, since deleted, so every download failed
    // to write and Retry failed again. While the chosen folder is missing, new writes go to Riff's own; the choice itself
    // is kept, so a drive that comes back is used again.
    private fun target()=selected.takeIf{File(it).isDirectory}?:root.canonicalPath
    private fun key(scope:String,id:String)=com.musicglass.data.SqliteLibraryRepository.digest(scope+"\u0000"+id)
    @Synchronized fun folder(scope:String,id:String)=File(folders[key(scope,id)]?:root.canonicalPath)
    /** Before a transfer writes: a job whose folder is missing (no file of it can be there) moves to the chosen folder. */
    @Synchronized fun reroute(scope:String,id:String){
        val key=key(scope,id);val own=folders[key]?:return
        if(File(own).isDirectory)return
        val prior=folders.toMap();folders[key]=target();try{persist()}catch(error:Exception){folders.clear();folders.putAll(prior);throw error}
    }
    @Synchronized fun retain(jobs:Set<Pair<String,String>>) {
        val known=jobs.map{key(it.first,it.second)}.toSet()
        val old=folders.toMap()
        if(folders.keys.removeAll{it !in known})try{persist()}catch(error:Exception){folders.clear();folders.putAll(old);throw error}
    }
    @Synchronized fun bind(scope:String,id:String)=bindAll(listOf(scope to id))
    /** One save of the index for the whole selection (K8). */
    @Synchronized fun bindAll(jobs:List<Pair<String,String>>) {
        val missing=jobs.map{key(it.first,it.second)}.distinct().filter{it !in folders}
        if(missing.isEmpty())return
        require(folders.size+missing.size<=MAX_FOLDERS){"Riff can keep track of $MAX_FOLDERS downloaded songs"}
        val prior=folders.toMap();val folder=target();missing.forEach{folders[it]=folder}
        try{persist()}catch(error:Exception){folders.clear();folders.putAll(prior);throw error}
    }
    @Synchronized fun select(folder:File) {
        val canonical=folder.canonicalFile
        require(canonical.isDirectory&&canonical.canWrite()){"Choose a writable existing folder"}
        val old=selected;selected=canonical.path
        try{persist()}catch(error:Exception){selected=old;throw error}
    }
    private fun persist() {
        check(root.mkdirs()||root.isDirectory)
        val temp=File.createTempFile("download-locations-",".partial",root)
        try{temp.writeText(buildJsonObject{put("selected",selected);put("jobs",JsonObject(folders.mapValues{JsonPrimitive(it.value)}))}.toString(),Charsets.UTF_8);Files.move(temp.toPath(),index.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)}finally{temp.delete()}
    }
    private companion object { const val MAX_FOLDERS=20_000; const val MAX_INDEX_BYTES=16_000_000L }
}
