package com.musicglass.personal.jellyfin

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.musicglass.personal.BentoHeading
import com.musicglass.personal.BentoHelp
import com.musicglass.personal.BentoLink
import com.musicglass.personal.BentoTile
import com.musicglass.personal.BentoTitle
import com.musicglass.personal.Coral
import com.musicglass.personal.FrostedAlertDialog
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.PillAction
import com.musicglass.personal.RiffRadius
import com.musicglass.personal.RiffSettings
import com.musicglass.personal.RiffSpace
import com.musicglass.personal.Route
import com.musicglass.personal.SettingsPage
import com.musicglass.personal.SettingsSection
import com.musicglass.personal.SettingsToggleRow
import com.musicglass.personal.ShellModel
import com.musicglass.personal.White
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.keep.kept
import com.musicglass.personal.keep.sizeOf
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun JellyfinTrouble.said() = when (this) { JellyfinTrouble.Address -> R.string.jf_bad_address; JellyfinTrouble.Unreachable -> R.string.jf_unreachable; JellyfinTrouble.NotJellyfin -> R.string.jf_not_jellyfin; JellyfinTrouble.TooOld -> R.string.jf_too_old
    JellyfinTrouble.NotSetUp -> R.string.jf_not_set_up; JellyfinTrouble.Refused -> R.string.jf_refused; JellyfinTrouble.NoQuickConnect -> R.string.jf_no_quick; JellyfinTrouble.Failed -> R.string.jf_failed }

/** The way to a server: find it, then a name and password or a code. */
@Stable internal class JellyfinJoin(private val api: JellyfinApi, private val accounts: JellyfinAccounts, private val io: CoroutineDispatcher = Dispatchers.IO) {
    /** The server that was found and now waits for a sign-in. */
    var server by mutableStateOf<JellyfinServer?>(null); private set
    var code by mutableStateOf<JellyfinCode?>(null); private set
    var busy by mutableStateOf(false); private set
    /** What went wrong last, as a text. */
    var trouble by mutableStateOf<Int?>(null); private set
    /** The servers that answered on the Wi-Fi; null until asked. */
    var near by mutableStateOf<List<JellyfinServer>?>(null); private set

    private suspend fun <T> doing(work: () -> T): T? { if (busy) return null; busy = true; trouble = null
        return try { withContext(io) { work() } } catch (e: CancellationException) { throw e } catch (e: JellyfinException) { trouble = e.trouble.said(); null } finally { busy = false } }
    suspend fun look(find: () -> List<JellyfinServer> = ::jellyfinNearby) { near = null; near = withContext(io) { find() } }
    suspend fun find(typed: String) { doing { api.find(typed) }?.let { server = it; code = null } }
    suspend fun signIn(name: String, password: String): Boolean { val to = server ?: return false; return keep(to, doing { api.signIn(to, name.trim(), password) }) }
    suspend fun askCode() { val to = server ?: return; code = doing { api.code(to) } }
    /** Waits until the code was typed somewhere; false when that did not happen or could not be asked. */
    suspend fun awaitCode(everyMs: Long = 3_000, tries: Int = 200): Boolean {
        val to = server ?: return false; val now = code ?: return false; var missed = 0
        repeat(tries) { delay(everyMs)
            val yes = try { withContext(io) { api.approved(to, now) } } catch (e: CancellationException) { throw e } catch (e: JellyfinException) { if (++missed > 3) { trouble = e.trouble.said(); code = null; return false }; false }
            if (yes) return keep(to, doing { api.signIn(to, now)}).also { code = null } }
        code = null; return false
    }
    private fun keep(to: JellyfinServer, user: JellyfinUser?): Boolean { if (user == null) return false; if (!accounts.add(to, user)) { trouble = R.string.jf_not_kept; return false }; server = null; return true }
    fun leave() { server = null; code = null; trouble = null }
    fun cancelCode() { code = null; trouble = null }
}

@Composable internal fun JellyfinTile(model: ShellModel) = BentoLink(string(R.string.jf_name), Icons.Rounded.Dns, "settings_jellyfin", Modifier.fillMaxWidth(),
    value = JellyfinAccounts.get(LocalContext.current).active?.server?.name ?: string(R.string.jf_tile), tint = Coral) { model.push(Route.Settings(SettingsSection.Jellyfin)) }

/** Settings, Library and privacy, Jellyfin: the servers signed in to, and the way to another. */
@Composable internal fun JellyfinScreen(model: ShellModel, bottom: Dp, onNotice: (String) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val accounts = remember(context) { JellyfinAccounts.get(context) }; val api = remember(context) { JellyfinAccounts.api(context) }; val join = remember(context) { JellyfinJoin(api, accounts) }
    var address by remember { mutableStateOf("") }; var looks by remember { mutableIntStateOf(0) }; var leaving by remember { mutableStateOf<JellyfinAccount?>(null) }
    LaunchedEffect(looks) { join.look() }
    fun welcome(name: String) { uiHaptic(HapticCue.Confirm); address = ""; onNotice(string(R.string.jf_welcome, name)) }
    fun find(what: String) { scope.launch { join.find(what); if (join.trouble != null) uiHaptic(HapticCue.Reject) } }

    val keptAll = kept(); val keptHere = remember(keptAll) { keptAll.filterKeys { com.musicglass.personal.ownServer(it) } }; var wifiOnly by remember { mutableStateOf(KeepStore.wifiOnly(context)) }; var clearing by remember { mutableStateOf(false) }
    if (clearing) FrostedAlertDialog({ clearing = false }, { Text(string(R.string.keep_remove_all_ask)) }, { Text(string(R.string.keep_remove_help)) },
        { TextButton({ clearing = false; uiHaptic(HapticCue.Confirm); KeepStore.get(context).remove(keptHere.keys) }, Modifier.testTag("keep_remove_all_yes")) { Text(string(R.string.keep_remove)) } }, { TextButton({ clearing = false }) { Text(string(R.string.cancel)) } })
    val fields = LocalFocusManager.current; join.server?.let { server -> JellyfinSignIn(server, join) { fields.clearFocus(); welcome(server.name) } }
    leaving?.let { account -> FrostedAlertDialog(onDismissRequest = { leaving = null }, title = { Text(string(R.string.jf_leave_title, account.server.name)) }, text = { Text(string(R.string.jf_leave_help)) },
        confirmButton = { TextButton(modifier = Modifier.testTag("jf_leave_yes"), onClick = { leaving = null; uiHaptic(HapticCue.Confirm); accounts.remove(account.key); KeepStore.get(context).removeOf("${JellyfinId.MARK}${account.key}:")
            // The server is told when it can be; the phone has forgotten the token either way.
            account.token?.let { token -> scope.launch(Dispatchers.IO) { runCatching { api.signOut(account.server.url, token) } } } }) { Text(string(R.string.jf_leave)) } },
        dismissButton = { TextButton({ leaving = null }) { Text(string(R.string.cancel)) } }) }

    SettingsPage(model, bottom, string(R.string.jf_name)) {
        if (accounts.all.isEmpty()) item(key = "help") { BentoHelp(string(R.string.jf_help), White) }
        accounts.all.forEach { account -> item(key = account.key) { val on = account.key == accounts.active?.key
            BentoTile(Modifier.fillMaxWidth(), lit = on && account.token != null, tint = Coral, tag = "jf_server") {
                BentoTitle(account.server.name); BentoHelp(if (account.token == null) string(R.string.jf_again_help) else string(R.string.jf_as, account.user)); BentoHelp(account.server.url)
                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    if (account.token == null) TextButton(enabled = !join.busy, onClick = { uiHaptic(); find(account.server.url) }) { Text(string(R.string.jf_again)) }
                    else TextButton(enabled = !on, modifier = Modifier.testTag("jf_use"), onClick = { uiHaptic(HapticCue.Selection); accounts.use(account.key) }) { Text(string(if (on) R.string.jf_in_use else R.string.jf_use)) }
                    TextButton({ leaving = account }, Modifier.testTag("jf_leave")) { Text(string(R.string.jf_leave)) }
                }
            } } }
        if (accounts.active?.let { it.admin && it.token != null } == true) item(key = "manage") { BentoLink(string(R.string.jf_manage), Icons.Rounded.Tune, "jf_manage", Modifier.fillMaxWidth(), tint = Coral) { model.push(Route.Settings(SettingsSection.JellyfinManage)) } }
        if (accounts.all.isNotEmpty()) item(key = "mixed") { SettingsToggleRow(string(R.string.jf_mixed), accounts.mixed, { accounts.mix(it) }, Icons.AutoMirrored.Rounded.QueueMusic, "jf_mixed") }
        if (accounts.all.isNotEmpty()) item(key = "keep_wifi") { SettingsToggleRow(string(R.string.keep_wifi_only), wifiOnly, { wifiOnly = it; KeepStore.wifiOnly(context, it); if (!it) Keeping.resume(context) }, Icons.Rounded.Download, "keep_wifi") }
        if (keptHere.isNotEmpty()) item(key = "kept") { BentoTile(Modifier.fillMaxWidth(), tag = "keep_all") { BentoTitle(string(R.string.keep_here)); BentoHelp(string(R.string.keep_here_x, quantity(R.plurals.keep_n, keptHere.size), sizeOf(context, keptHere.values)))
            TextButton({ clearing = true }, Modifier.testTag("keep_remove_all")) { Text(string(R.string.keep_remove_all)) } } }
        item(key = "add") { BentoTile(Modifier.fillMaxWidth(), tag = "jf_add") {
            BentoTitle(string(R.string.jf_add)); BentoHelp(string(R.string.jf_address_help))
            OutlinedTextField(address, { address = it.take(300) }, singleLine = true, shape = RoundedCornerShape(RiffRadius.pill), label = { Text(string(R.string.jf_address)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { if (address.isNotBlank()) find(address) }), modifier = Modifier.fillMaxWidth().padding(top = RiffSpace.item).testTag("jf_address"))
            if (join.server == null) join.trouble?.let { BentoHelp(string(it), White) }
            Spacer(Modifier.height(RiffSpace.item))
            PillAction(Icons.Rounded.Dns, string(R.string.jf_find), "jf_find", light = true, enabled = !join.busy && address.isNotBlank()) { find(address) }
        } }
        item(key = "near") { Column(verticalArrangement = Arrangement.spacedBy(RiffSettings.tileGap)) {
            BentoHeading(string(R.string.jf_near)); val near = join.near
            when { near == null -> BentoHelp(string(R.string.jf_looking)); near.isEmpty() -> BentoHelp(string(R.string.jf_none_near))
                else -> near.forEach { found -> BentoLink(found.name, Icons.Rounded.Dns, "jf_near", Modifier.fillMaxWidth(), value = found.url, tint = Coral) { if (!join.busy) find(found.url) } } }
            if (near != null) TextButton({ uiHaptic(); looks++ }) { Text(string(R.string.jf_look_again)) }
        } }
    }
}

/** Signing in to [server]: a name and password, or the code to type elsewhere. */
@Composable private fun JellyfinSignIn(server: JellyfinServer, join: JellyfinJoin, onDone: () -> Unit) {
    val scope = rememberCoroutineScope(); var name by remember(server) { mutableStateOf("") }; var password by remember(server) { mutableStateOf("") }; val code = join.code
    LaunchedEffect(code) { if (code != null && join.awaitCode()) onDone() }
    fun signIn() { if (!join.busy && name.isNotBlank()) scope.launch { if (join.signIn(name, password)) onDone() else { password = ""; uiHaptic(HapticCue.Reject) } } }
    FrostedAlertDialog(onDismissRequest = { if (!join.busy) join.leave() }, title = { Text(if (code == null) string(R.string.jf_sign_in_to, server.name) else string(R.string.jf_quick_title)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            if (code != null) { Text(code.code, color = White, fontSize = RiffSettings.big, modifier = Modifier.testTag("jf_code")); Text(string(R.string.jf_quick_help)) }
            else {
                if (server.open) Text(string(R.string.jf_open))
                OutlinedTextField(name, { name = it.take(200) }, singleLine = true, shape = RoundedCornerShape(RiffRadius.pill), label = { Text(string(R.string.jf_user)) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth().testTag("jf_user"))
                OutlinedTextField(password, { password = it.take(500) }, singleLine = true, shape = RoundedCornerShape(RiffRadius.pill), label = { Text(string(R.string.jf_password)) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { signIn() }), modifier = Modifier.fillMaxWidth().testTag("jf_password"))
                TextButton(enabled = !join.busy, modifier = Modifier.testTag("jf_quick"), onClick = { uiHaptic(); scope.launch { join.askCode() } }) { Text(string(R.string.jf_quick)) }
            }
            join.trouble?.let { Text(string(it), color = White, modifier = Modifier.testTag("jf_trouble")) }
        } },
        confirmButton = { if (code == null) TextButton(enabled = !join.busy && name.isNotBlank(), modifier = Modifier.testTag("jf_sign_in"), onClick = { uiHaptic(); signIn() }) { Text(string(R.string.jf_sign_in)) } },
        dismissButton = { TextButton(enabled = !join.busy, onClick = { if (code != null) join.cancelCode() else join.leave() }) { Text(string(R.string.cancel)) } })
}
