package com.musicglass.personal.jellyfin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import com.musicglass.personal.PageHeading
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.RiffArtist
import com.musicglass.personal.RiffRadius
import com.musicglass.personal.RiffSpace
import com.musicglass.personal.Route
import com.musicglass.personal.ShellModel
import com.musicglass.personal.hapticClick
import com.musicglass.personal.string
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What a server's music has for some words. */
internal data class JellyfinFound(val songs: List<ProviderTrack>, val cards: List<JellyfinCard>) { val none get() = songs.isEmpty() && cards.isEmpty() }

/** Asks [find] for [words] once they stand still; null while nothing is known. What fails counts as nothing found: this stands beside another search. */
@Composable internal fun <T : Any> rememberFound(of: Any?, words: String, find: (String) -> T): T? {
    var found by remember(of, words) { mutableStateOf<T?>(null) }
    LaunchedEffect(of, words) { if (words.isBlank()) return@LaunchedEffect; delay(STILL_MS)
        found = try { withContext(Dispatchers.IO) { find(words) } } catch (e: CancellationException) { throw e } catch (_: JellyfinException) { null } }
    return found
}
private const val STILL_MS = 250L

/** "From your Jellyfin", in Listen's search beside what YouTube Music found. Nothing at all where the server has nothing. */
@Composable internal fun JellyfinFoundRow(words: String, model: ShellModel, playback: PlaybackGateway, onNotice: (String) -> Unit) {
    val context = LocalContext.current; val account = remember(context) { JellyfinAccounts.get(context) }.active?.takeIf { it.token != null } ?: return
    val music = remember(account) { JellyfinMusic(JellyfinAccounts.api(context), account) }
    // What was found a moment ago stays while the list around it changes from loading to loaded.
    val fresh = rememberFound(music, words, music::find); if (fresh != null) lastFound = Triple(account.key, words, fresh)
    val found = (fresh ?: lastFound?.takeIf { it.first == account.key && it.second == words }?.third)?.takeUnless { it.none } ?: return
    Column(Modifier.fillMaxWidth().testTag("search_jellyfin")) {
        PageHeading(string(R.string.jf_from), Modifier.padding(top = RiffSpace.item), onAll = { model.push(Route.OwnServer(FIND, "", words)) })
        Column(Modifier.padding(horizontal = RiffArtist.edge)) {
            found.songs.take(SONGS_SHOWN).forEachIndexed { at, song -> JellyfinSongRow(song, playback, onNotice) { playback.playCollection(found.songs, at, words) } }
            found.cards.take(if (found.songs.isEmpty()) 4 else 2).chunked(2).forEach { JellyfinCovers(it, 2, model) }
        }
    }
}
internal const val FIND = "Find"
private var lastFound: Triple<String, String, JellyfinFound>? = null
private const val SONGS_SHOWN = 3

/** The field over the server's own lists. */
@Composable internal fun JellyfinField(words: String, name: String, tag: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Rounded.Search, onWords: (String) -> Unit) { val focus = LocalFocusManager.current
    OutlinedTextField(words, { onWords(it.take(160)) }, modifier.fillMaxWidth().testTag(tag), singleLine = true, shape = RoundedCornerShape(RiffRadius.pill), placeholder = { Text(name) }, leadingIcon = { Icon(icon, null) },
        trailingIcon = if (words.isEmpty()) null else ({ IconButton(hapticClick { onWords("") }) { Icon(Icons.Rounded.Close, string(R.string.clear_search)) } }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })) }
