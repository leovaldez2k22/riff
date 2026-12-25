package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.AccountBeside
import com.musicglass.personal.AccountFlow
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.GlassStyle
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalFlatGlass
import com.musicglass.personal.LocalGlassStyle
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.ManageAccount
import com.musicglass.personal.R
import com.musicglass.personal.SavedAccount
import com.musicglass.personal.SavedAccounts
import com.musicglass.personal.SignInAsk
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.avatarColor
import com.musicglass.personal.hapticClick
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import com.musicglass.personal.usedBy
import kotlinx.coroutines.launch
import androidx.compose.runtime.staticCompositionLocalOf

/** Whom Watch and Listen use; null where a page is shown without an account of the phone, as in a test. */
internal val LocalWatchAccounts = staticCompositionLocalOf<WatchAccounts?> { null }

/** Signing in, changing account and signing out on Watch, over everything else and without the bar and the shrunk video. */
@Composable internal fun WatchAccountPages(accounts: WatchAccounts, nav: WatchNav, glass: GlassStyle, notice: (String) -> Unit) {
    val motion = LocalMotionPolicy.current; val scope = rememberCoroutineScope(); val last = remember { mutableStateOf(SignInAsk()) }; nav.account?.let { last.value = it }
    AnimatedVisibility(nav.account != null, enter = fadeIn(GlassMotion.timed(GlassMotion.screenMs, motion)) + slideInVertically(GlassMotion.timed(GlassMotion.screenMs, motion)) { it / 12 }, exit = fadeOut(GlassMotion.exit(GlassMotion.screenMs, motion)) + slideOutVertically(GlassMotion.exit(GlassMotion.screenMs, motion)) { it / 12 }) {
        val side = remember(accounts) { WatchAccountSide(accounts, onClose = { nav.account = null }, onStart = { accounts.mend(); nav.account = null; nav.home() }) }
        Box(Modifier.fillMaxSize().background(WatchLook.ground).pointerInput(Unit) { }.testTag("watch_account")) {
            CompositionLocalProvider(LocalGlassStyle provides glass, LocalFlatGlass provides false) {
                AccountFlow(side, notice, watchSignIn(), last.value) { status, back, change, reconnect, verify, signOut ->
                    ManageAccount(side.provider, null, status, onBack = back, onChange = change, onReconnect = reconnect, onVerify = verify, onImported = {}, onSignOut = signOut, beside = side.beside,
                        onShare = { scope.launch { if (side.shareWithBeside()) { uiHaptic(HapticCue.Confirm); notice(string(R.string.signin_beside_same, string(R.string.listen))) } else notice(string(R.string.could_not_switch_accounts_safely_nothing_was)) } }) } } } } }

/** The accounts of this phone, as a tap on "Accounts" on You shows them: the one in use, the others to change to at once, and what else can be done. */
@Composable internal fun ColumnScope.AccountRows(provider: YouTubeMusicProvider, beside: AccountBeside?, onAsk: (SignInAsk) -> Unit) {
    val context = LocalContext.current; val kept = remember(context) { SavedAccounts(context) }; val all = remember(kept.revision, provider.authRevision) { kept.all() }
    val profile = provider.accountProfile.takeIf { provider.signedIn }; val now = all.firstOrNull { provider.signedIn && usedBy(provider, it) }
    if (provider.signedIn) AccountRow(profile?.artworkUrl, now?.key.orEmpty(), profile?.name?.ifBlank { null } ?: now?.name.orEmpty().ifBlank { string(R.string.watch_signin_account) }, profile?.email ?: now?.email ?: profile?.handle.orEmpty(), if (now != null && beside?.uses(now) == true) string(R.string.signin_in_both, string(R.string.watch), string(R.string.listen)) else "", true, "watch_account_now") { onAsk(SignInAsk()) }
    all.filter { it != now }.take(ROWS_MOST).forEach { one -> AccountRow(null, one.key, one.name.ifBlank { one.email.orEmpty() }.ifBlank { string(R.string.watch_signin_account) }, one.email.orEmpty(), if (beside?.uses(one) == true) string(R.string.signin_in_one, string(R.string.listen)) else "", false, "watch_account_other") { onAsk(SignInAsk(account = one.key)) } }
    WatchHairline()
    WatchMenuRow(if (provider.signedIn) WatchSigns.Plus else WatchSigns.Account, string(if (provider.signedIn || all.isNotEmpty()) R.string.watch_account_add else R.string.watch_you_sign_in), "watch_you_switch") { onAsk(SignInAsk(choose = true)) }
    if (provider.signedIn) { WatchMenuRow(WatchSigns.Gear, string(R.string.watch_account_manage), "watch_account_manage") { onAsk(SignInAsk()) }; WatchMenuRow(WatchSigns.Close, string(R.string.sign_out), "watch_account_leave") { onAsk(SignInAsk(leave = true)) } }
}
/** More than these stand on the page that lists them all. */
private const val ROWS_MOST = 4

@Composable private fun AccountRow(picture: String?, key: String, name: String, under: String, where: String, now: Boolean, tag: String, onPick: () -> Unit) { val said = listOf(name, under, where, if (now) string(R.string.signin_current) else "").filter { it.isNotBlank() }.joinToString()
    Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = hapticClick(onPick)).semantics(mergeDescendants = true) { contentDescription = said }.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap).testTag(tag), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
        if (picture != null) WatchFace(picture, name, WatchLook.avatar) else Box(Modifier.size(WatchLook.avatar).clip(CircleShape).background(avatarColor(key)), contentAlignment = Alignment.Center) { Text(name.trim().take(1).uppercase(), color = Color.Black, style = WatchLook.button) }
        Column(Modifier.weight(1f)) { Text(name, color = White, style = WatchLook.button, maxLines = 1, overflow = TextOverflow.Ellipsis); listOf(under, where).filter { it.isNotBlank() }.forEach { Text(it, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) } }
        if (now) Icon(WatchSigns.Tick, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.menuIcon)) } }
