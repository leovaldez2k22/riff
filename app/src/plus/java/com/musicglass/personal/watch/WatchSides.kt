package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.Ink
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.LocalOtherSide
import com.musicglass.personal.SharedLinkInbox
import kotlinx.coroutines.flow.combine

internal enum class AppSide { Listen, Watch }

private const val SIDE_PREFS = "watch"
internal fun savedSide(context: Context): AppSide = context.getSharedPreferences(SIDE_PREFS, Context.MODE_PRIVATE).getString("side", null).let { name -> AppSide.entries.firstOrNull { it.name == name } ?: AppSide.Listen }
internal fun saveSide(context: Context, side: AppSide) = context.getSharedPreferences(SIDE_PREFS, Context.MODE_PRIVATE).edit().putString("side", side.name).apply()

/**
 * The two sides of the app. Only the one that shows is composed, so neither costs the other anything; where each was is
 * saved while it is away. A plain fade stands where the meteor shower comes (plan, phase 9).
 */
@Composable internal fun WatchSides(listen: @Composable () -> Unit, watch: @Composable (toListen: () -> Unit) -> Unit = { WatchApp(it) }) {
    val context = LocalContext.current; val motion = LocalMotionPolicy.current
    var side by remember { mutableStateOf(savedSide(context)) }
    var shown by remember { mutableStateOf(side) }
    val seen = remember { Animatable(1f) }; val kept = rememberSaveableStateHolder()
    fun go(to: AppSide) { side = to; saveSide(context, to) }
    LaunchedEffect(side) {
        if (shown != side) { if (!motion.reduced) seen.animateTo(0f, GlassMotion.timed(GlassMotion.selectionMs, motion)); shown = side }
        seen.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, motion))
    }
    // A YouTube Music link, an app shortcut or a pairing code belongs to Listen, whichever side is open.
    LaunchedEffect(Unit) {
        combine(SharedLinkInbox.pending, SharedLinkInbox.shortcut, SharedLinkInbox.syncPair) { a, b, c -> a != null || b != null || c != null }.collect { if (it && side == AppSide.Watch) go(AppSide.Listen) }
    }
    LaunchedEffect(Unit) { WatchInbox.collect { if (it != null && side == AppSide.Listen) go(AppSide.Watch) } }
    Box(Modifier.fillMaxSize().background(Ink).graphicsLayer { alpha = seen.value }) {
        kept.SaveableStateProvider(shown.name) {
            if (shown == AppSide.Listen) CompositionLocalProvider(LocalOtherSide provides { go(AppSide.Watch) }) { listen() } else watch { go(AppSide.Listen) }
        }
    }
}
