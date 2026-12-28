package com.musicglass.personal

import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow

/**
 * The chips and the field of the Search tab. While something is being typed the chips are YouTube's suggestions; a tap puts one
 * in the field, and its results follow. Otherwise they are the kinds (review 5.2, 5.4).
 */
@Composable internal fun SearchDock(model: ShellModel, suggested: List<String>, voice: VoiceSearchController, focus: FocusRequester, chips: Boolean, onTyping: (Boolean) -> Unit, onSearch: () -> Unit, onClear: () -> Unit, onVoice: () -> Unit,
    activeTag: String = model.searchFilter, onPickFilter: (String) -> Unit = { model.searchFilter = it }) {
    Column(Modifier.fillMaxWidth().padding(top = RiffSpace.tight), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        voice.message?.takeIf { !voice.listening }?.let { Text(it, color = White, style = RiffArtist.small, modifier = Modifier.padding(horizontal = RiffArtist.edge).semantics { liveRegion = LiveRegionMode.Polite }.testTag("search_voice_message")) }
        if (chips) key(suggested.isEmpty()) { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RiffSearch.fieldEdge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
            if (suggested.isNotEmpty()) suggested.forEach { text ->
                Box(Modifier.heightIn(min = RiffSpace.touch).clickable(role = Role.Button) { uiHaptic(); model.searchQuery = text }.testTag("search_suggestion_row"), contentAlignment = Alignment.Center) {
                    Box(Modifier.heightIn(min = RiffSearch.tagVisual).clip(CircleShape).background(RiffSearch.chip).then(searchEdge).padding(horizontal = RiffSearch.tagPadH), contentAlignment = Alignment.Center) {
                        Text(text, color = White, style = RiffSearch.tagText, maxLines = 1)
                    }
                }
            } else {
                @Composable fun kind(filter: String, label: Int, tag: String) = SearchTagChip(string(label), activeTag == filter, tag) { uiHaptic(HapticCue.Selection); onPickFilter(filter) }
                kind("All", R.string.all, "search_all")
                SearchShelf.entries.forEach { kind(it.filter, it.label, "search_" + it.name.lowercase()) }
                kind(LYRICS_SEARCH_FILTER, R.string.search_lyrics, "search_lyrics")
            }
        } }
        val name = string(R.string.search_youtube_music)
        val hint = when {
            voice.listening -> voice.message ?: string(R.string.listening)
            model.searchFilter == LYRICS_SEARCH_FILTER -> string(R.string.a_line_you_remember)
            model.searchFilter == "All" -> string(R.string.songs_albums_artists)
            else -> string(R.string.search_x, string(SearchShelf.entries.firstOrNull { it.filter == model.searchFilter }?.label ?: R.string.songs).lowercase())
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = RiffSearch.fieldEdge).heightIn(min = RiffSearch.field).clip(CircleShape).background(if (voice.listening) Pink else RiffSearch.paper)
            .padding(start = RiffSpace.rowPad, end = RiffSpace.tight), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, tint = RiffSearch.ink)
            Box(Modifier.weight(1f).padding(horizontal = RiffSpace.item), contentAlignment = Alignment.CenterStart) {
                // The field that keeps its own text: the older kind crashed when, with a real keyboard, it got the focus in the same frame as other words.
                val field = remember(model) { TextFieldState(model.searchQuery) }; val typed by remember(field) { derivedStateOf { field.text.toString() } }; val given = remember(field) { arrayOf(model.searchQuery) }
                fun give() { given[0] = field.text.toString(); model.searchQuery = given[0] }
                LaunchedEffect(field, model) { launch { snapshotFlow { field.text.toString() }.collect { if (it != given[0]) give() } }
                    // Only words that did not come from the field go into it, so nothing that is typed quickly is lost.
                    snapshotFlow { model.searchQuery }.collect { if (it != given[0]) { given[0] = it; field.setTextAndPlaceCursorAtEnd(it) } } }
                BasicTextField(field, inputTransformation = { if (length > ShellSavedState.MAX_QUERY) replace(ShellSavedState.MAX_QUERY, length, "") }, lineLimits = TextFieldLineLimits.SingleLine, textStyle = RiffSearch.input, cursorBrush = SolidColor(Pink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { give(); onSearch() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).focusRequester(focus).onFocusChanged { onTyping(it.isFocused) }.semantics { contentDescription = name }.testTag("search_input"),
                    decorator = { inner ->
                        Box(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch), contentAlignment = Alignment.CenterStart) {
                            if (typed.isEmpty()) Text(hint, color = if (voice.listening) RiffSearch.ink else RiffSearch.hint, style = RiffSearch.input, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            inner()
                        }
                    })
            }
            AnimatedVisibility(model.searchQuery.isNotEmpty(), enter = popsIn(), exit = popsOut()) { DockButton(Icons.Rounded.Close, string(R.string.clear_search), "search_clear", onClear) }
            DockButton(Icons.Rounded.Mic, string(R.string.voice_search), "search_voice", onVoice)
        }
    }
}
/** Compact search category pill inside a 48 dp minimum touch target (review 5.2). */
@Composable private fun SearchTagChip(label: String, chosen: Boolean, tag: String, onClick: () -> Unit) {
    val on = rememberChosen(chosen)
    Box(Modifier.heightIn(min = RiffSpace.touch).selectable(chosen, role = Role.Tab, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) {
        Box(Modifier.heightIn(min = RiffSearch.tagVisual).clip(CircleShape).drawBehind { drawRect(lerp(RiffSearch.chip, White, on.value)) }.then(searchEdge)
            .padding(horizontal = RiffSearch.tagPadH), contentAlignment = Alignment.Center) {
            BasicText(label, style = RiffSearch.tagText, maxLines = 1, color = { lerp(White, Color.Black, on.value) })
        }
    }
}
/** Keeps the chips visible on the darkest pages. */
private val searchEdge = Modifier.border(RiffLibrary.line, White.copy(alpha = .12f), CircleShape)
@Composable private fun DockButton(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) =
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = RiffSearch.ink) }
