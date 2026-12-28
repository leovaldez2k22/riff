package com.musicglass.personal.jellyfin

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.musicglass.personal.BentoHeading
import com.musicglass.personal.BentoHelp
import com.musicglass.personal.BentoTile
import com.musicglass.personal.BentoTitle
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.Coral
import com.musicglass.personal.FrostedAlertDialog
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.RiffRadius
import com.musicglass.personal.RiffSettings
import com.musicglass.personal.RiffSpace
import com.musicglass.personal.SettingsPage
import com.musicglass.personal.SettingsToggleRow
import com.musicglass.personal.ShellModel
import com.musicglass.personal.White
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the management page knows, read anew while it is open. */
@Stable internal class JellyfinDesk(private val manage: JellyfinManage, private val io: CoroutineDispatcher = Dispatchers.IO) {
    var state by mutableStateOf<JellyfinState?>(null); private set
    var guests by mutableStateOf<List<JellyfinGuest>>(emptyList()); private set
    var folders by mutableStateOf<List<JellyfinFolder>>(emptyList()); private set
    var tasks by mutableStateOf<List<JellyfinTask>>(emptyList()); private set
    var people by mutableStateOf<List<JellyfinPerson>>(emptyList()); private set
    var events by mutableStateOf<List<JellyfinEvent>>(emptyList()); private set
    var trouble by mutableStateOf<Int?>(null); private set
    var busy by mutableStateOf(false); private set
    /** What to say while the server is away because it was told to: not answering is then no trouble. */
    var away by mutableStateOf<Int?>(null); private set
    private var gone = false; private var answers = 0

    /** What moves: who is there and what runs. [all] reads the rest too. */
    suspend fun readAll(all: Boolean) { try {
        withContext(io) { Triple(manage.guests(), manage.tasks(), manage.folders()) }.let { (who, what, where) -> guests = who; tasks = what; folders = where }
        if (all) withContext(io) { Triple(manage.state(), manage.people(), manage.events()) }.let { (now, who, what) -> state = now; people = who; events = what }
        // It answers for a moment after it was told; it is back once it was silent, or never was.
        trouble = null; if (away != null && (gone || ++answers >= STILL_THERE)) away = null } catch (e: CancellationException) { throw e } catch (e: JellyfinException) { if (away != null) gone = true else trouble = e.trouble.said() } }
    /** Does [work] on the server and then reads anew; null when it went well, else what went wrong. */
    suspend fun act(all: Boolean = true, rests: Int? = null, work: JellyfinManage.() -> Unit): Int? { if (busy) return null; busy = true
        return try { withContext(io) { manage.work() }; if (rests != null) { gone = false; answers = 0; trouble = null; away = rests } else readAll(all); null } catch (e: CancellationException) { throw e } catch (e: JellyfinException) { e.trouble.said() } finally { busy = false } }
    private companion object { const val STILL_THERE = 4 }
}

/** Settings, Jellyfin, managing the server: only for whom the server says is its administrator. */
@Composable internal fun JellyfinManageScreen(model: ShellModel, bottom: Dp, onNotice: (String) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val account = remember(context) { JellyfinAccounts.get(context) }.active?.takeIf { it.admin && it.token != null }
    val desk = remember(account) { account?.let { JellyfinDesk(JellyfinManage(JellyfinAccounts.api(context), it)) } }; val owner = LocalLifecycleOwner.current
    // Only while it is on the screen, and quicker while the server works on something.
    if (desk != null) LaunchedEffect(desk) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { var turn = 0; while (true) { desk.readAll(turn++ % 6 == 0); delay(if (desk.tasks.any { it.part != null }) 2_000 else 5_000) } } }
    fun act(done: Int?, rests: Int? = null, work: JellyfinManage.() -> Unit) { scope.launch { val trouble = desk?.act(rests = rests, work = work); if (trouble == null) { uiHaptic(HapticCue.Confirm); done?.let { onNotice(string(it)) } } else { uiHaptic(HapticCue.Reject); onNotice(string(trouble)) } } }
    var sure by remember { mutableStateOf<Pair<Int, JellyfinManage.() -> Unit>?>(null) }; var telling by remember { mutableStateOf<JellyfinGuest?>(null) }; var adding by remember { mutableStateOf(false) }; var allTasks by remember { mutableStateOf(false) }; var allEvents by remember { mutableStateOf(false) }

    sure?.let { (what, work) -> FrostedAlertDialog({ sure = null }, { Text(string(what)) }, { Text(string(R.string.jf_sure_help)) }, { TextButton({ sure = null; act(null, if (what == R.string.jf_shut_ask) R.string.jf_is_off else R.string.jf_is_restarting, work) }, Modifier.testTag("jf_sure_yes")) { Text(string(R.string.jf_sure_yes)) } }, { TextButton({ sure = null }) { Text(string(R.string.cancel)) } }) }
    telling?.let { guest -> var text by remember(guest) { mutableStateOf("") }
        FrostedAlertDialog({ telling = null }, { Text(string(R.string.jf_tell_x, guest.user)) }, { Field(text, R.string.jf_message, "jf_message") { text = it.take(500) } },
            { TextButton(enabled = text.isNotBlank(), modifier = Modifier.testTag("jf_message_send"), onClick = { telling = null; act(R.string.jf_told) { say(guest.id, text, account?.user.orEmpty()) } }) { Text(string(R.string.jf_send)) } }, { TextButton({ telling = null }) { Text(string(R.string.cancel)) } }) }
    if (adding) { var name by remember { mutableStateOf("") }; var word by remember { mutableStateOf("") }
        FrostedAlertDialog({ adding = false }, { Text(string(R.string.jf_add_person)) }, { Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) { Field(name, R.string.jf_user, "jf_new_user") { name = it.take(100) }; Field(word, R.string.jf_password, "jf_new_password", hidden = true) { word = it.take(500) }; Text(string(R.string.jf_add_person_help)) } },
            { TextButton(enabled = name.isNotBlank() && word.isNotEmpty(), modifier = Modifier.testTag("jf_new_yes"), onClick = { adding = false; act(R.string.jf_added_person) { addPerson(name, word) } }) { Text(string(R.string.jf_add_yes)) } }, { TextButton({ adding = false }) { Text(string(R.string.cancel)) } }) }

    SettingsPage(model, bottom, string(R.string.jf_manage)) {
        if (desk == null) { item(key = "none") { ContentEmpty(string(R.string.jf_not_yours)) }; return@SettingsPage }
        desk.away?.let { away -> item(key = "away") { BentoTile(Modifier.fillMaxWidth(), lit = true, tint = Coral, tag = "jf_away") { BentoTitle(string(away)) } } }
        desk.trouble?.let { trouble -> item(key = "trouble") { ContentProblem(string(trouble), { scope.launch { desk.readAll(true) } }) } }
        desk.state?.let { now -> item(key = "state") { BentoTile(Modifier.fillMaxWidth(), lit = true, tint = Coral, tag = "jf_state") { BentoTitle(now.name); BentoHelp(string(R.string.jf_version, now.version), White)
            if (now.free > 0) BentoHelp(string(R.string.jf_room, Formatter.formatShortFileSize(context, now.free), Formatter.formatShortFileSize(context, now.free + now.used)), White)
            if (now.update) BentoHelp(string(R.string.jf_update), White); if (now.restartNeeded) BentoHelp(string(R.string.jf_restart_needed), White)
            Row { TextButton({ sure = R.string.jf_restart_ask to { restart() } }, Modifier.testTag("jf_restart"), enabled = !desk.busy && desk.away == null && now.restarts) { Text(string(R.string.jf_restart)) }
                TextButton({ sure = R.string.jf_shut_ask to { shutDown() } }, Modifier.testTag("jf_shut"), enabled = !desk.busy && desk.away == null) { Text(string(R.string.jf_shut)) } } } } }
        if (desk.guests.isNotEmpty()) item(key = "guests") { Group(R.string.jf_guests) { desk.guests.forEach { one -> BentoTile(Modifier.fillMaxWidth(), lit = one.playing != null, tint = Coral, tag = "jf_guest") {
            BentoTitle(one.user.ifEmpty { one.device }); BentoHelp("${one.app} · ${one.device}")
            one.playing?.let { BentoHelp(string(if (one.paused) R.string.jf_paused_x else R.string.jf_playing_x, it), White); if (one.converted) BentoHelp(string(R.string.jf_converting)) }
            if (one.remote) Row { if (one.playing != null) { TextButton({ act(null) { pause(one.id) } }, Modifier.testTag("jf_guest_pause")) { Text(string(if (one.paused) R.string.jf_go_on else R.string.jf_pause)) }; TextButton({ act(null) { stop(one.id) } }, Modifier.testTag("jf_guest_stop")) { Text(string(R.string.jf_stop)) } }
                TextButton({ telling = one }, Modifier.testTag("jf_guest_tell")) { Text(string(R.string.jf_message)) } } } } } }
        if (desk.folders.isNotEmpty()) item(key = "folders") { Group(R.string.jf_libraries) { BentoTile(Modifier.fillMaxWidth(), tag = "jf_folders") {
            desk.folders.forEach { one -> Line(one.name, if (one.busy) string(R.string.jf_scanning) else null, string(R.string.jf_scan), "jf_scan", !one.busy && !desk.busy) { act(R.string.jf_scan_began) { scan(one.id) } } }
            PillAction(Icons.Rounded.Refresh, string(R.string.jf_scan_all), "jf_scan_all", light = true, enabled = !desk.busy) { act(R.string.jf_scan_began) { scan() } } } } }
        if (desk.people.isNotEmpty()) item(key = "people") { Group(R.string.jf_people) { desk.people.forEach { one -> var open by remember(one.id) { mutableStateOf(false) }; val me = one.id == account?.userId
            BentoTile(Modifier.fillMaxWidth(), onClick = { uiHaptic(); open = !open }, tag = "jf_person") { BentoTitle(one.name); BentoHelp(string(if (one.off) R.string.jf_person_off else if (one.owner) R.string.jf_person_owner else R.string.jf_person))
                if (open) { SettingsToggleRow(string(R.string.jf_may_download), one.downloads, { yes -> act(null) { allow(one, JellyfinRight.Downloads, yes) } }, Icons.Rounded.Download, "jf_may_download")
                    SettingsToggleRow(string(R.string.jf_may_tv), one.tv, { yes -> act(null) { allow(one, JellyfinRight.Tv, yes) } }, Icons.Rounded.LiveTv, "jf_may_tv")
                    // One cannot lock oneself out, nor another who runs the server.
                    if (!me && !one.owner) SettingsToggleRow(string(R.string.jf_person), !one.off, { yes -> act(null) { allow(one, JellyfinRight.Off, !yes) } }, Icons.AutoMirrored.Rounded.Login, "jf_may_sign_in") } } }
            TextButton({ adding = true }, Modifier.testTag("jf_add_person")) { Text(string(R.string.jf_add_person)) } } }
        if (desk.tasks.isNotEmpty()) item(key = "tasks") { Group(R.string.jf_tasks) { BentoTile(Modifier.fillMaxWidth(), tag = "jf_tasks") {
            desk.tasks.filter { allTasks || it.part != null || it.failed }.ifEmpty { desk.tasks.take(3) }.forEach { one -> Line(one.name, one.part?.let { string(R.string.keep_percent, it) } ?: if (one.failed) string(R.string.jf_task_failed) else null, string(if (one.part != null) R.string.jf_stop else R.string.jf_run), "jf_task", !desk.busy) { act(null) { if (one.part != null) halt(one.id) else run(one.id) } }
                one.part?.let { LinearProgressIndicator({ it / 100f }, Modifier.fillMaxWidth(), color = Coral) } }
            TextButton({ uiHaptic(); allTasks = !allTasks }, Modifier.testTag("jf_all_tasks")) { Text(string(if (allTasks) R.string.jf_fewer else R.string.jf_all_tasks)) } } } }
        if (desk.events.isNotEmpty()) item(key = "events") { Group(R.string.jf_events) { BentoTile(Modifier.fillMaxWidth(), tag = "jf_events") { desk.events.take(if (allEvents) 20 else 5).forEach { one -> Text(one.what, color = if (one.bad) Coral else White, modifier = Modifier.padding(top = RiffSpace.item)); BentoHelp(DateUtils.getRelativeTimeSpanString(one.atMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()) }
            if (desk.events.size > 5) TextButton({ uiHaptic(); allEvents = !allEvents }) { Text(string(if (allEvents) R.string.jf_fewer else R.string.jf_all_tasks)) } } } }
    }
}

@Composable private fun Group(name: Int, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(RiffSettings.tileGap)) { BentoHeading(string(name)); content() }
@Composable private fun Line(name: String, under: String?, does: String, tag: String, enabled: Boolean, onDo: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(name, color = White); under?.let { BentoHelp(it) } }; TextButton(onDo, Modifier.testTag(tag), enabled) { Text(does) } }
@Composable private fun Field(text: String, name: Int, tag: String, hidden: Boolean = false, onChange: (String) -> Unit) = OutlinedTextField(text, onChange, singleLine = true, shape = RoundedCornerShape(RiffRadius.pill), label = { Text(string(name)) },
    visualTransformation = if (hidden) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None, keyboardOptions = KeyboardOptions(keyboardType = if (hidden) KeyboardType.Password else KeyboardType.Text, imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth().testTag(tag))
