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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val CHANNEL = Regex("UC[A-Za-z0-9_-]{22}")
/** The channels in a file of Google Takeout (.csv), of NewPipe and the apps like it (.json), or of a feed reader (.opml). Each once. */
internal fun readChannelsFile(text: String): List<WatchChannel> { val clean = text.removePrefix("\uFEFF").trim()
    val all = if (clean.startsWith("{") || clean.startsWith("[")) { val root = runCatching { Json.parseToJsonElement(clean) }.getOrNull(); (root["subscriptions"].list.ifEmpty { root.list }).filter { (it["service_id"].long ?: 0L) == 0L }.mapNotNull { one -> val snippet = one["snippet"]
            val id = CHANNEL.find(one["url"].string ?: snippet["resourceId"]["channelId"].string ?: one["id"].string.orEmpty())?.value ?: return@mapNotNull null; WatchChannel(id, one["name"].string ?: snippet["title"].string.orEmpty()) } }
        else if (clean.startsWith("<")) Regex("<outline\\b[^>]*>").findAll(clean).mapNotNull { one -> val tag = one.value; val id = CHANNEL.find(tag)?.value ?: return@mapNotNull null; WatchChannel(id, Regex("\\b(?:title|text)=\"([^\"]*)\"").find(tag)?.groupValues?.get(1).orEmpty().replace("&amp;", "&").replace("&quot;", "\"").replace("&lt;", "<").replace("&#39;", "'")) }.toList()
        else clean.lineSequence().mapNotNull { line -> val cells = csvCells(line); val at = cells.indexOfFirst { CHANNEL.matches(it.trim()) }; if (at < 0) null else WatchChannel(cells[at].trim(), cells.drop(at + 1).lastOrNull { "youtube.com" !in it }?.trim().orEmpty()) }.toList()
    return all.distinctBy { it.id }.take(FILE_MOST) }
private const val FILE_MOST = 5_000
internal fun csvCells(line: String): List<String> { val out = mutableListOf<String>(); val cell = StringBuilder(); var inside = false; var i = 0
    while (i < line.length) { val c = line[i]; if (c == '"') { if (inside && line.getOrNull(i + 1) == '"') { cell.append('"'); i++ } else inside = !inside } else if (c == ',' && !inside) { out += cell.toString(); cell.clear() } else cell.append(c); i++ }
    return out + cell.toString() }
internal fun channelsJson(all: List<WatchChannel>): String = buildJsonObject { put("app_version", "Riff"); put("app_version_int", 1); put("subscriptions", buildJsonArray { all.forEach { add(buildJsonObject { put("service_id", 0); put("url", "https://www.youtube.com/channel/${it.id}"); put("name", it.name) }) } }) }.toString()
internal fun channelsCsv(all: List<WatchChannel>): String { fun cell(text: String) = if (text.any { it in ",\"\n" }) "\"" + text.replace("\"", "\"\"") + "\"" else text
    return "Channel Id,Channel Url,Channel Title\n" + all.joinToString("") { "${it.id},http://www.youtube.com/channel/${it.id},${cell(it.name)}\n" } }

/** The first [most] bytes. Android has a function of its own for this only from 13 on. */
internal fun java.io.InputStream.atMost(most: Int): ByteArray { val out = java.io.ByteArrayOutputStream(); val part = ByteArray(8 * 1024)
    while (out.size() < most) { val read = read(part, 0, minOf(part.size, most - out.size())); if (read < 0) break; out.write(part, 0, read) }; return out.toByteArray() }

/** Bringing channels in from elsewhere, and taking them along. */
@Composable internal fun WatchMoveScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val list = rememberLazyListState(); val context = LocalContext.current; val scope = rememberCoroutineScope(); val followed = followedChannels(model)
    var found by remember { mutableStateOf<List<WatchChannel>?>(null) }; var going by remember { mutableStateOf<Pair<Int, Int>?>(null) }; val here = followed.orEmpty().mapTo(HashSet()) { it.id }; val new = found.orEmpty().filter { it.id !in here }
    val opens = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from -> if (from != null) scope.launch { val all = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(from)!!.use { readChannelsFile(it.atMost(FILE_BYTES).decodeToString()) } }.getOrDefault(emptyList()) }; if (all.isEmpty()) model.notice(string(R.string.watch_move_bad)) else found = all } }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to -> if (to != null) scope.launch { saveText(context, to, channelsJson(followed.orEmpty()), model) } }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { to -> if (to != null) scope.launch { saveText(context, to, channelsCsv(followed.orEmpty()), model) } }
    /** With an account each is followed at YouTube, one after another and not in a rush. It ends with the first that YouTube turns down. */
    fun bring() { scope.launch { var done = 0; if (!model.signedIn) { withContext(Dispatchers.IO) { new.forEachIndexed { i, one -> model.store.follow(model.owner, one, System.currentTimeMillis() + i) } }; done = new.size }
        else for (one in new) { going = done to new.size; if (model.acts.subscribe(one.id, true).onFailure { model.notice(it.message.orEmpty()) }.isFailure) break; model.mine.follows[one.id] = true; done++; delay(FOLLOW_EVERY_MS) }
        going = null; found = null; if (done > 0) model.notice(quantity(R.plurals.watch_move_done, done)) } }
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_move), "watch_move_top", nav::back) }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_move"), list, under) {
        item("in") { SetHeading(string(R.string.watch_move_in), "watch_move_in"); SetCard { SetLine(string(R.string.watch_move_file), "", going == null, "watch_move_file", help = string(R.string.watch_move_file_help)) { tried(model) { opens.launch(arrayOf("*/*")) } } } }
        if (found != null) item("found") { Column(Modifier.padding(WatchLook.edge), Arrangement.spacedBy(WatchLook.gap)) { Text(quantity(R.plurals.watch_move_found, found!!.size) + " · " + string(R.string.watch_move_new_x, new.size), color = White, style = WatchLook.name, modifier = Modifier.testTag("watch_move_found"))
            if (new.isNotEmpty() && (watchActs || !model.signedIn)) { if (model.signedIn) Text(string(R.string.watch_move_account_help), color = WatchLook.dim, style = WatchLook.small); PillAction(WatchSigns.Plus, going?.let { (at, of) -> "$at / $of" } ?: quantity(R.plurals.watch_move_follow, new.size), "watch_move_follow", light = true, enabled = going == null) { uiHaptic(HapticCue.Confirm); bring() } }
            PillAction(WatchSigns.People, string(R.string.watch_move_group), "watch_move_group", enabled = going == null) { uiHaptic(HapticCue.Confirm); model.keepCircle(newCircle(string(R.string.watch_move_group_name), found!!.take(GROUP_MOST))); found = null; nav.open(WatchRoute.More(WatchPageKind.Groups)) } } }
        item("out") { SetHeading(string(R.string.watch_move_out), "watch_move_out"); SetCard { SetLine(string(R.string.watch_move_json), "", !followed.isNullOrEmpty(), "watch_move_json", help = string(R.string.watch_move_json_help)) { tried(model) { json.launch("Riff subscriptions.json") } }
            SetLine(string(R.string.watch_move_csv), "", !followed.isNullOrEmpty(), "watch_move_csv", help = string(R.string.watch_move_csv_help)) { tried(model) { csv.launch("Riff subscriptions.csv") } } } } } } }
private const val FOLLOW_EVERY_MS = 1_500L; private const val FILE_BYTES = 8 * 1024 * 1024; private const val GROUP_MOST = 200
