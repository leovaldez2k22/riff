package com.musicglass.desktop

import com.musicglass.data.DownloadState
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

/** Feature 35: a playlist whose new songs download by themselves, up to [limitBytes]. [full]: the limit keeps some out. */
internal data class KeptPlaylist(val id: String, val title: String, val limitBytes: Long, val accountScope: String? = null, val onThisPc: Boolean = false, val full: Boolean = false)

private const val GIB = 1024L * 1024 * 1024
/** What the listener can choose from; all downloads together have a limit of their own ([DOWNLOADS_LIMIT]). */
internal val KEEP_LIMITS = listOf(GIB / 2, GIB, 2 * GIB, 4 * GIB)
internal const val DOWNLOADS_LIMIT = 8 * GIB
internal const val MAX_KEPT_PLAYLISTS = 50

/** A song's size before it is known: 160 kbit/s, and four minutes where the length is unknown. */
internal fun guessedBytes(song: SongItem): Long = (song.durationMs.takeIf { it > 0 } ?: 240_000L) * 20

internal class KeptPlan(val songs: List<SongItem>, val full: Boolean)
/**
 * The songs to download now, in the playlist's order. A song in [asked] was asked for before: if it is not in [sizes] any
 * more the listener removed it, and it stays away.
 */
internal fun keptPlan(songs: List<SongItem>, asked: Set<String>, sizes: Map<String, Long>, limit: Long): KeptPlan {
    val own = songs.filter(::canDownloadSong).distinctBy { it.id }
    var used = own.sumOf { song -> sizes[song.id]?.let { if (it > 0) it else guessedBytes(song) } ?: 0L }
    val wanted = ArrayList<SongItem>()
    for (song in own) {
        if (song.id in sizes || song.id in asked) continue
        used += guessedBytes(song)
        if (used > limit) return KeptPlan(wanted, true)
        wanted += song
    }
    return KeptPlan(wanted, false)
}

internal class KeptDownloads(private val host: HostContext) {
    private val file = File(host.directory, "kept-playlists.json")
    private val asked = HashMap<String, Set<String>>()
    private val checkedAt = HashMap<String, Long>()
    private val lane = Mutex()
    /** Tests: scripted songs instead of the playlist's own. */
    internal var songs: (suspend (KeptPlaylist) -> List<SongItem>?)? = null

    fun start() {
        if (host.library == null) return
        host.scope.launch(Dispatchers.IO) {
            val lists = read()
            if (lists.isNotEmpty()) host.enqueue { host.mutableState.value = host.snapshot.copy(keptPlaylists = (host.snapshot.keptPlaylists + lists).distinctBy { it.id }) }
            delay(FIRST_CHECK_MS) // motion: loop
            while (isActive) { host.snapshot.keptPlaylists.forEach { check(it) }; delay(CHECK_EVERY_MS) } // motion: loop
        }
        // A playlist on this PC is looked at soon after it changes.
        host.scope.launch(Dispatchers.IO) {
            host.state.map { it.libraryPlaylists }.distinctUntilChanged().collectLatest { delay(CHANGE_REST_MS); host.snapshot.keptPlaylists.filter { it.onThisPc }.forEach { check(it) } } // motion: loop
        }
    }

    /** Actor. */
    fun keep(list: KeptPlaylist): Unit = with(host) {
        checkNotNull(downloads) { "Downloads need local storage" }
        val had = snapshot.keptPlaylists.any { it.id == list.id }
        if (!had && snapshot.keptPlaylists.size >= MAX_KEPT_PLAYLISTS) { say("Riff keeps up to $MAX_KEPT_PLAYLISTS playlists downloaded"); return }
        mutableState.value = snapshot.copy(keptPlaylists = snapshot.keptPlaylists.filterNot { it.id == list.id } + list)
        say("Keeping ${list.title} downloaded, up to ${downloadSizeText(list.limitBytes)}")
        scope.launch(Dispatchers.IO) { save(); check(list, now = true) }
    }
    /** Actor. What is downloaded stays. */
    fun stop(id: String): Unit = with(host) {
        val list = snapshot.keptPlaylists.firstOrNull { it.id == id } ?: return
        mutableState.value = snapshot.copy(keptPlaylists = snapshot.keptPlaylists - list)
        say("New songs of ${list.title} no longer download by themselves")
        scope.launch(Dispatchers.IO) { lane.withLock { asked -= id; checkedAt -= id }; save() }
    }

    internal suspend fun check(list: KeptPlaylist, now: Boolean = false): Unit = lane.withLock {
        val manager = host.downloads ?: return
        fun kept() = host.snapshot.keptPlaylists.any { it.id == list.id }
        if (!kept() || (!now && !list.onThisPc && System.currentTimeMillis() - (checkedAt[list.id] ?: 0) < ONLINE_EVERY_MS)) return
        // A connection with a data limit is left for what the listener asks for.
        if (!now && WindowsNetworkCost.current().let { it.flags != null && !it.unmetered }) return
        val all = try { (songs ?: ::read)(list) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null } ?: return
        fun jobs() = manager.repository.list().filter { it.state != DownloadState.Removing }.associate { it.trackId to maxOf(it.bytes, it.total) }
        val before = jobs(); val known = asked[list.id].orEmpty()
        val plan = keptPlan(all, known, before, list.limitBytes)
        if (!kept()) return
        if (plan.songs.isNotEmpty()) manager.requestAll(plan.songs)
        val there = if (plan.songs.isEmpty()) before else jobs()
        checkedAt[list.id] = System.currentTimeMillis()
        asked[list.id] = known + all.map { it.id }.filter { it in there }
        if (asked[list.id] != known) save()
        host.enqueue {
            val at = host.snapshot.keptPlaylists.indexOfFirst { it.id == list.id }
            if (at >= 0 && host.snapshot.keptPlaylists[at].full != plan.full)
                host.mutableState.value = host.snapshot.copy(keptPlaylists = host.snapshot.keptPlaylists.toMutableList().also { it[at] = it[at].copy(full = plan.full) })
        }
    }

    /** Null while its songs cannot be read: signed out of its account, offline, or the playlist is gone. */
    private suspend fun read(list: KeptPlaylist): List<SongItem>? = with(host) {
        if (list.onThisPc) {
            val data = library ?: return null
            val own = snapshot.libraryPlaylists.firstOrNull { it.id == list.id } ?: return null
            return allPages { limit, offset -> data.playlists.entries(own.scope, own.storageId ?: own.id, limit, offset) }.map { data.song(it.track) }
        }
        val lease = list.accountScope?.takeIf { it.startsWith("account_") }?.let { owner -> musicSessions.lease(accounts.token.value)?.takeIf { it.token.scope == owner } ?: return null }
        val owner = lease?.token?.scope ?: com.musicglass.data.Scopes.GUEST
        val found = ArrayList<SongItem>(); val seen = HashSet<String>(); var cursor: String? = null
        do {
            val page = providerPage(DesktopCommand.BrowseProvider(list.id, cursor, accountScope = lease?.token?.scope), lease)
            found += page.cards.filter { it.videoId != null }.map { it.listed(owner) }
            cursor = page.next?.takeIf(seen::add)
        } while (cursor != null && found.size < 5000)
        found
    }

    private fun HostContext.say(words: String) { mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = words) }

    private fun read(): List<KeptPlaylist> = runCatching {
        Json.parseToJsonElement(file.readText()).jsonObject.getValue("playlists").jsonArray.take(MAX_KEPT_PLAYLISTS).mapNotNull { row ->
            val json = row.jsonObject; fun text(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull
            val id = text("id")?.takeIf { it.isNotBlank() && it.length <= 300 } ?: return@mapNotNull null
            asked[id] = json["asked"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty().toSet()
            KeptPlaylist(id, text("title").orEmpty().take(300), text("limit")?.toLongOrNull()?.takeIf { it in KEEP_LIMITS } ?: KEEP_LIMITS.first(), text("account"), text("pc") == "true")
        }
    }.getOrDefault(emptyList())
    @Synchronized private fun save() {
        val lists = host.snapshot.keptPlaylists
        runCatching {
            if (lists.isEmpty() && !file.exists()) return
            val text = buildJsonObject { put("version", 1); put("playlists", JsonArray(lists.map { list -> buildJsonObject {
                put("id", list.id); put("title", list.title); put("limit", list.limitBytes); list.accountScope?.let { put("account", it) }; put("pc", list.onThisPc)
                put("asked", JsonArray(asked[list.id].orEmpty().map(::JsonPrimitive)))
            } })) }.toString()
            val part = File(file.parentFile, file.name + ".part"); part.writeText(text)
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
    private companion object {
        const val FIRST_CHECK_MS = 90_000L
        const val CHECK_EVERY_MS = 30 * 60_000L
        const val ONLINE_EVERY_MS = 6 * 60 * 60_000L
        const val CHANGE_REST_MS = 5_000L
    }
}

internal const val FORGOTTEN_AFTER_DAYS = 90L
/**
 * Feature 12: finished downloads not played for three months, the largest first. A song that was never played is not
 * suggested: nothing says it is forgotten and not kept for later.
 */
internal fun forgottenDownloads(rows: List<DesktopDownloadItem>, lastDay: Map<String, Long>, today: Long): List<DesktopDownloadItem> = rows.filter { row ->
    row.job.state == DownloadState.Complete && lastDay[row.job.trackId]?.let { today - it >= FORGOTTEN_AFTER_DAYS } == true &&
        today - row.job.updatedMs / 86_400_000L >= FORGOTTEN_AFTER_DAYS
}.sortedByDescending { it.job.bytes }
