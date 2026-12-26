package com.musicglass.personal

import android.content.ClipboardManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.watch.ListRow
import com.musicglass.personal.watch.watchPicture

/** Where a pasted playlist is looked through and saved to the account. */
@Composable internal fun PlaylistLinkScreen(model: ShellModel, bottom: Dp, provider: YouTubeMusicProvider, onNotice: (String) -> Unit, desk: PlaylistLinkDesk = PlaylistLinkDesk.shared) {
    val pages = remember(provider) { linkedPages(provider) }; val target = remember(provider) { linkedTarget(provider) }
    LaunchedEffect(provider.authRevision) { desk.owner(provider.authRevision) }
    PlaylistLinkParts(desk, model, bottom, provider.signedIn, provider.accountProfile?.name?.takeIf(String::isNotBlank), onLook = { desk.look(pages) }, onSignIn = { model.push(Route.Account) },
        onSave = { val revision = provider.authRevision
            desk.save(target, { provider.signedIn && provider.authRevision == revision }) { provider.refreshLibraryIndex(); if (desk.saved != null) { uiHaptic(HapticCue.Confirm); onNotice(string(R.string.made_playlist_x, desk.name.trim())) } else uiHaptic(HapticCue.Reject) } },
        onOpen = { list -> val name = desk.name.trim(); desk.clear(); model.back(); model.openCollection(list, name) })
}

@Composable internal fun PlaylistLinkParts(desk: PlaylistLinkDesk, model: ShellModel, bottom: Dp, signedIn: Boolean, account: String?, onLook: () -> Unit, onSignIn: () -> Unit, onSave: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current; val keyboard = LocalSoftwareKeyboardController.current; val list = desk.list
    val look = { keyboard?.hide(); uiHaptic(); onLook() }
    ScreenList(model, bottom) {
        item { BackHeading(string(R.string.library), model::back) }
        item { ScreenTitle(string(R.string.link_title), string(R.string.link_about)) }
        item(key = "link") { Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            OutlinedTextField(desk.text, desk::write, enabled = !desk.saving, singleLine = true, label = { Text(string(R.string.link_field)) },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { look() }), modifier = Modifier.fillMaxWidth().testTag("link_field"))
            if (list == null) Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                Button(look, enabled = desk.text.isNotBlank() && !desk.reading, modifier = Modifier.heightIn(min = RiffSpace.touch).testTag("link_look")) { Text(string(R.string.link_look)) }
                // The clipboard is read only when it is asked for: Android tells the user of every look into it.
                TextButton({ val words = context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                    desk.write(words.take(LINK_LONGEST)); if (words.isNotEmpty()) look() }, enabled = !desk.reading, modifier = Modifier.heightIn(min = RiffSpace.touch).testTag("link_paste")) { Text(string(R.string.link_paste)) }
            }
        } }
        if (desk.reading) item(key = "reading") { Text(if (desk.count == 0) string(R.string.loading) else quantity(R.plurals.n_songs, desk.count), color = Muted, modifier = Modifier.testTag("link_reading")) }
        desk.problem?.let { item(key = "problem") { Text(it, color = Pink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("link_problem")) } }
        if (list != null) {
            item(key = "save") { LinkSave(desk, list, signedIn, account, onSignIn, onSave, onOpen) }
            item(key = "all") { Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (desk.without.isEmpty()) quantity(R.plurals.n_songs, list.rows.size) else string(R.string.link_chosen, desk.chosen, list.rows.size), color = White, style = RiffText.sectionHeading, modifier = Modifier.weight(1f).semantics { heading() }.testTag("link_count"))
                if (!desk.begun) TextButton({ uiHaptic(); desk.turnAll() }, Modifier.heightIn(min = RiffSpace.touch).testTag("link_all")) { Text(string(if (desk.without.isEmpty()) R.string.link_none_chosen else R.string.link_all_chosen)) }
            } }
            itemsIndexed(list.rows, key = { at, _ -> "row:$at" }) { at, row -> LinkRow(row, at !in desk.without, !desk.begun) { uiHaptic(HapticCue.Selection); desk.turn(at) } }
        }
    }
}
private const val LINK_LONGEST = 2_000

@Composable private fun LinkSave(desk: PlaylistLinkDesk, list: LinkedList, signedIn: Boolean, account: String?, onSignIn: () -> Unit, onSave: () -> Unit, onOpen: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
    val saved = desk.saved; val chosen = desk.chosen
    val notes = listOfNotNull(if (list.lost > 0) quantity(R.plurals.link_lost, list.lost) else null, if (list.cut) string(R.string.link_cut, LINKED_MOST) else null)
    if (notes.isNotEmpty()) Text(notes.joinToString(" "), color = Muted, fontSize = RiffType.detail, modifier = Modifier.testTag("link_notes"))
    if (saved != null) {
        Text(string(R.string.link_saved, desk.name.trim(), quantity(R.plurals.n_songs, chosen)), color = White, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("link_saved"))
        Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Button({ uiHaptic(); onOpen(saved) }, Modifier.heightIn(min = RiffSpace.touch).testTag("link_open")) { Text(string(R.string.link_open)) }
            TextButton({ uiHaptic(); desk.clear() }, Modifier.heightIn(min = RiffSpace.touch).testTag("link_again")) { Text(string(R.string.link_again)) }
        }
        return@Column
    }
    OutlinedTextField(desk.name, { desk.name = it.take(PLAYLIST_TITLE_LIMIT) }, enabled = !desk.begun, singleLine = true, label = { Text(string(R.string.playlist_name)) }, modifier = Modifier.fillMaxWidth().testTag("link_name"))
    if (desk.saving) {
        Text(string(R.string.link_saving, desk.count, chosen), color = White, modifier = Modifier.testTag("link_saving"))
        val part = rememberSteady(desk.count.toFloat() / chosen.coerceAtLeast(1)); LinearProgressIndicator({ part.value }, Modifier.fillMaxWidth())
    } else if (!signedIn) {
        Text(string(R.string.link_sign_in), color = Muted)
        Button({ uiHaptic(); onSignIn() }, Modifier.heightIn(min = RiffSpace.touch).testTag("link_sign_in")) { Text(string(R.string.sign_in)) }
    } else {
        Button({ uiHaptic(); onSave() }, enabled = chosen > 0 && desk.name.isNotBlank(), modifier = Modifier.heightIn(min = RiffSpace.touch).testTag("link_save")) {
            Text(if (desk.begun) string(R.string.link_go_on) else quantity(R.plurals.link_save, chosen)) }
        Text(if (account == null) string(R.string.link_where) else string(R.string.link_where_x, account), color = Muted, fontSize = RiffType.detail)
    }
}

/** One song or video, and whether it comes along. */
@Composable private fun LinkRow(row: ListRow, along: Boolean, open: Boolean, onTurn: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.listRow).clickable(enabled = open, role = Role.Checkbox, onClick = onTurn).semantics { selected = along }.testTag("link_row"),
    horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap), verticalAlignment = Alignment.CenterVertically) {
    CatalogArtwork(watchPicture(row.video.id, large = false), row.video.id, Modifier.size(RiffSpace.listArtwork).clip(RoundedCornerShape(RiffRadius.artwork)).alpha(if (along) 1f else FADED))
    Column(Modifier.weight(1f).alpha(if (along) 1f else FADED)) {
        Text(row.video.title, color = White, fontSize = RiffType.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (row.video.channel.isNotBlank()) Text(row.video.channel, color = Muted, fontSize = RiffType.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (open) Icon(if (along) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = if (along) Pink else Muted, modifier = Modifier.size(RiffSpace.icon))
}
private const val FADED = .45f
