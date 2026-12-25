package com.musicglass.personal

import android.app.Activity
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

/** The bar is seen for a moment, then slides up. */
private const val STATUS_BAR_STAYS_MS = 900L
private const val LEAST_TOP_DP = 10f

/**
 * 1.0 (owner, 22 December): once Watch is open, the status bar slides up out of view and it has the whole screen.
 * A swipe from the top edge brings it back for a moment. Pages keep clear of a camera in the screen.
 */
@Composable internal fun FullWindow() {
    val activity = LocalActivity.current ?: return
    var gone by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(activity) {
        val content = activity.findViewById<View>(android.R.id.content)
        content?.let(::spareTheCamera)
        onDispose { content?.let { ViewCompat.setOnApplyWindowInsetsListener(it, null); ViewCompat.setWindowInsetsAnimationCallback(it, null) } }
    }
    LaunchedEffect(activity, ListenShows.now) { if (ListenShows.now) { gone = true; WindowCompat.getInsetsController(activity.window, activity.window.decorView).show(WindowInsetsCompat.Type.statusBars()) } else { if (!gone) delay(STATUS_BAR_STAYS_MS); gone = true; hideStatusBar(activity) } }
}
/** Listen keeps its clear status bar (owner, 25 December); only Watch has the whole screen. */
internal object ListenShows { var now by mutableStateOf(false) }

private fun hideStatusBar(activity: Activity) = WindowCompat.getInsetsController(activity.window, activity.window.decorView).run {
    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    hide(WindowInsetsCompat.Type.statusBars())
}

/** Every page asks how high the status bar is. While it is away, they are told how low the camera reaches instead. */
private fun spareTheCamera(content: View) {
    val least = (LEAST_TOP_DP * content.resources.displayMetrics.density).toInt()
    ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets -> sparing(insets, least) }
    ViewCompat.setWindowInsetsAnimationCallback(content, object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
        override fun onProgress(insets: WindowInsetsCompat, runningAnimations: MutableList<WindowInsetsAnimationCompat>) = sparing(insets, least)
    })
    ViewCompat.requestApplyInsets(content)
}

internal fun sparing(insets: WindowInsetsCompat, least: Int): WindowInsetsCompat {
    val bar = insets.getInsets(WindowInsetsCompat.Type.statusBars()); val camera = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
    val top = maxOf(bar.top, camera.top, least)
    return if (top == bar.top) insets else WindowInsetsCompat.Builder(insets).setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(bar.left, top, bar.right, bar.bottom)).build()
}
