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
    val selectedFolder:String @Synchronized get()=selected
    init {
        if(index.isFile) {
            require(index.length()<=2_000_000){"Download location index is too large"}
            val json=Json.parseToJsonElement(index.readText(Charsets.UTF_8)).jsonObject
            selected=json.getValue("selected").jsonPrimitive.content
            json.getValue("jobs").jsonObject.forEach{(key,value)->require(key.matches(Regex("[a-f0-9]{64}")));folders[key]=value.jsonPrimitive.content}
            require(folders.size<=2000)
        }
        // Owner pass, 27 November 2026: the chosen folder was an old preview build's, since deleted, so every download
        // failed to write and Retry failed again. A chosen folder that is gone falls back to Riff's own.
        if(!File(selected).isDirectory){selected=root.canonicalPath;try{persist()}catch(_:Exception){}}
    }
    private fun key(scope:String,id:String)=com.musicglass.data.SqliteLibraryRepository.digest(scope+"\u0000"+id)
    // A job's own folder that has since gone (nothing of it is left there) writes to the chosen one instead.
    @Synchronized fun folder(scope:String,id:String):File{val own=folders[key(scope,id)]?:return File(root.canonicalPath);return File(own.takeIf{File(it).isDirectory}?:selected)}
    @Synchronized fun retain(jobs:Set<Pair<String,String>>) {
        val known=jobs.map{key(it.first,it.second)}.toSet()
        val old=folders.toMap()
        if(folders.keys.removeAll{it !in known})try{persist()}catch(error:Exception){folders.clear();folders.putAll(old);throw error}
    }
    @Synchronized fun bind(scope:String,id:String) {
        val key=key(scope,id)
        if(key !in folders){require(folders.size<2000){"Download location limit reached"};val prior=folders.toMap();folders[key]=selected;try{persist()}catch(error:Exception){folders.clear();folders.putAll(prior);throw error}}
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
}
