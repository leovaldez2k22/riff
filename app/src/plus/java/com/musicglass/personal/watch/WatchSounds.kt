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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.hapticClick
import com.musicglass.personal.string
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement

/** The sound of a Short, as its page names it. */
@Immutable internal data class ShortSound(val name: String = "", val cover: String? = null)
/** What the page of a sound says over its Shorts. [video] is the song itself, where YouTube names it; [first] the Short it comes from, where it is no song. */
@Immutable internal data class SoundFacts(val name: String, val by: String = "", val byId: String? = null, val cover: String? = null, val count: String = "", val video: String? = null, val first: String? = null)

/** The button at the corner of a Short that leads to its sound. */
internal fun readShortSound(root: JsonElement?): ShortSound = root["overlay"].every("pivotButtonViewModel").firstOrNull { words(it["soundAttributionTitle"]).isNotBlank() }?.let { ShortSound(words(it["soundAttributionTitle"]).trim(), picture(it["thumbnail"])) } ?: ShortSound()

private val SPOKEN = Regex("^(.*\\S), (?:[^,]|,(?=\\d))*\\d(?:[^,]|,(?=\\d))* - [^-]*$", RegexOption.DOT_MATCHES_ALL)
/** On this page a Short's name stands only among the words for a screen reader: "Twin, 6 million views - play Short". */
internal fun shortName(spoken: String): String = SPOKEN.matchEntire(spoken)?.groupValues?.get(1) ?: spoken

internal fun readSoundPage(root: JsonElement?): Pair<WatchPage, SoundFacts?> {
    val page = readPage(root).let { all -> all.copy(shelves = all.shelves.map { shelf -> shelf.copy(items = shelf.items.map { if (it is WatchShort) it.copy(title = shortName(it.title)) else it }) }, topics = emptyList()) }
    return page to soundFacts(root["header"].first("pageHeaderViewModel") ?: root.first("pageHeaderViewModel"))
}

@Composable internal fun rememberSound(id: String, here: Boolean, model: WatchModel): ShortSound? { val known = model.catalog.places.sounds
    LaunchedEffect(id, here) { if (here && id !in known) { delay(SOUND_RESTS_MS); model.catalog.reelSound(id) } }
    return known[id]?.takeIf { it.name.isNotEmpty() } }
private const val SOUND_RESTS_MS = 1_200L

/** What a Short sounds like, on the picture; a tap opens the page of that sound. Kept small, and low on the picture. */
@Composable internal fun SoundLine(sound: ShortSound, onOpen: () -> Unit) = Row(Modifier.heightIn(min = WatchLook.soundHigh).offset(y = WatchLook.soundUnder).clip(CircleShape).clickable(onClickLabel = string(R.string.watch_sound_open), role = Role.Button, onClick = hapticClick(onOpen)).padding(end = WatchLook.gap).testTag("watch_short_sound"), Arrangement.spacedBy(WatchLook.soundGap), Alignment.CenterVertically) {
    Box(Modifier.size(WatchLook.soundPicture).clip(CircleShape).background(WatchLook.shade), contentAlignment = Alignment.Center) { if (sound.cover != null) AsyncImage(sound.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Outlined.MusicNote, null, tint = Color.White, modifier = Modifier.size(WatchLook.soundNote)) }
    Text(sound.name, color = Color.White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }

/** The Shorts made with one sound; the route names a Short that has it. */
@Composable internal fun WatchSoundScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val feed = remember(model, route.id) { model.feed("sound:${route.id}") { token -> model.catalog.soundPage(route.id, token) } }; LaunchedEffect(feed) { feed.start() }
    val list = rememberLazyListState(); LoadsMore(list, feed); val hidden = model.kept(emptySet()) { hidden(model.owner) }; val shorts = remember(feed.page, hidden) { feed.page?.without(hidden)?.items.orEmpty().filterIsInstance<WatchShort>() }
    val known = model.catalog.places.sounds[route.id]; val facts = model.catalog.places.soundPages[route.id] ?: SoundFacts(route.title.ifBlank { known?.name.orEmpty() }, cover = known?.cover)
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_sound), "watch_sound_title", nav::back) }) { under -> WatchRefresh(feed.loading, { feed.start(again = true) }, under, list = list) { LazyColumn(Modifier.fillMaxSize().testTag("watch_sound"), list, under) {
        item("head") { Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.inset), Arrangement.spacedBy(WatchLook.badgeEdge)) {
            Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(WatchLook.poster).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.pill), contentAlignment = Alignment.Center) { if (facts.cover != null) AsyncImage(facts.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Outlined.MusicNote, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.bigPlayIcon)) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadH)) {
                    Text(facts.name.ifBlank { string(R.string.watch_sound) }, color = White, style = WatchLook.heading, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }.testTag("watch_sound_name"))
                    if (facts.by.isNotBlank()) Text(facts.by, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.nameToChannel(facts.byId, facts.by).testTag("watch_sound_by"))
                    if (facts.count.isNotBlank()) Text(facts.count, color = WatchLook.dim, style = WatchLook.small) } }
            // The song itself where YouTube names it, or else the Short the sound comes from, or the first that has it.
            val song = facts.video; val short = shorts.firstOrNull { it.id == facts.first } ?: facts.first?.let { WatchShort(it, facts.name) } ?: shorts.firstOrNull()
            if (song != null || short != null) PillAction(WatchSigns.Play, string(R.string.play), "watch_sound_play", light = true) { if (song != null) model.play(WatchVideo(song, facts.name, facts.by, facts.byId)) else if (short != null) nav.openShort(short) } } }
        if (watchFirst(feed)) return@LazyColumn
        if (shorts.isEmpty() && feed.page?.next == null) item("empty") { ContentEmpty(string(R.string.watch_sound_none), Modifier.padding(horizontal = WatchLook.edge)) }
        shortsWall("sound", shorts, onMenu, nav::openShort); watchTail(feed)
    } } }
}
