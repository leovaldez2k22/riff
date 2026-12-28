package com.musicglass.personal.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.musicglass.personal.R
import com.musicglass.personal.string

/** The page of a Short, from a tap on its title: its picture and words, its numbers, and what YouTube notes of it. */
@Composable internal fun ShortInfoSheet(details: WatchDetails, shown: Boolean, model: WatchModel, onClose: () -> Unit) {
    val video = details.video; val context = LocalContext.current
    WatchRise(shown, "watch_short_info", onClose, Modifier.fillMaxSize()) { pulls ->
        SheetHeading(shownTitle(video.id, video.title), "watch_short_info_close", pulls, onClose)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).testTag("watch_short_info_text")) {
            Box(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).height(200.dp)) { ShortPicture(WatchShort(video.id, video.title, video.views, video.channelId), Modifier.fillMaxSize()) }
            if (details.description.isNotBlank()) SelectionContainer { Text(remember(details) { written(details.description, details.links, {}) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } },
                color = White, style = WatchLook.body, modifier = Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap).testTag("watch_short_info_body")) }
            Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.edge), horizontalArrangement = Arrangement.SpaceEvenly) {
                fun words(line: String) = line.trim().split(' ', limit = 2)
                ratedCounts(details, null, model.mine.rating(details)).likes.takeIf { it.isNotBlank() }?.let { ShortFact(it, string(R.string.watch_likes)) }
                video.views.takeIf { it.isNotBlank() }?.let { val said = words(it); ShortFact(said[0], said.getOrElse(1) { "" }) }
                details.date.ifBlank { video.age }.takeIf { it.isNotBlank() }?.let { day -> val cut = day.lastIndexOf(", "); if (cut > 0) ShortFact(day.take(cut), day.drop(cut + 2)) else ShortFact(day, "") }
            }
            details.notes.forEachIndexed { at, note -> Box(Modifier.padding(horizontal = WatchLook.edge).testTag("watch_short_note:$at")) { NoteCard(note) { openWritten(context, it, model.choices.on(WatchSwitch.Straight)) } } }
        }
    }
}

@Composable private fun ShortFact(much: String, what: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(much, color = White, style = WatchLook.page); if (what.isNotEmpty()) Text(what, color = WatchLook.dim, style = WatchLook.small) }
