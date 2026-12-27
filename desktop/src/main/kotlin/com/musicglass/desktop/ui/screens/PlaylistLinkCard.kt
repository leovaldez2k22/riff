package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction

private const val LEFT_OUT_ALPHA = .45f

/** 0.51.0: a playlist from a link, on the import page: paste, look through, untick, save as the account's own. */
internal fun LazyListScope.playlistLinkItems(view: PlaylistLinkView, act: (PlaylistLinkAction) -> Unit, open: (DesktopCommand) -> Unit, readClipboard: () -> String?) {
    item(key = "link") { LinkField(view, act, readClipboard) }
    val list = view.list ?: return
    item(key = "link_save") { LinkSave(view, list, act, open) }
    itemsIndexed(list.songs, key = { at, _ -> "link:$at" }, contentType = { _, _ -> "link" }) { at, song ->
        LinkRow(song, at, at !in view.without, view.begun == null) { act(PlaylistLinkAction.Turn(at)) }
    }
}

@Composable private fun LinkText(value: String, hint: String, enabled: Boolean, tag: String, onGo: () -> Unit = {}, onChange: (String) -> Unit) =
    Box(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffDesktop.controlRadius)).padding(RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) RiffText(hint, style = RiffText.body, color = RiffColors.muted, maxLines = 1)
        BasicTextField(value, { onChange(it.filter { c -> !c.isISOControl() }) }, enabled = enabled, singleLine = true, textStyle = RiffText.body.copy(color = if (enabled) RiffColors.white else RiffColors.muted),
            cursorBrush = SolidColor(LocalAccent.current), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { onGo() }),
            modifier = Modifier.fillMaxWidth().riffTypingField().testTag(tag).semantics { contentDescription = hint })
    }

@Composable private fun LinkField(view: PlaylistLinkView, act: (PlaylistLinkAction) -> Unit, readClipboard: () -> String?) {
    var text by remember { mutableStateOf("") }
    RiffSectionCard("From a link", Modifier.testTag("playlist_link")) {
        RiffText("Paste the link of a YouTube or YouTube Music playlist to save a copy of your own.", color = RiffColors.muted, maxLines = 3)
        LinkText(text, "Playlist link", !view.reading && !view.saving, "link_text", { if (text.isNotBlank()) act(PlaylistLinkAction.Look(text)) }) { text = it.take(PASTED_LONGEST) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            if (view.reading) {
                RiffText(if (view.count == 0) "Reading the playlist…" else "Reading… ${counted(view.count, "song")}", modifier = Modifier.align(Alignment.CenterVertically).testTag("link_reading")
                    .semantics { liveRegion = LiveRegionMode.Polite })
                RiffButton("Stop", { act(PlaylistLinkAction.Stop) }, emphasis = ButtonEmphasis.Quiet)
            } else if (!view.saving) {
                RiffButton("Show songs", { act(PlaylistLinkAction.Look(text)) }, enabled = text.isNotBlank(), modifier = Modifier.testTag("link_look"),
                    emphasis = if (view.list == null) ButtonEmphasis.Primary else ButtonEmphasis.Secondary)
                RiffButton("Paste", { readClipboard()?.trim()?.takeIf { it.isNotEmpty() }?.let { text = it.take(PASTED_LONGEST); act(PlaylistLinkAction.Look(text)) } },
                    emphasis = ButtonEmphasis.Secondary, modifier = Modifier.testTag("link_paste"))
                if (view.list != null || view.problem != null) RiffButton("Clear", { text = ""; act(PlaylistLinkAction.Clear) }, emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("link_clear"))
            }
        }
        if (view.list == null) view.problem?.let { RiffText(it, maxLines = 4, modifier = Modifier.testTag("link_problem").semantics { liveRegion = LiveRegionMode.Polite }) }
    }
}

@Composable private fun LinkSave(view: PlaylistLinkView, list: LinkedPlaylist, act: (PlaylistLinkAction) -> Unit, open: (DesktopCommand) -> Unit) {
    val account = collectHostSlice<Pair<AccountToken, String>?>(null) { s -> (s.accountState as? AccountState.SignedIn)?.let { state -> s.accountToken?.let { it to state.profile?.name.orEmpty() } } }
    var name by remember(view.serial) { mutableStateOf(view.begun ?: list.name) }
    RiffSectionCard("Save as a playlist", Modifier.testTag("link_card"), tint = RiffSettingsHome.library) {
        val notes = listOfNotNull(
            if (list.lost > 0) "${counted(list.lost, "video")} in it ${if (list.lost == 1) "is" else "are"} private or deleted and cannot be copied." else null,
            if (list.cut) "It is longer than ${"%,d".format(LINKED_MOST)} songs; the rest is left out." else null)
        if (notes.isNotEmpty()) RiffText(notes.joinToString(" "), color = RiffColors.muted, maxLines = 4, modifier = Modifier.testTag("link_notes"))
        if (view.saved != null) {
            RiffText("Saved ${view.begun} with ${counted(view.chosen, "song")} to your account.", maxLines = 3, modifier = Modifier.testTag("link_saved").semantics { liveRegion = LiveRegionMode.Polite })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffButton("Open playlist", { open(DesktopCommand.BrowseProvider(view.saved, accountScope = account?.first?.scope)) }, emphasis = ButtonEmphasis.Primary, modifier = Modifier.testTag("link_open"))
                RiffButton("Another link", { act(PlaylistLinkAction.Clear) }, emphasis = ButtonEmphasis.Quiet)
            }
            return@RiffSectionCard
        }
        RiffText("Playlist name", color = RiffColors.muted)
        LinkText(name, "Playlist name", view.begun == null, "link_name") { name = it.take(LINK_NAME_LONGEST) }
        view.problem?.let { RiffText(it, maxLines = 4, modifier = Modifier.testTag("link_problem").semantics { liveRegion = LiveRegionMode.Polite }) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            when {
                view.saving -> {
                    RiffText("Saving ${view.count} of ${counted(view.chosen, "song")}…", modifier = Modifier.align(Alignment.CenterVertically).testTag("link_saving"))
                    RiffButton("Stop", { act(PlaylistLinkAction.Stop) }, emphasis = ButtonEmphasis.Quiet)
                }
                account == null -> {
                    RiffText("Sign in to save it to your account.", color = RiffColors.muted, modifier = Modifier.align(Alignment.CenterVertically))
                    RiffButton("Sign in", { open(DesktopCommand.SetRoute(WorkspaceRoute.Account)) }, emphasis = ButtonEmphasis.Primary, modifier = Modifier.testTag("link_sign_in"))
                }
                else -> RiffButton(if (view.begun != null) "Carry on" else "Save ${counted(view.chosen, "song")}", { act(PlaylistLinkAction.Save(name, account.first)) },
                    enabled = view.chosen > 0 && name.isNotBlank(), emphasis = ButtonEmphasis.Primary, modifier = Modifier.testTag("link_save"))
            }
            if (view.begun == null) RiffButton(if (view.without.isEmpty()) "Untick all" else "Tick all", { act(PlaylistLinkAction.TurnAll) }, emphasis = ButtonEmphasis.Quiet, modifier = Modifier.testTag("link_all"))
        }
        RiffText(listOfNotNull(if (view.without.isEmpty()) counted(list.songs.size, "song") else "${view.chosen} of ${counted(list.songs.size, "song")} ticked",
            account?.let { "A private playlist on YouTube Music" + if (it.second.isBlank()) "" else " for ${it.second}" }).joinToString(" · "), color = RiffColors.muted, maxLines = 2, modifier = Modifier.testTag("link_count"))
    }
}

/** One song or video, and whether it comes along. */
@Composable private fun LinkRow(song: LinkedSong, at: Int, along: Boolean, open: Boolean, onTurn: () -> Unit) = Row(
    Modifier.fillMaxWidth().then(if (open) Modifier.riffClickable(role = Role.Checkbox, label = if (along) "Leave out ${song.title}" else "Take along ${song.title}", onClick = onTurn) else Modifier)
        .semantics { selected = along }.padding(horizontal = RiffSpace.item, vertical = RiffSpace.tight).testTag("link_row"),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
    Box(Modifier.size(RiffDesktop.iconTarget), contentAlignment = Alignment.Center) { if (along) RiffIcon(RiffIcons.Check, tint = LocalAccent.current) }
    RiffText("${at + 1}", color = RiffColors.muted, style = RiffText.subtitle)
    Column(Modifier.weight(1f).alpha(if (along) 1f else LEFT_OUT_ALPHA)) {
        RiffText(song.title, style = RiffText.rowTitle, maxLines = 1)
        if (song.by.isNotBlank()) RiffText(song.by, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
    }
    if (song.length.isNotBlank()) RiffText(song.length, style = RiffText.subtitle, color = RiffColors.muted)
}
