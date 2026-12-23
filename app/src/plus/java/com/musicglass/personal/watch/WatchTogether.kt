package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.hapticClick
import com.musicglass.personal.jellyfin.JellyfinAccounts
import com.musicglass.personal.jellyfin.JellyfinGroups
import com.musicglass.personal.jellyfin.JellyfinPage
import com.musicglass.personal.jellyfin.JellyfinParts
import com.musicglass.personal.jellyfin.JellyfinTrouble
import com.musicglass.personal.jellyfin.said
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The groups on the server: join one, begin one, or see who is in one's own. */
@Composable internal fun WatchTogetherPage(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val context = LocalContext.current; val scope = rememberCoroutineScope()
    val account = remember(context) { JellyfinAccounts.get(context) }.active?.takeIf { it.token != null }; val groups = remember(account) { account?.let { JellyfinGroups(JellyfinAccounts.api(context), it) } }
    val list = remember(groups) { JellyfinParts { groups?.all().orEmpty().let { JellyfinPage(it, 0) } } }; val us = model.together; val here = us.group
    LaunchedEffect(list, here == null) { if (here == null) while (true) { if (list.items == null) list.more() else list.again(); delay(LOOK_MS) } }
    fun enter(id: String?, name: String) { if (groups == null || us.busy) return; scope.launch { val trouble = us.enter(groups, id, name); uiHaptic(if (trouble == null) HapticCue.Confirm else HapticCue.Reject)
        trouble?.let { model.notice(string(if (it == JellyfinTrouble.Failed.said()) R.string.jf_would_not else it)) } } }
    WatchGround(null) { LazyColumn(Modifier.fillMaxSize().testTag("watch_together"), contentPadding = padding) {
        item("top") { WatchTop(string(R.string.jf_together), "watch_server_title", nav::back) }
        if (here != null) { item("ours") { Column(Modifier.padding(horizontal = WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
            Text(here.name, color = White, style = WatchLook.page, modifier = Modifier.semantics { heading() }.testTag("server_group_name")); Text(string(R.string.jf_together_help), color = WatchLook.dim, style = WatchLook.body)
            Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { ServerPress(string(R.string.jf_choose_film)) { nav.back() }; WatchWord(string(R.string.jf_leave_group), "server_group_leave") { us.leave() } } } }
            item("who") { WatchHeading(string(R.string.jf_in_group), "server_group_people") }; items(here.people.distinct(), { it }) { Person(it) }; return@LazyColumn }
        item("new") { var name by remember { mutableStateOf("") }; val own = string(R.string.jf_group_of, account?.user.orEmpty()); Column(Modifier.padding(horizontal = WatchLook.edge), verticalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
            Text(string(R.string.jf_together_about), color = WatchLook.dim, style = WatchLook.body); com.musicglass.personal.jellyfin.JellyfinField(name, own, "server_group_field", icon = Icons.Rounded.Groups) { name = it.take(120) }
            ServerPress(string(R.string.jf_begin_group)) { enter(null, name.trim().ifEmpty { own }) } } }
        val found = list.items.orEmpty(); if (found.isNotEmpty()) item("head") { WatchHeading(string(R.string.jf_groups), "server_groups") }
        items(found, { it.id }) { one -> Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = hapticClick { enter(one.id, one.name) }).padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge).testTag("server_group"), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Groups, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.menuIcon)); Column(Modifier.weight(1f).padding(start = WatchLook.edge)) { Text(one.name, color = White, style = WatchLook.name); Text(one.people.distinct().joinToString(", "), color = WatchLook.dim, style = WatchLook.small, maxLines = 2) }
            Text(string(R.string.jf_join), color = WatchLook.accent, style = WatchLook.button) } }
        when { list.trouble != null -> item("state") { ContentProblem(string(list.trouble!!), { scope.launch { list.more() } }, Modifier.padding(horizontal = WatchLook.edge)) }
            list.items?.isEmpty() == true -> item("state") { ContentEmpty(string(R.string.jf_no_groups), Modifier.padding(horizontal = WatchLook.edge)) } }
    } } }
@Composable private fun Person(name: String) = Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag("server_group_person"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) { WatchFace(null, name, WatchLook.touch); Text(name, color = White, style = WatchLook.name) }
@Composable internal fun WatchWord(words: String, tag: String, onClick: () -> Unit) = Row(Modifier.clip(CircleShape).background(WatchLook.soft).clickable(role = Role.Button, onClick = hapticClick(onClick)).padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge).testTag(tag), verticalAlignment = Alignment.CenterVertically) { Text(words, color = White, style = WatchLook.name, maxLines = 1) }

/** Under a film that plays for a whole group: who watches along. */
@Composable internal fun TogetherLine(model: WatchModel, nav: (() -> Unit)?) { val here = model.together.group ?: return; val count = here.people.distinct().size
    Row(Modifier.then(if (nav != null) Modifier.clickable(role = Role.Button, onClick = hapticClick(nav)) else Modifier).fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).testTag("server_together_line"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        Icon(Icons.Rounded.Groups, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.menuIcon)); Text("${here.name} · ${quantity(R.plurals.jf_group_n, count)}", color = WatchLook.accent, style = WatchLook.button) } }
private const val LOOK_MS = 6_000L
