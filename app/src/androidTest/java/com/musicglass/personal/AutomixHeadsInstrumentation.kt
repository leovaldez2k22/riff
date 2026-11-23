package com.musicglass.personal

import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Automix plan 2.1's acceptance on the phone: blends into first-time streams should have a head read from what is
 * cached (`head!=none` in the `automix_plan` line) for 80 % of them on Wi-Fi. Plays a queue of streamed songs found by
 * search that have no kept head, in Automix (Riff+) or Smart (Riff), seeking each to 40 s before its end so the next
 * blends in, and counts the plan lines of the blends. Reads the provider and plays; writes nothing to the account. The
 * owner's settings and saved queue are put back (paused) afterwards. Run on the side-by-side debug build only, with the
 * phone muted:
 *   adb shell am instrument -w [-e songs 12] [-e queries "a|b"] [-e fresh false] com.musicglass.personal.debug.test/com.musicglass.personal.AutomixHeadsInstrumentation
 * Plan 3.4's acceptance uses it too, with `fresh false` (songs heard before are welcome) and up to 60 songs: each blend's
 * `crossfade_timing` line, gathered as the run goes since the event log keeps only its last 200 lines.
 * Plan 0.1's per-source runs and 1.11's album: `-e mode automix|smart|crossfade`, `-e left 40000` (how long before
 * each song's end it is sought to; short leaves the next song no time to load ahead, so it plays from the network),
 * `-e download true` (the songs are downloaded into this debug build first, so they play from files) and
 * `-e album "query"` (the first album found, in its order, instead of the searched songs).
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class AutomixHeadsInstrumentation : Instrumentation() {
    private var songs = 12
    private var fresh = true
    private var queries = listOf("bossa nova classics", "synthwave", "funk 70s", "indie folk", "city pop", "afrobeats")
    private var modeWire: String? = null
    private var leftMs = 40_000L
    private var download = false
    private var album: String? = null
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        arguments?.getString("songs")?.toIntOrNull()?.let { songs = it.coerceIn(3, 60) }
        arguments?.getString("fresh")?.let { fresh = it != "false" }
        arguments?.getString("queries")?.split('|')?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { queries = it }
        modeWire = arguments?.getString("mode")
        arguments?.getString("left")?.toLongOrNull()?.let { leftMs = it.coerceIn(5_000L, 120_000L) }
        download = arguments?.getString("download") == "true"
        album = arguments?.getString("album")?.takeIf { it.isNotBlank() }
        start()
    }

    private fun status(key: String, value: String) { android.util.Log.i("AutomixHeads", "$key=$value"); sendStatus(1, Bundle().apply { putString(key, value) }) }

    override fun onStart() {
        val result = Bundle()
        androidx.test.platform.app.InstrumentationRegistry.registerInstance(this, Bundle())
        val context = targetContext
        val crossfade = context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)
        val savedPrefs = crossfade.all
        val savedQueue = phoneSavedQueue(context)
        try {
            // The phone freezes an app with nothing on screen, so the app stays in front, with its screen kept on.
            val activity = startActivitySync(android.content.Intent(context, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            runOnMainSync { activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            val mode = BlendMode.entries.firstOrNull { it.wire == modeWire } ?: if (Edition.plus) BlendMode.Automix else BlendMode.Smart
            check(crossfade.edit().putBoolean("enabled", true).putString(BLEND_MODE_KEY, mode.wire).commit())
            runOnMainSync { CrossfadeSettings.get(context).reload() }
            val provider = YouTubeMusicProvider.shared(context)
            val heads = AnalysisStore.get(context)
            runBlocking {
                val found = LinkedHashMap<String, ProviderTrack>()
                album?.let { q ->
                    val card = provider.discover(q, "Albums").getOrThrow().cards.first { it.browseId != null }
                    val page = provider.browseCatalog(card.browseId!!).getOrThrow()
                    // As the album screen plays it (ImmersiveCollection): each song carries the album's id and title.
                    page.albumTracks.mapNotNull { it.track()?.copy(albumId = card.browseId, album = page.title) }.forEach { found.putIfAbsent(it.videoId, it) }
                    status("album", "${card.title} / ${card.subtitle}: ${found.size} songs")
                }
                if (album == null) for (q in queries) {
                    val answer = provider.search(q)
                    val tracks = answer.getOrNull().orEmpty()
                    status("search", "${tracks.size} results, ${tracks.count { it.isMusic && !it.isLive }} songs, ${tracks.count { it.durationMs != null }} with a length${answer.exceptionOrNull()?.let { " error=" + it::class.java.simpleName } ?: ""}")
                    tracks.filter { it.isMusic && !it.isLive && (it.durationMs ?: 200_000L) in 120_000L..420_000L && (!fresh || heads.read("yt:${it.videoId}:head", Edition.plus) == null) }
                        .take(3).forEach { found.putIfAbsent(it.videoId, it) }
                    if (found.size >= songs) break
                }
                val queue = found.values.take(songs)
                check(queue.size >= 3) { "too few first-time songs found: ${queue.size}" }
                status("queue", "${queue.size} songs, mode=${mode.wire}, left=${leftMs}")
                if (download) {
                    val store = OfflineMusicStore.get(context)
                    check(store.canSave) { "this build cannot save downloads" }
                    store.enqueueSongs(queue)
                    DownloadCoordinator.start(context)
                    val done = withTimeoutOrNull(20 * 60_000L) {
                        while (queue.any { store.audio(store.currentScope, it.videoId) == null }) delay(2_000)
                    }
                    status("download", "${queue.count { store.audio(store.currentScope, it.videoId) != null }} of ${queue.size}${if (done == null) " (timed out)" else ""}")
                }
                val gateway = withContext(Dispatchers.Main) { MusicPlaybackGateway(context) }
                withTimeout(15_000) { while (!withContext(Dispatchers.Main) { gateway.state.ready }) delay(50) }
                val controller = withContext(Dispatchers.IO) {
                    withContext(Dispatchers.Main) { MediaController.Builder(context, SessionToken(context, android.content.ComponentName(context, MusicPlaybackService::class.java))).buildAsync() }
                        .get(15, java.util.concurrent.TimeUnit.SECONDS)
                }
                try {
                    val started = System.currentTimeMillis()
                    val kept = LinkedHashSet<String>()
                    fun gather() = PlaybackEventLog(context).recent().filter { line -> line.substringBefore(' ').toLongOrNull()?.let { it >= started } == true &&
                        line.substringAfter(' ').let { it.startsWith("automix_plan") || it.startsWith("automix_analysis part=head") || it.startsWith("crossfade_timing") || it.startsWith("crossfade_skipped") } }.forEach { kept += it }
                    withContext(Dispatchers.Main) { gateway.playCollection(queue, 0, "Automix 2.1 check", false) }
                    for (i in queue.indices) {
                        val id = "yt:${queue[i].videoId}"
                        // Wait for the song to play (a stream may take a while to start, or fail and be skipped).
                        val playing = withTimeoutOrNull(60_000) {
                            while (true) {
                                val ok = withContext(Dispatchers.Main) { controller.currentMediaItem?.mediaId == id && controller.isPlaying && controller.playbackState == Player.STATE_READY && controller.duration > 0 }
                                if (ok) break
                                if (withContext(Dispatchers.Main) { queue.drop(i + 1).any { "yt:${it.videoId}" == controller.currentMediaItem?.mediaId } }) return@withTimeoutOrNull false
                                delay(250)
                            }
                            true
                        }
                        gather()
                        if (playing != true) { status("song$i", "did not play"); continue }
                        if (i == queue.lastIndex) break
                        // A listener's full song lets the next one preload longer; 40 s before the end is the short case.
                        delay(5_000)
                        withContext(Dispatchers.Main) { if (controller.duration > leftMs + 10_000) controller.seekTo(controller.duration - leftMs) }
                        val next = "yt:${queue[i + 1].videoId}"
                        withTimeoutOrNull(90_000) { while (withContext(Dispatchers.Main) { controller.currentMediaItem?.mediaId } != next) delay(250) }
                    }
                    delay(3_000)
                    gather()
                    val lines = kept.map { it.substringAfter(' ') }
                    val plans = lines.filter { it.startsWith("automix_plan") }
                    val withHead = plans.count { !it.contains("head=none") }
                    plans.forEachIndexed { n, p -> status("plan$n", p.take(300)) }
                    lines.filter { it.startsWith("automix_analysis part=head") }.forEachIndexed { n, p -> status("head$n", p.take(200)) }
                    lines.filter { it.startsWith("crossfade_timing") }.forEachIndexed { n, p -> status("timing$n", p.take(300)) }
                    lines.filter { it.startsWith("crossfade_skipped") }.forEachIndexed { n, p -> status("skipped$n", p.take(200)) }
                    status("blends", "${plans.size}, with a head ${withHead}")
                    result.putString("blends", "${plans.size}"); result.putString("withHead", "$withHead")
                } finally {
                    withContext(Dispatchers.Main) { controller.pause() }
                    if (savedQueue != null) {
                        val file = java.io.File(context.cacheDir, "queue-request-${java.util.UUID.randomUUID()}.json").apply { writeText(encodePlaybackSnapshot(savedQueue)) }
                        withContext(Dispatchers.Main) {
                            controller.sendCustomCommand(SessionCommand(PLAY_CATALOG_QUEUE, Bundle.EMPTY), Bundle().apply { putString("queueFile", file.name); putBoolean("autoplay", false) })
                        }.get(10, java.util.concurrent.TimeUnit.SECONDS)
                    }
                    withContext(Dispatchers.Main) { controller.release() }
                }
            }
            finish(android.app.Activity.RESULT_OK, result)
        } catch (e: Throwable) {
            result.putString("error", "${e::class.java.simpleName}: ${e.message}")
            finish(android.app.Activity.RESULT_CANCELED, result)
        } finally {
            crossfade.edit().clear().apply {
                savedPrefs.forEach { (k, v) -> when (v) { is Boolean -> putBoolean(k, v); is Int -> putInt(k, v); is Long -> putLong(k, v); is Float -> putFloat(k, v); is String -> putString(k, v) } }
            }.commit()
            runOnMainSync { CrossfadeSettings.get(context).reload() }
        }
    }
}
