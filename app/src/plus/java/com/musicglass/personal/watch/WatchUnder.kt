package com.musicglass.personal.watch

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * What a video's description holds besides its text: videos and lists its maker puts forward, the course it belongs to, its licence; and the
 * help YouTube names for people in need, which also stands over the results of a search.
 */

/** Things that belong together in the description; [about] is how far one is in a course, for instance. */
@Immutable internal data class UnderPart(val course: Boolean, val about: String, val all: List<WatchItem>)
/** Someone to turn to. [url] is a page or a number to call. */
@Immutable internal data class HelpWay(val title: String, val about: String, val button: String, val url: String?)
@Immutable internal data class HelpPanel(val title: String, val ways: List<HelpWay>)
/** What a video has under its text. */
@Immutable internal data class WatchUnderText(val parts: List<UnderPart> = emptyList(), /** What is said of the rights to it, a name and its words. */ val rights: List<Pair<String, String>> = emptyList(), /** That a machine found its chapters. */ val chapters: String = "", val help: List<HelpPanel> = emptyList())

internal fun readUnderText(root: JsonElement?): WatchUnderText { val panels = root["engagementPanels"]
    val course = panels.every("videoDescriptionCourseSectionRenderer").map { one -> UnderPart(true, one.first("courseProgressViewModel").plain().firstOrNull { it.any(Char::isDigit) }.orEmpty(), putForward(one["mediaLockups"] ?: one)) }
    val cards = panels.every("videoDescriptionInfocardsSectionRenderer").map { UnderPart(false, "", putForward(it["infocards"])) }
    return WatchUnderText((course + cards).filter { it.all.isNotEmpty() }, root["contents"].first("metadataRowContainerRenderer")["rows"].list.mapNotNull { it["metadataRowRenderer"] }.mapNotNull { row -> val name = words(row["title"]).trim(); val said = row["contents"].list.joinToString(" ") { words(it) }.trim(); if (name.isEmpty() || said.isEmpty()) null else name to said },
        words(root.first("macroMarkersInfoItemRenderer")["infoText"]).trim(), readHelp(root["contents"])) }
/** Every text that stands straight in this node or in one of its parts. */
private fun JsonElement?.plain(): List<String> = (this as? JsonObject)?.values.orEmpty().flatMap { one -> val said = words(one).ifBlank { one.string.orEmpty() }.trim(); if (said.isNotEmpty()) listOf(said) else one.plain() }
private fun putForward(node: JsonElement?): List<WatchItem> = (node.every("structuredDescriptionVideoLockupRenderer").mapNotNull { one -> val id = one["navigationEndpoint"].first("videoId").string?.takeIf(::isVideoId); val title = words(one["title"]).trim()
        if (id == null || title.isEmpty()) null else WatchVideo(id, title, words(one["shortBylineText"]), channelIdIn(one["shortBylineText"]), views = words(one["metadataDetails"]), seconds = clockSeconds(words(one["lengthText"])), live = one["isLiveVideo"].string == "true") } +
    (node.every("structuredDescriptionPlaylistLockupRenderer") + node.every("mediaLockupRenderer")).mapNotNull { one -> val to = one["navigationEndpoint"] ?: one["endpoint"] ?: one["onTap"]; val list = to.first("watchEndpoint")["playlistId"].string ?: to.first("browseEndpoint")["browseId"].string?.takeIf { it.startsWith("VL") }?.removePrefix("VL"); val video = to.first("watchEndpoint")["videoId"].string?.takeIf(::isVideoId); val title = words(one["title"]).trim()
        when { title.isEmpty() -> null; list != null -> WatchPlaylist(list, title, words(one["shortBylineText"] ?: one["subtitle"]), count = words(one["videoCountShortText"]), picture = picture(one["thumbnail"]), start = to.first("watchEndpoint")?.takeIf { isMix(list) }?.let { mixStart(it)?.saved }.orEmpty()); video != null -> WatchVideo(video, title, words(one["shortBylineText"] ?: one["subtitle"])); else -> null } }).distinctBy { it.key }

/** The people YouTube names for somebody in need. Nothing here is ever hidden or shortened. */
internal fun readHelp(root: JsonElement?): List<HelpPanel> { fun way(one: JsonElement): HelpWay? { val title = words(one["actionText"]).trim(); val url = one["navigationEndpoint"].first("urlEndpoint")["url"].string?.let { if (it.startsWith("//")) "https:$it" else it }?.takeIf { it.startsWith("https://") || it.startsWith("tel:") }
        return HelpWay(title, words(one["detailsText"]).trim(), words(one["navigationText"]).trim(), url).takeIf { title.isNotEmpty() || it.about.isNotEmpty() || it.button.isNotEmpty() } }
    val boxes = root.every("emergencyOneboxRenderer").map { box -> HelpPanel(words(box["title"]).trim(), box.every("singleActionEmergencySupportRenderer").mapNotNull(::way)) }
    return boxes.ifEmpty { root.every("singleActionEmergencySupportRenderer").mapNotNull(::way).let { if (it.isEmpty()) emptyList() else listOf(HelpPanel("", it)) } }.filter { it.ways.isNotEmpty() }.distinct() }

/** The app for calls opens with the number in it; nothing is dialled. */
private fun callOrOpen(context: Context, model: WatchModel, url: String) { if (!url.startsWith("tel:")) { toShop(context, model, url); return }
    try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) { model.notice(url.removePrefix("tel:")) } }
@Composable internal fun HelpCard(panel: HelpPanel, model: WatchModel) { val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.pill).padding(vertical = WatchLook.badgeEdge).testTag("watch_help"), Arrangement.spacedBy(WatchLook.gap)) {
        if (panel.title.isNotEmpty()) Text(panel.title, color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.badgeEdge).semantics { heading() })
        panel.ways.forEachIndexed { at, one -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).then(one.url?.let { url -> Modifier.clickable(role = Role.Button) { uiHaptic(); callOrOpen(context, model, url) } } ?: Modifier).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.headingTop).testTag("watch_help_way:$at"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { if (one.title.isNotEmpty()) Text(one.title, color = White, style = WatchLook.name); if (one.about.isNotEmpty()) Text(one.about, color = WatchLook.dim, style = WatchLook.body); if (one.button.isNotEmpty()) Text(one.button, color = if (one.url != null) WatchLook.accent else White, style = WatchLook.button) }
            if (one.url != null) Icon(WatchSigns.Open, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.menuIcon)) } } } }

/** One of the parts in the description, under a name of Riff's. */
@Composable internal fun UnderCards(part: UnderPart, model: WatchModel, nav: WatchNav, onMenu: (WatchVideo) -> Unit) = Column(Modifier.fillMaxWidth().testTag(if (part.course) "watch_under_course" else "watch_under_cards")) {
    SheetPart(string(if (part.course) R.string.watch_course else R.string.watch_put_forward)); if (part.about.isNotEmpty()) Text(part.about, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(bottom = WatchLook.gap)); part.all.forEach { WatchAny(it, model, nav, onMenu) } }
@Composable internal fun RightsRow(name: String, said: String) = Column(Modifier.fillMaxWidth().padding(top = WatchLook.badgeEdge).testTag("watch_rights")) { Text(name, color = WatchLook.dim, style = WatchLook.small); Text(said, color = White, style = WatchLook.body) }
