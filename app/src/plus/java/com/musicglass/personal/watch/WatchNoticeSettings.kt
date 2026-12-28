package com.musicglass.personal.watch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.R
import com.musicglass.personal.string
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/*
 * What YouTube tells the account about, as the account has it at YouTube. Riff's own reminders are in Riff's settings.
 */

/** One line: a switch, or a choice among [ways]. The [on] and [off] of a switch are YouTube's own commands, some of which say "false" to switch on. */
@Immutable internal data class NoticeSetting(val id: String, val title: String, val help: String = "", val isOn: Boolean = false, val on: SiteCommand? = null, val off: SiteCommand? = null, val ways: List<NoticeWay> = emptyList())
@Immutable internal data class NoticeWay(val title: String, val chosen: Boolean, val command: SiteCommand)
@Immutable internal data class NoticePart(val title: String, val help: String, val all: List<NoticeSetting>)

private val SETS_AT = Regex("account/set_setting")
/** The body the address takes: which setting, and its new value under a name of its own. */
private fun setting(node: JsonElement?): SiteCommand? { val command = commandIn(node, "setSettingEndpoint", SETS_AT) ?: return null; val id = command.body["settingItemId"].string ?: return null; val name = VALUES.firstOrNull { it in command.body } ?: return null
    return command.copy(body = buildJsonObject { put("settingItemId", id); putJsonObject("newValue") { put(name, command.body.getValue(name)) } }) }
private val VALUES = listOf("boolValue", "stringValue", "intValue")
internal fun readNoticeSettings(root: JsonElement?): List<NoticePart> = root.every("settingsOptionsRenderer").filter { it["hidden"].string != "true" }.map { part -> NoticePart(words(part["title"]).trim(), words(part["text"]).trim(), part["options"].list.mapNotNull { one ->
    one["settingsSwitchRenderer"]?.let { row -> val on = setting(row["enableServiceEndpoint"]); val off = setting(row["disableServiceEndpoint"]); val title = words(row["title"]).trim(); if (on == null || off == null || title.isEmpty()) null else NoticeSetting(on.body["settingItemId"].string.orEmpty(), title, words(row["subtitle"]).trim(), row["enabled"].string == "true", on, off) }
        ?: one["dropdownRenderer"]?.let { row -> val ways = row["entries"].list.mapNotNull { it["dropdownItemRenderer"] }.mapNotNull { way -> val command = setting(way["onSelectCommand"]); val title = words(way["label"]).trim(); if (command == null || title.isEmpty()) null else NoticeWay(title, way["isSelected"].string == "true", command) }
            if (ways.isEmpty()) null else NoticeSetting(ways.first().command.body["settingItemId"].string.orEmpty(), (words(row["label"]).ifBlank { row["label"].string.orEmpty() }).trim(), ways = ways) } }) }.filter { it.all.isNotEmpty() }
internal suspend fun WatchCatalog.noticeSettings(): Result<List<NoticePart>> = from("browse", ::readNoticeSettings) { put("browseId", "SPaccount_notifications") }

/** YouTube's settings for what it tells the account; each goes to YouTube on the tap, and back here when it was not taken. */
@Composable internal fun WatchNoticeSettingsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { var parts by remember(model) { mutableStateOf<List<NoticePart>?>(null) }; var failed by remember(model) { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    val on = remember(model) { mutableStateMapOf<String, Boolean>() }; val chosen = remember(model) { mutableStateMapOf<String, String>() }; var picks by remember { mutableStateOf<NoticeSetting?>(null) }; val signed = model.signedIn && watchActs
    if (signed) LaunchedEffect(model, tries) { failed = null; model.catalog.noticeSettings().onSuccess { parts = it }.onFailure { failed = it } }
    fun nowOn(one: NoticeSetting) = on[one.id] ?: one.isOn
    fun way(one: NoticeSetting) = chosen[one.id] ?: one.ways.firstOrNull { it.chosen }?.title.orEmpty()
    UnderTop(string(R.string.watch_notices_set), "watch_notices_title", nav, padding, "watch_notices") {
        if (!signed) { item("signed_out") { ContentEmpty(string(R.string.watch_inbox_signed_out_none), Modifier.padding(horizontal = WatchLook.edge)) }; return@UnderTop }
        if (failed != null) { item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }; return@UnderTop }
        val all = parts; if (all == null) { item("waiting") { WatchRowsWaiting() }; return@UnderTop }
        item("about") { Text(string(R.string.watch_notices_help), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap)) }
        if (all.isEmpty()) item("none") { ContentEmpty(string(R.string.watch_nothing), Modifier.padding(horizontal = WatchLook.edge)) }
        all.forEachIndexed { at, part -> item("part:$at") { Column(Modifier.fillMaxWidth()) { if (part.title.isNotBlank()) WatchHeading(part.title, "watch_notices_part"); if (part.help.isNotBlank()) Text(part.help, color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap)) } }
            part.all.forEachIndexed { row, one -> item("row:$at:$row") { if (one.ways.isEmpty()) SetTurn(one.title, one.help.ifBlank { null }, nowOn(one), true, "watch_notice:${one.id}") { new -> val before = nowOn(one); on[one.id] = new; val command = (if (new) one.on else one.off) ?: return@SetTurn
                    model.inBackground { model.acts.tellSite(command).onFailure { on[one.id] = before; model.notice(it.message.orEmpty()) } } }
                else SetLine(one.title.ifBlank { part.title }, way(one), true, "watch_notice:${one.id}") { picks = one } } } }
    }
    picks?.let { one -> WatchPanel({ picks = null }) { if (one.title.isNotBlank()) Text(one.title, color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.gap))
        one.ways.forEachIndexed { at, to -> WatchChoiceRow(to.title, to.title == way(one), "watch_notice_way:$at") { val before = way(one); picks = null; if (to.title != before) { chosen[one.id] = to.title; model.inBackground { model.acts.tellSite(to.command).onFailure { chosen[one.id] = before; model.notice(it.message.orEmpty()) } } } } }; Box(Modifier.padding(WatchLook.gap)) } }
}
