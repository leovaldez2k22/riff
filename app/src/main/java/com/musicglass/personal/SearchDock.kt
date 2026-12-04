package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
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
 * in the field, and its results follow. Otherwise they are the kinds.
 */
@Composable internal fun SearchDock(model: ShellModel, suggested: List<String>, voice: VoiceSearchController, focus: FocusRequester, chips: Boolean, onTyping: (Boolean) -> Unit, onSearch: () -> Unit, onClear: () -> Unit, onVoice: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        voice.message?.takeIf { !voice.listening }?.let { Text(it, color = White, style = RiffArtist.small, modifier = Modifier.padding(horizontal = RiffArtist.edge).semantics { liveRegion = LiveRegionMode.Polite }.testTag("search_voice_message")) }
        if (chips) key(suggested.isEmpty()) { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = RiffSearch.fieldEdge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            if (suggested.isNotEmpty()) suggested.forEach { text ->
                Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffSearch.chip).then(searchEdge).clickable(role = Role.Button) { uiHaptic(); model.searchQuery = text }.padding(horizontal = RiffSpace.block).testTag("search_suggestion_row"), contentAlignment = Alignment.Center) {
                    Text(text, color = White, style = RiffArtist.title, maxLines = 1) }
            } else {
                @Composable fun kind(filter: String, label: Int, tag: String) = ChoiceChip(string(label), model.searchFilter == filter, tag, RiffSearch.chip, searchEdge) { uiHaptic(HapticCue.Selection); model.searchFilter = filter }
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
            .padding(start = RiffSpace.screenEdge, end = RiffSpace.chipGap), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, tint = RiffSearch.ink)
            Box(Modifier.weight(1f).padding(horizontal = RiffSpace.rowPad), contentAlignment = Alignment.CenterStart) {
                if (model.searchQuery.isEmpty()) Text(hint, color = if (voice.listening) RiffSearch.ink else RiffSearch.hint, style = RiffSearch.input, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(model.searchQuery, { model.searchQuery = it.take(ShellSavedState.MAX_QUERY) }, singleLine = true, textStyle = RiffSearch.input, cursorBrush = SolidColor(Pink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).wrapContentHeight().focusRequester(focus).onFocusChanged { onTyping(it.isFocused) }.semantics { contentDescription = name }.testTag("search_input"))
            }
            if (model.searchQuery.isNotEmpty()) DockButton(Icons.Rounded.Close, string(R.string.clear_search), "search_clear", onClear)
            DockButton(Icons.Rounded.Mic, string(R.string.voice_search), "search_voice", onVoice)
        }
    }
}
/** Keeps the chips visible on the darkest pages. */
private val searchEdge = Modifier.border(RiffLibrary.line, White.copy(alpha = .12f), CircleShape)
@Composable private fun DockButton(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) =
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = RiffSearch.ink) }
