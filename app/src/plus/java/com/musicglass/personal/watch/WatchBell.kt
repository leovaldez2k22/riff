package com.musicglass.personal.watch

import com.musicglass.personal.statusBarAway
import com.musicglass.personal.KeepStatusBarAway
import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.RiffSheet
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.launch

/** Whether the bell of a channel is on, for whoever is signed in here. */
@Composable internal fun rings(model: WatchModel, id: String): Boolean = WatchBells.get(LocalContext.current).rings(model.owner, id)

private fun activityOf(context: Context): Activity? = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
private fun asked(context: Context) = context.getSharedPreferences("watch_bells", Context.MODE_PRIVATE)
/** Written down that the phone was asked, whatever was answered. */
internal fun phoneAsked(context: Context) = asked(context).edit().putBoolean("asked", true).apply()
/** Whether the phone would still ask: it has not been asked for Watch, or said no only once. */
internal fun mayAsk(context: Context): Boolean = Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
    (!asked(context).getBoolean("asked", false) || activityOf(context)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true)
internal fun phoneSettings(context: Context) { try { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) { } }

/** A black sheet over the whole width, with a grab bar and room above its heading, as YouTube's. [content] is given the way to close it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun WatchWideSheet(tag: String, onClose: () -> Unit, content: @Composable ColumnScope.(close: (then: () -> Unit) -> Unit) -> Unit) { val away = statusBarAway(); val state = rememberModalBottomSheetState(skipPartiallyExpanded = true); val scope = rememberCoroutineScope()
    val round = RoundedCornerShape(topStart = WatchLook.panelCorner, topEnd = WatchLook.panelCorner)
    ModalBottomSheet(onClose, sheetState = state, containerColor = WatchLook.sheet, scrimColor = Color.Black.copy(alpha = .6f), shape = round, dragHandle = null, contentWindowInsets = { WindowInsets(0) }) {
        KeepStatusBarAway(away)
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = WatchLook.gap).testTag(tag)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = WatchLook.badgeRise, bottom = WatchLook.under).size(RiffSheet.handle).clip(CircleShape).background(WatchLook.handle))
            content { then -> scope.launch { state.hide() }.invokeOnCompletion { onClose(); then() } } } } }

/** One line of that sheet: a sign, a word, and at the end a tick or an arrow. */
@Composable internal fun BellRow(icon: ImageVector, label: String, tag: String, end: ImageVector? = null, chosen: Boolean? = null, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).clickable(role = if (chosen == null) Role.Button else Role.RadioButton) { uiHaptic(); onClick() }.semantics { if (chosen != null) selected = chosen }.padding(horizontal = WatchLook.edge).testTag(tag), Arrangement.spacedBy(WatchLook.under), Alignment.CenterVertically) {
    Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)); Text(label, color = White, style = WatchLook.menu, modifier = Modifier.weight(1f)); if (end != null) Icon(end, null, tint = White, modifier = Modifier.size(WatchLook.menuIcon)) }

/**
 * What the bell on a channel that is followed opens: whether new videos of the channel are told of, and the way to leave it. Where the phone lets
 * Riff tell nothing, it says so and leads to the phone's own settings. The phone is only asked once someone wants to be told.
 */
@Composable internal fun BellSheet(channel: WatchChannel, model: WatchModel, onClose: () -> Unit, onLeave: () -> Unit) { val context = LocalContext.current; val bells = WatchBells.get(context); val motion = LocalMotionPolicy.current
    var allowed by remember { mutableStateOf(WatchNews.allowed(context)) }; var may by remember { mutableStateOf(mayAsk(context)) }; LifecycleResumeEffect(Unit) { allowed = WatchNews.allowed(context); may = mayAsk(context); onPauseOrDispose { } }
    val on = bells.rings(model.owner, channel.id) && model.choices.on(WatchSwitch.News)
    fun ring(to: Boolean) { bells.set(model.owner, channel, to); if (to) model.choices.set(WatchSwitch.News, true); WatchNews.plan(context) }
    val asks = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes -> phoneAsked(context); allowed = WatchNews.allowed(context); may = mayAsk(context); if (yes && allowed) ring(true) }
    WatchWideSheet("watch_bell_sheet", onClose) { close ->
        Text(string(R.string.watch_bell_title), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge).semantics { heading() })
        AnimatedContent(allowed || may, transitionSpec = { fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) }, label = "bell") { choose -> Column(Modifier.fillMaxWidth()) {
            Text(string(if (choose) R.string.watch_bell_help else R.string.watch_bell_off_help), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(top = WatchLook.badgePadH, bottom = WatchLook.gap))
            if (!choose) BellRow(WatchSigns.BellOff, string(R.string.watch_bell_disabled), "watch_bell_settings", WatchSigns.Right) { phoneSettings(context) }
            else { BellRow(WatchSigns.BellRing, string(R.string.watch_bell_all), "watch_bell_all", WatchSigns.Tick.takeIf { on && allowed }, on && allowed) { if (allowed) { ring(true); close {} } else asks.launch(Manifest.permission.POST_NOTIFICATIONS) }
                BellRow(WatchSigns.BellOff, string(R.string.watch_bell_none), "watch_bell_none", WatchSigns.Tick.takeIf { !on || !allowed }, !on || !allowed) { ring(false); close {} } } } }
        WatchHairline(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap))
        BellRow(WatchSigns.PersonGone, string(R.string.watch_unsubscribe), "watch_unfollow") { close { bells.set(model.owner, channel, false); WatchNews.plan(context); onLeave() } }
    }
}

/** What a button that shows only the bell is called for whoever cannot see it. */
@Composable internal fun followedWords(rings: Boolean): String = string(if (rings) R.string.watch_subscribed_rings else R.string.watch_subscribed_quiet)
/** The bell of a channel that is followed, crossed out when nothing is told of it. [spoken] names it where it stands alone; null where its button says it all. */
@Composable internal fun BellSign(on: Boolean, modifier: Modifier = Modifier, spoken: String? = followedWords(on)) { val motion = LocalMotionPolicy.current
    AnimatedContent(on, if (spoken == null) modifier else modifier.semantics { contentDescription = spoken }, transitionSpec = { fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) }, label = "bell sign") { rings -> Icon(if (rings) WatchSigns.BellRing else WatchSigns.BellOff, null, tint = White) } }
