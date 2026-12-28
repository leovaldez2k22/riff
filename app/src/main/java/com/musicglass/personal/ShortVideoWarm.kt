package com.musicglass.personal

import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrVideoStream
import io.ktor.client.HttpClient
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The picture of the Short about to be seen is fetched from its first byte while the one before still plays (owner, 28
 * December 2026). The measurements said where a Short's wait is: its address is resolved in a few milliseconds and it is
 * prepared in about a hundred, but the first answer of its SABR video took one to two seconds, and the first frame came
 * only after it. The download goes in under the name the player will look for (QueueCoordinator names a Short's SABR
 * video by [key]), so opening it reads what has already arrived instead of asking YouTube again.
 */
@OptIn(ExperimentalSabrApi::class)
internal object ShortVideoWarm {
    /** The name a Short's SABR video is kept under, in the queue and here alike. A host's letters only: lowercase, no underscore. */
    fun key(videoId: String) = "short-" + videoId.lowercase().replace('_', '-')
    /** Whether an acquisition is a Short's warm-fetch, which a new queue leaves standing (it lets itself go by its timer). */
    fun isWarm(name: String) = name.startsWith("sabrvideo:short-")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http: HttpClient by lazy { SabrServers.client() }
    /** What was asked for, by key, and when: the same ask is not made twice in a moment. */
    private val asked = ConcurrentHashMap<String, Long>()
    private const val AGAIN_MS = 30_000L
    /** How long a download nobody has taken over is kept before it is let go (a Short may play that long). */
    private const val KEEP_MS = 60_000L

    /** [stream] carries a SABR video: its first bytes are fetched for [videoId], for the player to find. */
    fun start(stream: ProviderStream, videoId: String) {
        val bootstrap = stream.sabrVideoBootstrap
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "short_warm begin sabr=${bootstrap != null} direct=${stream.videoUrl != null}")
        if (bootstrap == null) return
        val key = key(videoId); val now = System.currentTimeMillis()
        val before = asked.put(key, now) ?: 0L
        if (before != 0L && now - before < AGAIN_MS) return
        val name = "sabrvideo:$key"
        scope.launch {
            val held = try { SabrAcquisitions.attach(name, 0L) { emit ->
                SabrServers.stream(http, bootstrap.serverAbrStreamingUrl) { own -> SabrVideoStream(own, bootstrap, onResponse = {}, initialPlayerTimeMs = 0).chunks() }
                    .collect { chunk -> emit(chunk.data) }
            } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "short_warm failed ${e.javaClass.simpleName}"); return@launch }
            if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "short_warm attached readers=${held.readerCount}")
            delay(KEEP_MS); held.detach()
        }
    }

    /** The Shorts are left: what was fetched for the ones not reached is let go. */
    fun forget(videoId: String) { asked.remove(key(videoId)); SabrAcquisitions.close("sabrvideo:${key(videoId)}") }
}
