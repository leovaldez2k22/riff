package com.musicglass.personal.watch

import android.content.Context
import com.musicglass.personal.OkHttpStreamDataSource
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Channels whose videos are made by AI, from AiSList (CC BY-NC 4.0), which volunteers keep. The phone fetches the whole list
 * and looks channels up in it itself, so nobody learns what is watched. Kept as one number for each channel.
 */
internal class MadeChannels(private val sorted: LongArray) {
    val size get() = sorted.size
    fun has(channel: String) = sorted.binarySearch(numberOf(channel)) >= 0

    companion object {
        /** Null until it was fetched once; lists show everything until then. */
        @Volatile var now: MadeChannels? = null; private set
        private const val ADDRESS = "https://raw.githubusercontent.com/Override92/AiSList/main/AiSList/aislist_blocklist_channelids.txt"
        private val WEEK = TimeUnit.DAYS.toMillis(7)
        private const val LEAST = 1_000
        internal fun of(lines: Sequence<String>) = MadeChannels(lines.map(String::trim).filter { it.length == 24 && it.startsWith("UC") }.map(::numberOf).toList().toLongArray().apply { sort() })
        private fun numberOf(channel: String): Long { var hash = -3750763034362895579L; for (c in channel) { hash = hash xor c.code.toLong(); hash *= 1099511628211L }; return hash }

        /** Without internet, or when what comes is no list, the old one stays. */
        private fun fetch(file: File) { try {
            OkHttpStreamDataSource.client().newCall(Request.Builder().url(ADDRESS).build()).execute().use { answer -> if (!answer.isSuccessful) return@use
                val coming = File(file.path + ".new"); answer.body.byteStream().use { from -> coming.outputStream().use(from::copyTo) }
                val list = coming.useLines { of(it) }; if (list.size >= LEAST && coming.renameTo(file)) now = list else coming.delete() } } catch (_: IOException) { } }

        /** The kept list at once, and a new one when it is a week old. */
        suspend fun ready(context: Context): Boolean = withContext(Dispatchers.IO) {
            val file = File(context.filesDir, "made-channels.txt")
            if (now == null && file.exists()) now = runCatching { file.useLines { of(it) } }.getOrNull()
            if (now == null || System.currentTimeMillis() - file.lastModified() > WEEK) fetch(file)
            now != null }
    }
}
