package com.musicglass.personal.watch

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The page of a sound as it lies closed behind a Short: YouTube's button at the corner of a Short opens a panel that came with
 * the same answer. It says what the sound is, and [token] where its Shorts are asked for; [what] is the place that is asked.
 */
@Immutable internal data class SoundStart(val facts: SoundFacts?, val token: String?, val page: WatchPage = WatchPage(), val what: String = BROWSE)
/** What an answer about a Short says of its sound: the line on the picture, and the page behind it. */
internal class ReelSound(val line: ShortSound, val start: SoundStart?)

private const val BROWSE = "browse"
/** The places a list of YouTube's goes on in. The address comes with the answer, so only these are asked. */
private val GOES_ON = setOf(BROWSE, "next", "get_panel")
private const val SOUND_PANEL = "audio-pivot"

internal fun readReelSound(root: JsonElement?): ReelSound = ReelSound(readShortSound(root), readSoundPanel(root))

internal fun readSoundPanel(root: JsonElement?): SoundStart? {
    val named = root["overlay"].every("pivotButtonViewModel").firstNotNullOfOrNull { it["onClickCommand"].first("showEngagementPanelEndpoint")["identifier"]["tag"].string }
    val panels = root["engagementPanels"].every("engagementPanelSectionListRenderer"); fun names(panel: JsonElement) = listOfNotNull(panel["targetId"].string, panel["panelIdentifier"].string, panel["identifier"]["tag"].string)
    val panel = panels.firstOrNull { named != null && named in names(it) } ?: panels.firstOrNull { one -> names(one).any { SOUND_PANEL in it } } ?: return null
    val inside = panel["content"]; val on = inside.every("continuationItemRenderer").firstOrNull { tokenAfter(it) != null } ?: inside.every("continuationItemViewModel").firstOrNull { it.first("continuationCommand")["token"].string != null }
    val token = on?.let { tokenAfter(it) ?: it.first("continuationCommand")["token"].string }; val (page, facts) = readSoundPage(inside)
    val what = on.first("apiUrl").string.orEmpty().substringAfterLast('/').substringBefore('?').takeIf { it in GOES_ON } ?: BROWSE
    return if (facts == null && token == null && page.items.isEmpty()) null else SoundStart(facts, token, page.copy(next = null), what)
}

/** What a sound says of itself. A song's name leads to its video; that of what somebody said or sang themself leads to the Short it was first heard in. */
internal fun soundFacts(head: JsonElement?): SoundFacts? {
    val title = head["title"]["dynamicTextViewModel"]; val name = words(title["text"]).ifBlank { words(head["title"]) }.trim(); if (name.isEmpty()) return null
    val parts = head["metadata"].first("metadataRows").list.flatMap { it["metadataParts"].list }; val by = parts.firstNotNullOfOrNull { it["avatarStack"]["avatarStackViewModel"] }
    return SoundFacts(name, words(by["text"]).trim(), by.every("browseId").firstNotNullOfOrNull { it.string?.takeIf { id -> id.startsWith("UC") } }, picture(head["image"]),
        parts.map { words(it["text"]) }.firstOrNull { it.any(Char::isDigit) }.orEmpty(), title.first("watchEndpoint")["videoId"].string?.takeIf { isVideoId(it) }, title.first("reelWatchEndpoint")["videoId"].string?.takeIf { isVideoId(it) })
}
/** The newer of two, with what only the older one knew. */
internal fun SoundFacts.after(old: SoundFacts?): SoundFacts = if (old == null) this else copy(by = by.ifBlank { old.by }, byId = byId ?: old.byId, cover = cover ?: old.cover, count = count.ifBlank { old.count }, video = video ?: old.video, first = first ?: old.first)

/** The answer is a large one, so it is asked for only for a Short that is looked at for a moment or whose sound is opened, and once. */
internal suspend fun WatchCatalog.reelSound(id: String): Result<ReelSound> = from("reel/reel_item_watch", ::readReelSound) { put("disablePlayerResponse", true); putJsonObject("playerRequest") { put("videoId", id) }; put("params", "CA8%3D") }.onSuccess { found ->
    places.sounds[id] = found.line; found.start?.let { places.soundStarts[id] = it }
    placeLog { "sound named=${found.line.name.isNotEmpty()} cover=${found.line.cover != null} panel=${found.start != null} goes on=${found.start?.token != null} ${found.start?.what.orEmpty()} here=${found.start?.page?.items?.size ?: 0}" } }

/**
 * The page of the sound that the Short [id] has, or what [token] continues. Its list is behind the panel of that Short, which
 * is asked for where it is not at hand. Only when YouTube sends no such panel is the page asked for by an address made from the
 * Short's id: that has the page of a song, and none for what somebody said themself. Nothing found is an empty page.
 */
internal suspend fun WatchCatalog.soundPage(id: String, token: String?): Result<WatchPage> {
    suspend fun goes(what: String, on: String) = from(what, ::readSoundPage) { put("continuation", on) }
    if (token != null) return goes(places.soundStarts[id]?.what ?: BROWSE, token).map { it.first }.onSuccess { more -> placeLog { "sound more: ${countsOf(more)}" } }
    var lost: Throwable? = null
    suspend fun ask(start: SoundStart): WatchPage? {
        var page = start.page; var facts = start.facts; facts?.let { places.soundPages[id] = it }
        if (start.token != null) { val more = goes(start.what, start.token).onFailure { if (it is CancellationException) throw it; lost = it }.getOrNull()
            if (more != null) { page = more.first.copy(shelves = page.shelves + more.first.shelves); facts = more.second?.after(facts) ?: facts } }
        facts?.let { places.soundPages[id] = it }; placeLog { "sound panel: ${countsOf(page)} named=${facts != null} song=${facts?.video != null} failed=${lost != null}" }
        return page.takeIf { it.items.isNotEmpty() || it.next != null }
    }
    val kept = places.soundStarts[id]; kept?.let { start -> ask(start)?.let { return Result.success(it) } }
    // Not known yet, or its way on has grown old.
    reelSound(id).onFailure { if (it is CancellationException) throw it; lost = it }.getOrNull()?.start?.takeIf { it != kept }?.let { start -> ask(start)?.let { return Result.success(it) } }
    val ref = soundRef(id); val (first, named) = from(BROWSE, ::readSoundPage, WatchPage() to null) { put("browseId", ref.browseId); put("params", ref.params) }.getOrElse { return if (places.soundStarts[id] != null && lost == null) Result.success(WatchPage()) else Result.failure(lost ?: it) }
    var page = first; var facts = named; val next = page.next
    if (page.items.isEmpty() && next != null) { val more = goes(BROWSE, next).getOrElse { return Result.failure(it) }; page = more.first; facts = more.second ?: facts }
    placeLog { "sound page: ${countsOf(page)} named=${facts != null} song=${facts?.video != null}" }; facts?.let { places.soundPages[id] = it.after(places.soundPages[id]) }
    // The list is there and could not be read: that is said, with a way to try again, and not that there is none.
    val why = lost; return if (page.items.isEmpty() && why != null) Result.failure(why) else Result.success(page)
}
