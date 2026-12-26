package com.musicglass.personal.watch

import android.media.AudioManager
import android.view.ViewTreeObserver
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PlaybackModes
import kotlinx.coroutines.delay

/** What a key, or a button of a gamepad, does in Watch: YouTube's own keys, as far as there is something for them here. */
internal enum class KeyDeed { Toggle, Back, On, FarBack, FarOn, Previous, Next, Full, Captions, Mute, Louder, Quieter, FrameBack, FrameOn, Slower, Faster, Search, Small, Close, Tenth, Controls }

/** [full]: the video fills the screen. [bare]: nothing on the page is chosen, so arrows and the middle key belong to the video. */
internal fun keyDeed(key: Key, shift: Boolean, full: Boolean, bare: Boolean): KeyDeed? = when (key) {
    Key.K, Key.Spacebar, Key.ButtonX, Key.ButtonStart -> KeyDeed.Toggle
    Key.J, Key.ButtonL1 -> KeyDeed.FarBack; Key.L, Key.ButtonR1 -> KeyDeed.FarOn
    Key.DirectionLeft -> if (full && bare) KeyDeed.Back else null; Key.DirectionRight -> if (full && bare) KeyDeed.On else null
    // On the remote of a television the middle key pauses, and up or down asks for the controls.
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA -> if (full && bare) KeyDeed.Toggle else null
    Key.DirectionUp, Key.DirectionDown -> if (full && bare) KeyDeed.Controls else null
    Key.P -> if (shift) KeyDeed.Previous else null; Key.N -> if (shift) KeyDeed.Next else null
    Key.ButtonL2 -> KeyDeed.Previous; Key.ButtonR2 -> KeyDeed.Next
    Key.F -> KeyDeed.Full; Key.C, Key.ButtonY -> KeyDeed.Captions; Key.M -> KeyDeed.Mute
    Key.Equals, Key.Plus, Key.NumPadAdd -> KeyDeed.Louder; Key.Minus, Key.NumPadSubtract -> KeyDeed.Quieter
    Key.Comma -> if (shift) KeyDeed.Slower else KeyDeed.FrameBack; Key.Period -> if (shift) KeyDeed.Faster else KeyDeed.FrameOn
    Key.Slash -> KeyDeed.Search; Key.I -> KeyDeed.Small; Key.Escape -> KeyDeed.Close
    else -> if (tenthOf(key) != null) KeyDeed.Tenth else null
}
private val DIGITS = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
private val PAD = listOf(Key.NumPad0, Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4, Key.NumPad5, Key.NumPad6, Key.NumPad7, Key.NumPad8, Key.NumPad9)
/** 0 to 9: so many tenths of the video. */
internal fun tenthOf(key: Key): Int? = DIGITS.indexOf(key).takeIf { it >= 0 } ?: PAD.indexOf(key).takeIf { it >= 0 }

@Stable internal class WatchKeys {
    val asks = FocusRequester()
    /** Rises with every key; the ring looks where the choice went. */
    var pressed by mutableIntStateOf(0)
    /** The last thing used was a key and not a finger. */
    var byKeys by mutableStateOf(false); private set
    /** A key went down. What the phone's own keyboard on the screen sends is still a finger, and brings no ring. */
    fun down(flags: Int, touching: Boolean) { byKeys = ringKey(flags, touching); if (byKeys) pressed++ }
    /** A finger came down, or the phone says that fingers are used again. */
    fun touched() { byKeys = false }
    /** Another page: the ring looks anew for what is chosen there. */
    fun turned() { if (byKeys) pressed++ }
    /** Nothing on the page is chosen. */
    var bare by mutableStateOf(true)
    var has by mutableStateOf(false)
    var lost by mutableIntStateOf(0)
}

private const val FAR_MS = 10_000L; private const val RETURNS_MS = 80L; private const val RING_LOOKS_MS = 700L; private const val SPEED_STEP = .25f; private const val SLOWEST = .25f; private const val FASTEST = 4f

/** Watch under the keys of a keyboard, a gamepad or a television's remote. A field that is written in keeps what is typed. */
@Composable internal fun Modifier.watchKeys(keys: WatchKeys, model: WatchModel, nav: WatchNav): Modifier { val context = LocalContext.current; val view = LocalView.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    // Keys reach nobody while nothing is chosen, so all of Watch is.
    LaunchedEffect(keys.lost) { delay(RETURNS_MS); if (!keys.has) runCatching { keys.asks.requestFocus() } }
    DisposableEffect(view) { val turns = ViewTreeObserver.OnTouchModeChangeListener { touching -> if (touching) keys.touched() }; view.viewTreeObserver.addOnTouchModeChangeListener(turns); onDispose { view.viewTreeObserver.removeOnTouchModeChangeListener(turns) } }
    fun moves(by: Long) { val at = (model.playback.currentPositionMs() + by).coerceAtLeast(0L); model.playback.seekTo(model.playback.state.durationMs.takeIf { it > 0 }?.let(at::coerceAtMost) ?: at) }
    fun does(deed: KeyDeed, key: Key): Boolean { val playback = model.playback; val video = model.video
        when (deed) { KeyDeed.Search -> { model.open = false; model.full = false; nav.choose(WatchRoot.Search); return true }
            KeyDeed.Close -> { if (model.full) model.full = false else if (model.open) model.open = false else if (nav.canGoBack) nav.back() else return false; return true }
            else -> if (video == null) return false }
        when (deed) {
            KeyDeed.Toggle -> playback.toggle(); KeyDeed.Previous -> model.previous(); KeyDeed.Next -> model.next()
            KeyDeed.Back -> moves(-model.choices.pick(WatchPick.DoubleTap) * 1000L); KeyDeed.On -> moves(model.choices.pick(WatchPick.DoubleTap) * 1000L); KeyDeed.FarBack -> moves(-FAR_MS); KeyDeed.FarOn -> moves(FAR_MS)
            KeyDeed.Full -> if (model.full) model.full = false else { model.open = true; model.full = true }
            KeyDeed.Small -> { model.full = false; model.open = !model.open }
            KeyDeed.Captions -> PlaybackModes.captions = !PlaybackModes.captions
            KeyDeed.Mute -> audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
            KeyDeed.Louder -> audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); KeyDeed.Quieter -> audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            KeyDeed.FrameBack -> model.tools.step(-1); KeyDeed.FrameOn -> model.tools.step(1)
            KeyDeed.Slower -> model.pickSpeed((playback.state.speed - SPEED_STEP).coerceAtLeast(SLOWEST)); KeyDeed.Faster -> model.pickSpeed((playback.state.speed + SPEED_STEP).coerceAtMost(FASTEST))
            KeyDeed.Tenth -> playback.state.durationMs.takeIf { it > 0 }?.let { playback.seekTo(it * (tenthOf(key) ?: 0) / 10) }
            // The controls come up and one of them is chosen as the arrow goes on.
            KeyDeed.Controls -> { model.asksControls++; return false }
            else -> Unit }
        return true }
    return onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) keys.down(it.nativeKeyEvent.flags, view.isInTouchMode); false }
        .onKeyEvent { event -> if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) false else keyDeed(event.key, event.isShiftPressed, model.full, keys.bare)?.let { does(it, event.key) } ?: false }
        .focusRequester(keys.asks).onFocusChanged { keys.bare = it.isFocused || !it.hasFocus; keys.has = it.hasFocus; if (!it.hasFocus) keys.lost++ }.focusTarget() }

/** Whether a key asks for the ring: a real one takes the phone out of its touch mode before it comes here, and one of the keyboard on the screen says what it is. */
internal fun ringKey(flags: Int, touching: Boolean) = !touching && flags and android.view.KeyEvent.FLAG_SOFT_KEYBOARD == 0

/** Where the keys are: a ring around what is chosen, for a remote control or a keyboard. A finger puts it away. */
@Composable internal fun KeyRing(keys: WatchKeys) { val view = LocalView.current; var place by remember { mutableStateOf<Rect?>(null) }; val motion = LocalMotionPolicy.current
    LaunchedEffect(keys.pressed, keys.byKeys) { if (!keys.byKeys) { place = null; return@LaunchedEffect }; val seen = android.graphics.Rect(); var begun = -1L; var looks = true
        while (looks) withFrameMillis { now -> if (begun < 0) begun = now; looks = now - begun < RING_LOOKS_MS; view.getFocusedRect(seen); place = ringPlace(seen, view.width, view.height) } }
    val to = place ?: return; val at by animateRectAsState(to, GlassMotion.settle(motion), label = "key ring"); val tint = WatchLook.accent
    Canvas(Modifier.fillMaxSize()) { val out = WatchLook.ringOut.toPx(); val ring = Rect(at.left - out, at.top - out, at.right + out, at.bottom + out)
        drawRoundRect(tint, ring.topLeft, ring.size, CornerRadius(minOf(ring.height / 2, WatchLook.ringCorner.toPx())), Stroke(WatchLook.ring.toPx())) } }
/** Null where all of the screen, or nothing, is chosen. */
internal fun ringPlace(seen: android.graphics.Rect, wide: Int, high: Int): Rect? = Rect(seen.left.toFloat(), seen.top.toFloat(), seen.right.toFloat(), seen.bottom.toFloat()).takeIf { !seen.isEmpty && (seen.width() < wide * .98f || seen.height() < high * .9f) }
