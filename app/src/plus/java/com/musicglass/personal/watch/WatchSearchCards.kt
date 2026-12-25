package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.R
import com.musicglass.personal.hapticClick
import com.musicglass.personal.string
import kotlinx.serialization.json.JsonElement

/** Somewhere a search leads besides its results: a page of Watch, a video, or other words to search for. */
@Immutable internal data class SearchLead(val title: String, val picture: String? = null, val route: WatchRoute? = null, val video: String? = null, val words: String? = null)
/** The large card YouTube puts over the results when it is sure who or what is meant. [channel] is null where the card belongs to none. */
@Immutable internal data class SearchCard(val name: String, val facts: List<String>, val picture: String?, val channel: WatchChannel?, val items: List<WatchItem>, val leads: List<SearchLead>)
/** What stands around the results of one search. It is kept with them, so that it is there again when the page is. */
@Immutable internal data class SearchAround(val correction: WatchCorrection? = null, val card: SearchCard? = null, val refine: List<SearchLead> = emptyList(), val help: List<HelpPanel> = emptyList()) { val empty get() = correction == null && card == null && refine.isEmpty() && help.isEmpty() }

// ---- reading

/** Where a command goes, as far as Riff has a place for it; addresses outside YouTube are left out. */
internal fun leadOf(title: String, picture: String?, command: JsonElement?): SearchLead? {
    val name = title.trim(); if (name.isEmpty()) return null
    command.first("searchEndpoint")["query"].string?.trim()?.takeIf { it.isNotEmpty() }?.let { return SearchLead(name, picture, words = it) }
    val watch = command.first("watchEndpoint") ?: command.first("watchPlaylistEndpoint"); val list = watch["playlistId"].string?.takeIf { it.isNotBlank() }; val video = watch["videoId"].string?.takeIf(::isVideoId)
    if (list != null) return SearchLead(name, picture, WatchRoute.Playlist(list, name, if (isMix(list)) mixStart(watch)?.saved.orEmpty() else ""))
    if (video != null) return SearchLead(name, picture ?: watchPicture(video, large = false), video = video)
    val page = command.first("browseEndpoint"); val id = page["browseId"].string ?: return null
    return when { id.startsWith("UC") -> SearchLead(name, picture, WatchRoute.Channel(id, name)); id.startsWith("VL") -> SearchLead(name, picture, WatchRoute.Playlist(id.removePrefix("VL"), name))
        id.startsWith("FE") -> SearchLead(name, picture, WatchRoute.More(WatchPageKind.Place, PlaceRef(id, page["params"].string).saved, name)); else -> null }
}

internal fun readAround(root: JsonElement?): SearchAround = SearchAround(readCorrection(root), readSearchCard(root), readRefinements(root), readHelp(root["contents"]))

private fun readCorrection(root: JsonElement?): WatchCorrection? {
    val also = root.first("includingResultsForRenderer"); val shown = root.first("showingResultsForRenderer"); val meant = root.first("didYouMeanRenderer"); val node = also ?: shown ?: meant ?: return null
    val typed = node["originalQueryEndpoint"]["searchEndpoint"]
    return words(node["correctedQuery"]).trim().takeIf { it.isNotEmpty() }?.let { WatchCorrection(it, shown = also != null || shown != null, also = also != null, typed = words(node["originalQuery"]).trim().ifEmpty { typed["query"].string.orEmpty() }, exact = typed["params"].string) }
}

private fun readSearchCard(root: JsonElement?): SearchCard? = root["contents"].first("officialCardViewModel")?.let { readOfficial(it, root) } ?: root["contents"].first("universalWatchCardRenderer")?.let { readWatchCard(it, root) }
private fun readOfficial(card: JsonElement, root: JsonElement?): SearchCard? {
    val head = card["header"].first("pageHeaderViewModel"); val label = head["title"]["dynamicTextViewModel"]["text"]; val name = words(label).ifBlank { words(head["title"]) }.trim(); if (name.isEmpty()) return null
    val facts = head["metadata"].first("metadataRows").list.flatMap { it["metadataParts"].list }.map { words(it["text"]).trim() }.filter { it.isNotEmpty() }.distinct(); val picture = picture(head["image"])
    val id = (head["title"].every("browseId") + head["image"].every("browseId") + head["metadata"].every("browseId")).firstNotNullOfOrNull { it.string?.takeIf { one -> one.startsWith("UC") } }
    val leads = head["actions"].every("buttonViewModel").mapNotNull { button -> leadOf(words(button["title"]).ifBlank { button["accessibilityText"].string.orEmpty() }, null, button["onTap"]) } + card["contents"].every("buttonCardViewModel").mapNotNull(::buttonCard)
    return made(name, facts, picture, id, knows(label), readPage(card["contents"]).items, leads, root)
}
/** The older shape of the same card, which YouTube sets beside its results. */
private fun readWatchCard(card: JsonElement, root: JsonElement?): SearchCard? {
    val head = card["header"].first("watchCardRichHeaderRenderer"); val name = words(head["title"]).trim(); if (name.isEmpty()) return null
    val id = head["titleNavigationEndpoint"].first("browseId").string?.takeIf { it.startsWith("UC") }
    val videos = card["sections"].every("watchCardCompactVideoRenderer").mapNotNull { one -> val video = one["navigationEndpoint"].first("watchEndpoint")["videoId"].string?.takeIf(::isVideoId) ?: return@mapNotNull null; val said = words(one["subtitle"]).split(" • ", " · ").map { it.trim() }
        WatchVideo(video, words(one["title"]).ifBlank { return@mapNotNull null }, words(one["byline"]), views = said.getOrElse(0) { "" }, age = said.getOrElse(1) { "" }, seconds = clockSeconds(words(one["lengthText"]))) }
    val leads = card["sections"].every("searchRefinementCardRenderer").mapNotNull(::refinement) + listOfNotNull(card["callToAction"].first("watchCardHeroVideoRenderer")?.let { hero -> leadOf(words(hero["title"]).ifBlank { hero["accessibility"].first("label").string.orEmpty() }, picture(hero["heroImage"]), hero["navigationEndpoint"]) })
    return made(name, listOf(words(head["subtitle"]).trim()).filter { it.isNotEmpty() }, picture(head["avatar"]), id, knows(head["titleBadge"]), videos.distinctBy { it.id }, leads, root)
}
private fun made(name: String, facts: List<String>, picture: String?, id: String?, verified: Boolean, items: List<WatchItem>, leads: List<SearchLead>, root: JsonElement?): SearchCard {
    val channel = id?.let { WatchChannel(it, name, picture, facts.firstOrNull { one -> one.startsWith("@") }.orEmpty(), facts.firstOrNull { one -> !one.startsWith("@") }.orEmpty(), root.subscribedEntity(), verified = verified) }
    // Its own page opens by its face and its name already.
    return SearchCard(name, facts, picture, channel, items.map { if (channel != null) it.by(channel) else it }, leads.filter { (it.route as? WatchRoute.Channel)?.id != id || id == null }.distinctBy { it.title })
}
private fun buttonCard(node: JsonElement): SearchLead? = leadOf(words(node["title"]), picture(node["image"]), node["rendererContext"]["commandContext"]["onTap"] ?: node["onTap"])
private fun refinement(node: JsonElement): SearchLead? = leadOf(words(node["query"]), picture(node["thumbnail"]), node["searchEndpoint"]?.let { node } ?: node["navigationEndpoint"])
/** Other searches YouTube offers for this one, with a picture or as words alone. Those of the card are the card's. */
private fun readRefinements(root: JsonElement?): List<SearchLead> { val rest = root["contents"].at("twoColumnSearchResultsRenderer", "primaryContents") ?: root["contents"]
    return (rest.every("searchRefinementCardRenderer").mapNotNull(::refinement) + root["refinements"].list.mapNotNull { it.string?.trim()?.takeIf { one -> one.isNotEmpty() }?.let { one -> SearchLead(one, words = one) } }).distinctBy { it.title.lowercase() }.take(MOST_REFINED) }
private const val MOST_REFINED = 20

// ---- showing

private fun follow(lead: SearchLead, model: WatchModel, nav: WatchNav, onAsk: (String) -> Unit) { when { lead.words != null -> onAsk(lead.words); lead.route != null -> nav.open(lead.route); lead.video != null -> model.play(WatchVideo(lead.video, lead.title)) } }

/** Who or what was looked for, with the way there, and what YouTube has of it in one row. */
@Composable internal fun SearchCardPart(card: SearchCard, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit, onAsk: (String) -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = WatchLook.under).testTag("watch_search_card"), Arrangement.spacedBy(WatchLook.gap)) {
    val channel = card.channel; val row = Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).then(if (channel == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = string(R.string.watch_open_channel), onClick = hapticClick { nav.open(WatchRoute.Channel(channel.id, channel.name)) }).testTag("watch_search_card_open"))
    Row(row.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap), Arrangement.spacedBy(WatchLook.edge), Alignment.CenterVertically) {
        if (channel != null || card.picture == null) WatchFace(card.picture, card.name, WatchLook.face) else AsyncImage(card.picture, null, Modifier.size(WatchLook.face).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f)) { if (channel != null) WatchChannelName(channel, WatchLook.heading) else Text(card.name, color = White, style = WatchLook.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (card.facts.isNotEmpty()) Text(card.facts.joinToString(" · "), color = WatchLook.dim, style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        if (channel != null) FollowButton(channel, model) }
    if (card.leads.isNotEmpty()) LeadRow(card.leads, "watch_search_lead") { follow(it, model, nav, onAsk) }
    val videos = card.items.filterIsInstance<WatchVideo>()
    if (videos.isNotEmpty()) LazyRow(Modifier.testTag("watch_search_card_videos"), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) { items(videos, { it.key }) { WatchContinueCard(it, { one -> nav.show(one, model) }, onMenu, named = false, dots = true) } }
    card.items.filterIsInstance<WatchPlaylist>().take(CARD_LISTS).forEach { WatchAny(it, model, nav, onMenu) }
}
private const val CARD_LISTS = 2

/** Other searches that fit, which are begun by a tap. */
@Composable internal fun SearchRefined(all: List<SearchLead>, model: WatchModel, nav: WatchNav, onAsk: (String) -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = WatchLook.gap)) { WatchHeading(string(R.string.watch_search_refine), "watch_search_refine"); LeadRow(all, "watch_refine") { follow(it, model, nav, onAsk) } }
@Composable private fun LeadRow(all: List<SearchLead>, tag: String, onOpen: (SearchLead) -> Unit) = LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { items(all, { it.title }) { one ->
    Row(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).background(WatchLook.pill).clickable(role = Role.Button, onClick = hapticClick { onOpen(one) }).padding(horizontal = WatchLook.badgeEdge).testTag("$tag:${one.title}"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
        if (one.picture != null) Box(Modifier.size(WatchLook.chip).clip(CircleShape).background(WatchLook.slot)) { AsyncImage(one.picture, null, Modifier.size(WatchLook.chip), contentScale = ContentScale.Crop) }
        Text(one.title, color = White, style = WatchLook.button, maxLines = 1) } } }

/** What YouTube made of the words: it looked for others, for others as well, or only wonders. Where it changed them, the words as they were typed can be asked for alone. */
@Composable internal fun CorrectionPart(fix: WatchCorrection, onAsk: (String) -> Unit, onExact: (String) -> Unit) = Column(Modifier.fillMaxWidth()) {
    Text(string(if (fix.also) R.string.watch_including_x else if (fix.shown) R.string.showing_results_for_x else R.string.watch_did_you_mean_x, fix.query), color = WatchLook.accent, style = WatchLook.button, modifier = Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = hapticClick { onAsk(fix.query) }).padding(WatchLook.edge).testTag("watch_correction"))
    val exact = fix.exact; if (fix.shown && fix.typed.isNotEmpty() && exact != null) Text(string(R.string.watch_search_only_x, fix.typed), color = WatchLook.dim, style = WatchLook.button, modifier = Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = hapticClick { onExact(exact) }).padding(horizontal = WatchLook.edge).testTag("watch_search_only")) }
