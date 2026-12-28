package com.musicglass.personal.watch

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.activity
import com.musicglass.personal.string
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.remember
import androidx.activity.ComponentActivity
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import kotlinx.coroutines.delay

/** Asks for the finger, the face or the code the phone itself is unlocked with. Riff keeps and sees none of them. */
internal object Unlock {
    /** While it is asked the phone may put a page of its own over Riff, and that is not leaving. */
    var asking = false; private set
    /** Instead of the phone, for tests. */
    var stands: ((done: (Boolean) -> Unit) -> Unit)? = null
    /** A phone that anybody can open has nothing to ask for. */
    fun possible(context: Context): Boolean = stands != null || context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    fun ask(activity: Activity?, title: String, done: (Boolean) -> Unit) { stands?.let { it(done); return }; if (activity == null || asking) return; asking = true
        fun over(good: Boolean) { asking = false; done(good) }
        try { BiometricPrompt.Builder(activity).setTitle(title).setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL).build().authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = over(true)
            override fun onAuthenticationError(code: Int, words: CharSequence?) = over(false) }) } catch (_: RuntimeException) { over(false) } }
}

/** The small window over other apps does not stop Riff, but whoever comes back from it was away. */
@Composable internal fun WatchLockSeesSmallWindow() { val context = LocalContext.current; val activity = context.activity() as? ComponentActivity ?: return
    DisposableEffect(activity) { val changed = Consumer<PictureInPictureModeChangedInfo> { if (it.isInPictureInPictureMode) WatchLock.left() else if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) WatchLock.back(WatchChoices(context).pick(WatchPick.Lock)) }
        activity.addOnPictureInPictureModeChangedListener(changed); onDispose { activity.removeOnPictureInPictureModeChangedListener(changed) } } }

/** Watch behind a finger. It opens once, and closes again a while after it was left. */
internal object WatchLock {
    /** Seconds; the first is "each time". */
    const val EACH_TIME = 1
    var opened by mutableStateOf(false); private set
    private var leftAt: Long? = null
    /** Rises when the lock is set or taken away, so that the door in front of an open page hears of it. */
    var changes by mutableStateOf(0); private set
    fun changed() { changes++ }
    fun wanted(context: Context): Boolean = WatchChoices(context).pick(WatchPick.Lock) > 0 && Unlock.possible(context)
    fun opens() { opened = true; leftAt = null }
    fun left(now: Long = SystemClock.elapsedRealtime()) { if (!Unlock.asking && leftAt == null) leftAt = now }
    fun back(after: Int, now: Long = SystemClock.elapsedRealtime()) { val since = leftAt ?: return; leftAt = null; if (closes(after, now - since)) opened = false }
    fun closes(after: Int, awayMs: Long) = after == EACH_TIME || awayMs >= after * 1_000L
    fun forget() { opened = false; leftAt = null }
}

/** Shows [content] or the door before it. What plays goes on behind it; none of Watch's pages is there meanwhile. */
@Composable internal fun WatchDoor(content: @Composable () -> Unit) { val context = LocalContext.current; val activity = context.activity(); val open = WatchLock.opened; val shut = remember(open, WatchLock.changes) { WatchLock.wanted(context) }
    if (Build.VERSION.SDK_INT >= 33) DisposableEffect(activity, shut) { activity?.setRecentsScreenshotEnabled(!shut); onDispose { activity?.setRecentsScreenshotEnabled(true) } }
    if (shut && !open) LockedPage { Unlock.ask(activity, string(R.string.watch_lock_title)) { if (it) WatchLock.opens() } } else content() }

/** While the small window grows to the whole screen, Android takes a question away again at once. */
private const val ASKS_AFTER_MS = 600L
@Composable internal fun LockedPage(onAsk: () -> Unit) { val owner = LocalLifecycleOwner.current
    // The phone asks only for a page that is in front.
    LaunchedEffect(owner) { owner.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }; delay(ASKS_AFTER_MS); onAsk() }
    Box(Modifier.fillMaxSize().background(WatchLook.ground).testTag("watch_locked"), contentAlignment = Alignment.Center) { Column(Modifier.widthIn(max = WatchLook.barMost).padding(WatchLook.inset), Arrangement.spacedBy(WatchLook.inset), Alignment.CenterHorizontally) {
        Box(Modifier.size(WatchLook.heart).clip(CircleShape).background(WatchLook.accent.copy(alpha = .2f)), contentAlignment = Alignment.Center) { Box(Modifier.size(WatchLook.bigPlay).clip(CircleShape).background(WatchLook.accent), contentAlignment = Alignment.Center) { Icon(WatchSigns.Lock, null, tint = WatchLook.onAccent) } }
        Text(string(R.string.watch_locked), color = White, style = WatchLook.heading, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Choice(string(R.string.watch_lock_open), "watch_unlock", WatchLook.chosen, WatchLook.onChosen, onAsk) } } }
/** The lock is changed only by who can open it. */
internal fun locks(model: WatchModel, answer: Int) { val context = model.appContext; if (answer == model.choices.pick(WatchPick.Lock)) return
    if (!Unlock.possible(context)) { model.notice(string(R.string.watch_lock_none)); return }
    Unlock.ask(model.front?.activity(), string(R.string.watch_lock_title)) { if (it) { WatchLock.opens(); model.choices.set(WatchPick.Lock, answer); WatchLock.changed() } } }
