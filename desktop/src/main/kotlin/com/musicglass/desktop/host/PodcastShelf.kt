package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/** What a half-heard episode is called (feature 40): the page knows it only while the feed still names the episode. */
@Immutable
internal data class EpisodeName(val title: String, val show: String = "", val showId: String? = null, val picture: String? = null)

/** An episode of a followed show; [day] is when it came out, in days since 1970, so its age stays true in the saved copy. */
@Immutable
internal data class FollowedEpisode(val episode: Episode, val day: Long? = null)
/** Feature 41: a show followed on this PC, with the newest episodes last seen. */
@Immutable
internal data class FollowedShow(val id: String, val title: String, val byline: String = "", val picture: String? = null, val episodes: List<FollowedEpisode> = emptyList()) {
    val card get() = ProviderHomeCard(title, byline, picture, browseId = id, kind = CatalogKind.Podcast)
}
internal const val MAX_FOLLOWED_SHOWS = 100
private const val EPISODES_PER_SHOW = 6
private const val SHOW_CHECK_MS = 60 * 60_000L
private const val NAMES_KEPT = 400

/** The newest episodes of every followed show, newest first; one with an unknown day comes last. */
internal fun newestFollowed(shows: List<FollowedShow>, limit: Int = 24): List<FollowedEpisode> =
    shows.flatMap { it.episodes }.distinctBy { it.episode.id }.sortedByDescending { it.day ?: Long.MIN_VALUE }.take(limit)

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun encodeFollowed(shows: List<FollowedShow>): JsonElement = JsonArray(shows.map { show -> buildJsonObject {
    put("id", show.id); put("title", show.title); put("byline", show.byline); show.picture?.let { put("picture", it) }
    put("episodes", JsonArray(show.episodes.map { (e, day) -> buildJsonObject {
        put("id", e.id); put("title", e.title); e.picture?.let { put("picture", it) }; put("seconds", e.seconds); day?.let { put("day", it) }
    } }))
} })
internal fun decodeFollowed(value: JsonElement): List<FollowedShow> = (value as? JsonArray).orEmpty().take(MAX_FOLLOWED_SHOWS).mapNotNull { node ->
    val o = node as? JsonObject ?: return@mapNotNull null
    val id = o.text("id")?.takeIf { showId(it) && it.length < 300 } ?: return@mapNotNull null
    val title = o.text("title").orEmpty()
    FollowedShow(id, title, o.text("byline").orEmpty(), o.text("picture"), (o["episodes"] as? JsonArray).orEmpty().take(EPISODES_PER_SHOW).mapNotNull { row ->
        val e = row as? JsonObject ?: return@mapNotNull null
        FollowedEpisode(Episode(e.text("id")?.takeIf(PLAYABLE_ID::matches) ?: return@mapNotNull null, e.text("title").orEmpty(), title, id, e.text("picture"),
            (e["seconds"] as? JsonPrimitive)?.intOrNull ?: 0), (e["day"] as? JsonPrimitive)?.longOrNull)
    })
}

/** Features 33, 40 and 41: whole shows, the names of half-heard episodes, and the shows followed on this PC. */
internal class PodcastShelf(private val host: HostContext) {
    private val followedFile = File(host.directory, "followed-shows.json")
    private val namesFile = File(host.directory, "episode-names.json")
    private val names = LinkedHashMap<String, EpisodeName>()
    private val askedNames = HashSet<String>()
    private val checkedAt = ConcurrentHashMap<String, Long>()
    private val writing = Any()
    private var job: Job? = null
    /** Tests: scripted pages and names instead of YouTube Music's. */
    internal var pages: (suspend (String, String?) -> DesktopCatalogPage)? = null
    internal var cards: (suspend (List<String>) -> List<ProviderHomeCard>)? = null

    fun start() {
        if (!host.enableDataLayer) return
        host.scope.launch(Dispatchers.IO) {
            val shows = runCatching { decodeFollowed(read(followedFile) ?: JsonArray(emptyList())) }.getOrDefault(emptyList())
            val kept = runCatching { (read(namesFile) as? JsonObject).orEmpty().mapNotNull { (id, v) -> (v as? JsonObject)?.let { o -> id to EpisodeName(o.text("title").orEmpty(), o.text("show").orEmpty(), o.text("showId"), o.text("picture")) } } }.getOrDefault(emptyList())
            host.enqueue {
                synchronized(names) { kept.forEach { (id, name) -> names.putIfAbsent(id, name) } }
                host.mutableState.value = host.snapshot.withFollowed((host.snapshot.followedShows + shows).distinctBy { it.id }).copy(episodeNames = known())
            }
        }
    }
    private fun known(): Map<String, EpisodeName> = synchronized(names) { names.toMap() }
    private fun read(file: File): JsonElement? = file.takeIf { it.isFile && it.length() < 8_000_000 }?.let { Json.parseToJsonElement(it.readText()) }
    private fun write(file: File, value: () -> JsonElement) {
        if (!host.enableDataLayer) return
        host.scope.launch(Dispatchers.IO) { synchronized(writing) { runCatching {
            file.parentFile?.mkdirs()
            val next = File(file.path + ".tmp"); next.writeText(value().toString())
            Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } } }
    }

    // --- whole shows

    suspend fun show(id: String, token: String? = null): ShowPage = withContext(Dispatchers.IO) {
        require(showId(id))
        val page = showPage(id, pages?.invoke(id, token) ?: host.publicCatalogProvider.value.catalog(id, token))
        if (token == null) { check(page.episodes.isNotEmpty()) { "The show has no episodes" }; host.enqueue { seen(page) } }
        page
    }

    // --- names of half-heard episodes

    /** Actor. The playing episode's own name, kept beside its place. */
    fun note(track: SongItem): Unit = with(host) {
        val id = track.id.removePrefix("youtube:")
        if (track.title.isBlank()) return
        val name = EpisodeName(track.title, track.album.ifBlank { track.artist }, track.albumId?.takeIf(::showId), track.artworkUrl)
        if (synchronized(names) { names[id] } == name) return
        keepNames(mapOf(id to name))
    }
    private fun keepNames(found: Map<String, EpisodeName>) {
        synchronized(names) {
            found.forEach { (id, name) -> names.remove(id); names[id] = name }
            while (names.size > NAMES_KEPT) names.remove(names.keys.first())
        }
        host.mutableState.value = host.snapshot.copy(episodeNames = known())
        write(namesFile) { JsonObject(known().mapValues { (_, n) -> buildJsonObject { put("title", n.title); put("show", n.show); n.showId?.let { put("showId", it) }; n.picture?.let { put("picture", it) } } }) }
    }
    /** Actor. Clearing the listening history clears these too. */
    fun forgetNames() {
        synchronized(names) { names.clear() }
        host.mutableState.value = host.snapshot.copy(episodeNames = emptyMap())
        write(namesFile) { JsonObject(emptyMap()) }
    }

    // --- followed shows

    private fun HostSnapshot.withFollowed(shows: List<FollowedShow>) = copy(followedShows = shows, savedPodcasts = shows.map { it.card })
    private fun saveFollowed() = host.snapshot.followedShows.let { shows -> write(followedFile) { encodeFollowed(shows) } }

    /** Actor. */
    fun follow(show: FollowedShow, on: Boolean): Unit = with(host) {
        val had = snapshot.followedShows.any { it.id == show.id }
        if (had == on || !showId(show.id)) return
        if (on && snapshot.followedShows.size >= MAX_FOLLOWED_SHOWS) { say("Riff follows up to $MAX_FOLLOWED_SHOWS shows"); return }
        mutableState.value = snapshot.withFollowed(if (on) listOf(show) + snapshot.followedShows else snapshot.followedShows.filterNot { it.id == show.id })
        saveFollowed()
        say(if (on) "Following ${show.title}. Its new episodes show on Podcasts" else "No longer following ${show.title}")
        if (on && show.episodes.isEmpty()) check(force = false)
    }
    private fun HostContext.say(words: String) { mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = words) }

    /** Actor. A followed show's page was read: its saved copy is now as new as that. */
    private fun seen(page: ShowPage) {
        checkedAt[page.id] = System.currentTimeMillis()
        val shows = host.snapshot.followedShows
        if (shows.none { it.id == page.id }) return
        val fresh = shows.map { if (it.id == page.id) it.with(page) else it }
        if (fresh == shows) return
        host.mutableState.value = host.snapshot.withFollowed(fresh)
        saveFollowed()
    }

    /** Podcasts is opened: one request per followed show, at most once an hour, and one for the names that are missing. */
    fun check(force: Boolean = false) {
        if (job?.isActive == true) return
        val now = System.currentTimeMillis()
        val due = host.snapshot.followedShows.filter { force || now - (checkedAt[it.id] ?: 0L) >= SHOW_CHECK_MS }.map { it.id }
        val unnamed = host.snapshot.episodeProgress.asSequence().filter { (it.place()?.resumeMs ?: 0L) > 0 && it.episodeId !in host.snapshot.episodeNames && it.episodeId !in askedNames }
            .map { it.episodeId }.filter(PLAYABLE_ID::matches).distinct().take(40).toList()
        if (due.isEmpty() && unnamed.isEmpty()) return
        askedNames += unnamed
        job = host.scope.launch(Dispatchers.IO) {
            if (unnamed.isNotEmpty()) quietly {
                val found = (cards?.invoke(unnamed) ?: host.publicCatalogProvider.value.queueCards(unnamed)).filter { it.videoId in unnamed && it.title.isNotBlank() }
                    .associate { it.videoId!! to EpisodeName(it.title, it.album.ifBlank { it.subtitle }, it.albumId?.takeIf(::showId), it.artworkUrl) }
                if (found.isNotEmpty()) host.enqueue { keepNames(found) }
            }
            for (id in due) { if (!isActive) return@launch; quietly { show(id) } }
        }
    }
    private suspend fun quietly(run: suspend () -> Unit) { try { run() } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { } }
}

internal fun FollowedShow.with(page: ShowPage) = copy(title = page.title.ifBlank { title }, byline = page.byline.ifBlank { byline }, picture = page.picture ?: picture,
    episodes = page.episodes.take(EPISODES_PER_SHOW).map { e -> FollowedEpisode(e.copy(about = "", views = null, age = null), episodes.firstOrNull { it.episode.id == e.id }?.day ?: episodeDay(e.age)) })
internal fun ShowPage.followed() = FollowedShow(id, title).with(this)
