package com.musicglass.personal

import kotlinx.coroutines.delay
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What is on air, for the life of the process. The last building is there at once; then the channels are asked three at a time
 * and each lights its own windows. One that fails keeps what it showed, or stays dark.
 */
internal class RadioDirectory(private val file: File, private val channels: List<RadioChannel> = radioChannels, private val now: () -> Long = System::currentTimeMillis,
    private val ask: suspend (RadioChannel) -> List<ProviderHomeCard>?) {
    /** The stations of each channel that has answered, by its handle. */
    val answers = mutableStateMapOf<String, List<RadioStation>>()
    var busy by mutableStateOf(false); private set
    /** Nothing could be reached and there is nothing older to show. */
    var failed by mutableStateOf(false); private set
    /** While a station is being tuned in, the channels wait: its lookup needs the line and the processor more. */
    var hold by mutableStateOf(false)
    private var askedAt = 0L; private var read = false
    private val one = Mutex()

    /** Reads the last building and asks again when it is not fresh, or when [force]. */
    suspend fun load(force: Boolean = false) {
        if (!one.tryLock()) return
        try {
            if (!read) { withContext(Dispatchers.IO) { try { readRadio(file.readText(), channels) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }
                ?.let { (saved, at) -> saved.forEach { (handle, stations) -> if (handle !in answers) answers[handle] = stations }; if (now() - at in 0..FRESH_MS) askedAt = at }; read = true }
            if (!force && now() - askedAt in 0..FRESH_MS && answers.isNotEmpty()) return
            busy = true; failed = false
            val gate = Semaphore(3); var reached = 0
            // Told a few at a time: each telling sorts the whole building anew. Locked, as the channels need not answer on one thread.
            val came = LinkedHashMap<String, List<RadioStation>>()
            fun tell() { val some = synchronized(came) { LinkedHashMap(came).also { came.clear() } }; if (some.isNotEmpty()) answers.putAll(some) }
            coroutineScope {
                val teller = launch { while (true) { delay(TELL_MS); tell() } }
                coroutineScope { channels.forEach { channel -> launch { gate.withPermit {
                    snapshotFlow { hold }.first { !it }
                    val cards = ask(channel)
                    if (cards != null) { val stations = radioStations(cards, channel); synchronized(came) { reached++; came[channel.handle] = stations }; if (answers.isEmpty()) tell() }
                } } } }
                teller.cancel(); tell()
            }
            if (reached > 0) { askedAt = now(); val text = writeRadio(answers.toMap(), askedAt)
                withContext(Dispatchers.IO) { try { file.writeText(text) } catch (e: CancellationException) { throw e } catch (_: Exception) { } } }
            failed = reached == 0 && answers.values.all { it.isEmpty() }
        } finally { busy = false; one.unlock() }
    }
    companion object {
        /** How long a listener count and a live picture are good for. */
        const val FRESH_MS = 10 * 60_000L
        private const val TELL_MS = 400L
        private val all = java.util.WeakHashMap<YouTubeMusicProvider, RadioDirectory>()
        fun get(context: Context, provider: YouTubeMusicProvider) = synchronized(all) { all.getOrPut(provider) { RadioDirectory(File(context.applicationContext.filesDir, "radio_building.json")) { provider.radioChannel(it) } } }
    }
}

/** The stations kept with the heart, on this phone, for each account. The newest is first. */
internal class KeptRooms(context: Context, private val scope: () -> String) {
    private val prefs = context.applicationContext.getSharedPreferences("radio_rooms", Context.MODE_PRIVATE)
    private val loaded = mutableStateMapOf<String, List<KeptRoom>>()
    val rooms: List<KeptRoom> get() = scope().let { loaded[it] ?: read(it) }
    private fun read(owner: String): List<KeptRoom> = try { JSONArray(prefs.getString(owner, "[]")).let { a -> (0 until a.length()).map(a::getJSONObject).map { KeptRoom(it.getString("handle"), it.getString("channel"), it.getString("title"), it.getString("id")) } } } catch (_: org.json.JSONException) { emptyList() }
    private fun write(next: List<KeptRoom>) { val owner = scope(); loaded[owner] = next
        prefs.edit().putString(owner, JSONArray().apply { next.forEach { put(JSONObject().put("handle", it.handle).put("channel", it.channel).put("title", it.title).put("id", it.id)) } }.toString()).apply() }
    fun toggle(station: RadioStation): Boolean { val had = keeps(rooms, station); write(if (had) rooms.filterNot { keeps(listOf(it), station) } else (listOf(station.kept()) + rooms).take(MOST)); return !had }
    fun drop(room: KeptRoom) = write(rooms - room)
    companion object {
        const val MOST = 30
        private val all = java.util.WeakHashMap<YouTubeMusicProvider, KeptRooms>()
        fun get(context: Context, provider: YouTubeMusicProvider) = synchronized(all) { all.getOrPut(provider) { KeptRooms(context) { provider.accountScopeKey() ?: "phone" } } }
    }
}
