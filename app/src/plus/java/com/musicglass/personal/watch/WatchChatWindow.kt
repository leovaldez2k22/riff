package com.musicglass.personal.watch

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.string

/*
 * The chat of a live video over other apps, in a small window that can be moved. It is there only while Riff is not on the
 * screen and the stream goes on, and only for who asked for it and allowed Riff to show over other apps.
 */

/** Which chat may go along, and of which video. */
@Immutable internal data class ChatAlong(val feed: ChatFeed, val video: WatchVideo)

/** A view outside of every activity has to bring its own life along. */
private class WindowLife : LifecycleOwner, SavedStateRegistryOwner { private val registry = LifecycleRegistry(this); private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry; override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    fun begin() { saved.performRestore(null); registry.currentState = Lifecycle.State.RESUMED }
    fun end() { registry.currentState = Lifecycle.State.DESTROYED } }

/** The one window. Everything here runs on the main thread. */
internal class ChatWindow(private val context: Context) { private val windows = context.getSystemService(WindowManager::class.java); private var shown: Pair<ComposeView, WindowLife>? = null
    private val place = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }
    fun show(content: @Composable (moved: (Float, Float) -> Unit) -> Unit) { if (shown != null || !mayShowOver(context)) return; val life = WindowLife(); life.begin(); if (place.y == 0) place.y = context.resources.displayMetrics.heightPixels / 2
        val view = ComposeView(context).apply { setViewTreeLifecycleOwner(life); setViewTreeSavedStateRegistryOwner(life); setContent { content(::move) } }
        // Leave to show over others may be taken back at any moment.
        try { windows.addView(view, place); shown = view to life } catch (_: RuntimeException) { life.end() } }
    private fun move(x: Float, y: Float) { val (view, _) = shown ?: return; place.x = (place.x + x.toInt()).coerceAtLeast(0); place.y = (place.y + y.toInt()).coerceAtLeast(0); try { windows.updateViewLayout(view, place) } catch (_: RuntimeException) { } }
    fun hide() { val (view, life) = shown ?: return; shown = null; try { windows.removeViewImmediate(view) } catch (_: RuntimeException) { }; life.end() } }
internal fun mayShowOver(context: Context) = Settings.canDrawOverlays(context)
/** Whether the chat goes along: asked for, the stream is still the one that plays, and Riff is on its way out. */
internal fun chatGoesAlong(wanted: Boolean, along: String?, plays: String?, wants: Boolean) = wanted && along != null && plays == along && wants

/** Shows and hides the window. It stands beside the whole of Watch, for the page of the video is gone while its picture floats. */
@Composable internal fun ChatFloats(model: WatchModel) { val context = LocalContext.current; val owner = LocalLifecycleOwner.current; val window = remember(context) { ChatWindow(context.applicationContext) }; val now by rememberUpdatedState(model.tools.chatAlong)
    DisposableEffect(owner, window) {
        val sees = LifecycleEventObserver { _, event -> when (event) {
            Lifecycle.Event.ON_PAUSE -> { val along = now; if (along != null && chatGoesAlong(model.tools.chatOver, mediaIdOf(along.video.id), model.playback.state.mediaId, model.playback.state.wantsPlayback)) window.show { moved -> ChatPane(along, moved, { window.hide(); openRiff(context) }) { window.hide() } } }
            Lifecycle.Event.ON_RESUME -> window.hide(); else -> Unit } }
        owner.lifecycle.addObserver(sees); onDispose { owner.lifecycle.removeObserver(sees); window.hide() } } }
private fun openRiff(context: Context) { context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } }

@Composable private fun ChatPane(along: ChatAlong, moved: (Float, Float) -> Unit, onOpen: () -> Unit, onClose: () -> Unit) { val feed = along.feed; LaunchedEffect(feed, feed.from, feed.tries) { feed.follow() }; val list = rememberLazyListState(); followsNewest(list, feed.lines.lastOrNull()?.id, feed.from)
    Column(Modifier.width(WatchLook.chatWide).height(WatchLook.chatHigh).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.over).testTag("watch_chat_window")) {
        Row(Modifier.fillMaxWidth().pointerInput(Unit) { detectDragGestures { change, by -> change.consume(); moved(by.x, by.y) } }.padding(start = WatchLook.badgeEdge), verticalAlignment = Alignment.CenterVertically) {
            Text(along.video.title, color = White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); WatchRound(WatchSigns.Open, string(R.string.open), "watch_chat_window_open", onClick = onOpen); WatchRound(WatchSigns.Close, string(R.string.close), "watch_chat_window_close", onClick = onClose) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(bottom = WatchLook.gap), reverseLayout = true) { items(feed.lines.asReversed(), { it.id }) { Text(brief(it), color = White, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadV)) } } } }
private fun brief(line: ChatLine): AnnotatedString = buildAnnotatedString { withStyle(SpanStyle(color = if (line.owner) WatchLook.chatOwner else if (line.moderator) WatchLook.accent else if (line.member) WatchLook.chatMember else WatchLook.dim)) { append(line.author) }; if (line.author.isNotEmpty()) append("  "); append(line.whole) }

/** The button in the chat. The first time it leads to where Android asks for leave. */
@SuppressLint("InlinedApi")
@Composable internal fun ChatOverButton(model: WatchModel) { val context = LocalContext.current; val on = model.tools.chatOver && mayShowOver(context)
    WatchRound(if (on) WatchSigns.Tick else WatchSigns.Swap, string(if (on) R.string.watch_chat_over_off else R.string.watch_chat_over_on), "watch_chat_over_apps") { val to = !on; model.tools.chatOver = to
        if (to && !mayShowOver(context)) { model.notice(string(R.string.watch_chat_over_allow)); try { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())) } catch (_: RuntimeException) { } } else model.notice(string(if (to) R.string.watch_chat_over_is else R.string.watch_chat_over_off)) } }
