package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.hapticClick
import com.musicglass.personal.string
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The sound of a Short, as its page names it. */
@Immutable internal data class ShortSound(val name: String = "", val cover: String? = null)
/** What the page of a sound says over its Shorts. [video] is the song itself, where YouTube names it. */
@Immutable internal data class SoundFacts(val name: String, val by: String = "", val byId: String? = null, val cover: String? = null, val count: String = "", val video: String? = null)

/** The button at the corner of a Short that leads to its sound. */
internal fun readShortSound(root: JsonElement?): ShortSound = root["overlay"].every("pivotButtonViewModel").firstOrNull { words(it["soundAttributionTitle"]).isNotBlank() }?.let { ShortSound(words(it["soundAttributionTitle"]).trim(), picture(it["thumbnail"])) } ?: ShortSound()

private val SPOKEN = Regex("^(.*\\S), (?:[^,]|,(?=\\d))*\\d(?:[^,]|,(?=\\d))* - [^-]*$", RegexOption.DOT_MATCHES_ALL)
/** On this page a Short's name stands only among the words for a screen reader: "Twin, 6 million views - play Short". */
internal fun shortName(spoken: String): String = SPOKEN.matchEntire(spoken)?.groupValues?.get(1) ?: spoken

internal fun readSoundPage(root: JsonElement?): Pair<WatchPage, SoundFacts?> {
    val page = readPage(root).let { all -> all.copy(shelves = all.shelves.map { shelf -> shelf.copy(items = shelf.items.map { if (it is WatchShort) it.copy(title = shortName(it.title)) else it }) }, topics = emptyList()) }
    val head = root["header"].first("pageHeaderViewModel") ?: root.first("pageHeaderViewModel"); val title = head["title"]["dynamicTextViewModel"]; val name = words(title["text"]).trim(); if (name.isEmpty()) return page to null
    val parts = head["metadata"].first("metadataRows").list.flatMap { it["metadataParts"].list }; val by = parts.firstNotNullOfOrNull { it["avatarStack"]["avatarStackViewModel"] }
    return page to SoundFacts(name, words(by["text"]).trim(), by.every("browseId").firstNotNullOfOrNull { it.string?.takeIf { id -> id.startsWith("UC") } }, picture(head["image"]),
        parts.map { words(it["text"]) }.firstOrNull { it.any(Char::isDigit) }.orEmpty(), title.first("watchEndpoint")["videoId"].string?.takeIf { isVideoId(it) })
}

/** The answer is a large one, so it is asked for only for a Short that is looked at for a moment, and once. */
private suspend fun WatchCatalog.sound(id: String): Result<ShortSound> = from("reel/reel_item_watch", ::readShortSound) { put("disablePlayerResponse", true); putJsonObject("playerRequest") { put("videoId", id) }; put("params", "CA8%3D") }
@Composable internal fun rememberSound(id: String, here: Boolean, model: WatchModel): ShortSound? { val known = model.catalog.places.sounds
    LaunchedEffect(id, here) { if (here && id !in known) { delay(SOUND_RESTS_MS); model.catalog.sound(id).onSuccess { found -> known[id] = found; placeLog { "sound named=${found.name.isNotEmpty()} cover=${found.cover != null}" } } } }
    return known[id]?.takeIf { it.name.isNotEmpty() } }
private const val SOUND_RESTS_MS = 1_200L

/** The page of the sound that the Short [id] has. Its first answer may only say where its list is; that is asked for right away. */
private suspend fun WatchCatalog.soundPage(id: String, token: String?): Result<WatchPage> {
    if (token != null) return from("browse", ::readSoundPage) { put("continuation", token) }.map { it.first }.onSuccess { more -> placeLog { "sound more: ${countsOf(more)}" } }
    val ref = soundRef(id); var (page, facts) = from("browse", ::readSoundPage, WatchPage() to null) { put("browseId", ref.browseId); put("params", ref.params) }.getOrElse { return Result.failure(it) }
    val next = page.next; if (page.items.isEmpty() && next != null) { val more = from("browse", ::readSoundPage) { put("continuation", next) }.getOrElse { return Result.failure(it) }; page = more.first; facts = more.second ?: facts }
    placeLog { "sound page: ${countsOf(page)} named=${facts != null} song=${facts?.video != null}" }; facts?.let { places.soundPages[id] = it }; return Result.success(page)
}

/** What a Short sounds like, on the picture; a tap opens the page of that sound. */
@Composable internal fun SoundLine(sound: ShortSound, onOpen: () -> Unit) = Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(onClickLabel = string(R.string.watch_sound_open), role = Role.Button, onClick = hapticClick(onOpen)).padding(end = WatchLook.gap).testTag("watch_short_sound"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
    Box(Modifier.size(WatchLook.chip).clip(CircleShape).background(WatchLook.shade), contentAlignment = Alignment.Center) { if (sound.cover != null) AsyncImage(sound.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Outlined.MusicNote, null, tint = Color.White, modifier = Modifier.size(WatchLook.card)) }
    Text(sound.name, color = Color.White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }

/** The Shorts made with one sound; the route names a Short that has it. */
@Composable internal fun WatchSoundScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val feed = remember(model, route.id) { model.feed("sound:${route.id}") { token -> model.catalog.soundPage(route.id, token) } }; LaunchedEffect(feed) { feed.start() }
    val list = rememberLazyListState(); LoadsMore(list, feed); val hidden = model.kept(emptySet()) { hidden(model.owner) }; val shorts = remember(feed.page, hidden) { feed.page?.without(hidden)?.items.orEmpty().filterIsInstance<WatchShort>() }
    val known = model.catalog.places.sounds[route.id]; val facts = model.catalog.places.soundPages[route.id] ?: SoundFacts(route.title.ifBlank { known?.name.orEmpty() }, cover = known?.cover)
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_sound), "watch_sound_title", nav::back) }) { under -> WatchRefresh(feed.loading, { feed.start(again = true) }, under) { LazyColumn(Modifier.fillMaxSize().testTag("watch_sound"), list, under) {
        item("head") { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.inset), Arrangement.spacedBy(WatchLook.badgeEdge)) {
            Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(WatchLook.poster).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill), contentAlignment = Alignment.Center) { if (facts.cover != null) AsyncImage(facts.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Outlined.MusicNote, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.bigPlayIcon)) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadH)) {
                    Text(facts.name.ifBlank { string(R.string.watch_sound) }, color = White, style = WatchLook.heading, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }.testTag("watch_sound_name"))
                    if (facts.by.isNotBlank()) Text(facts.by, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.nameToChannel(facts.byId, facts.by).testTag("watch_sound_by"))
                    if (facts.count.isNotBlank()) Text(facts.count, color = WatchLook.dim, style = WatchLook.small) } }
            // The song itself where YouTube names it, or else the first Short that has it.
            val song = facts.video; if (song != null || shorts.isNotEmpty()) PillAction(WatchSigns.Play, string(R.string.play), "watch_sound_play", light = true) { if (song != null) model.play(WatchVideo(song, facts.name, facts.by, facts.byId)) else nav.openShort(shorts.first()) } } }
        if (watchFirst(feed)) return@LazyColumn
        if (shorts.isEmpty() && feed.page?.next == null) item("empty") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        shortsWall("sound", shorts, onMenu, nav::openShort); watchTail(feed)
    } } }
}
