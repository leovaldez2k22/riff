package com.musicglass.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Public background metadata only: thirty days, 200 answers, 64 KiB each. */
class BackgroundPayloadCache(private val directory:File, private val now:()->Long=System::currentTimeMillis) {
    companion object { const val KEEP_MS=30L*86400000; const val MAX_BYTES=65536; const val MAX_ENTRIES=200 }
    private fun file(key:String)=File(directory,MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}+".json")
    @Synchronized fun get(key:String):String? = runCatching {
        val f=file(key);val age=now()-f.lastModified()
        if(!f.isFile || f.length()>MAX_BYTES || age !in 0..KEEP_MS) null else f.readText(Charsets.UTF_8)
    }.getOrNull()
    @Synchronized fun put(key:String,payload:String) {
        val bytes=payload.toByteArray(Charsets.UTF_8);require(bytes.size<=MAX_BYTES)
        directory.mkdirs();val temp=File.createTempFile("background-", ".tmp",directory)
        try {
            Files.write(temp.toPath(),bytes)
            Files.move(temp.toPath(),file(key).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            file(key).setLastModified(now())
        } finally { temp.delete() }
        directory.listFiles { f -> f.isFile && Regex("[0-9a-f]{64}\\.json").matches(f.name) }?.sortedByDescending { it.lastModified() }?.drop(MAX_ENTRIES)?.forEach { it.delete() }
    }
}
