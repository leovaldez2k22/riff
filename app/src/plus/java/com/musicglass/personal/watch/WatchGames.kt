package com.musicglass.personal.watch

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.KeepStatusBarAway
import com.musicglass.personal.PillAction
import com.musicglass.personal.R
import com.musicglass.personal.StrictWebViewClient
import com.musicglass.personal.httpsAddressOn
import com.musicglass.personal.openWebPage
import com.musicglass.personal.statusBarAway
import com.musicglass.personal.string
import kotlinx.coroutines.delay

/*
 * One of YouTube's small games, on its own page of YouTube's site in a window of the browser that Android brings along. Riff
 * hands it nothing: who is signed in to Riff through YouTube's web page is signed in there as well, because Android keeps the
 * cookies of both in one place, and everyone else plays signed out.
 */

private fun gameAddress(id: String) = "https://www.youtube.com/playables/$id"
private val YOUTUBE = listOf("youtube.com")

/** Where an address that the game's page wants to open may go. */
internal enum class GameWay { Here, Outside, Nowhere }
/**
 * The page itself stays with YouTube; elsewhere leads only a tap, and then to the browser. What a page holds in frames, as
 * every game does, is its own affair as long as it is a web page. Riff is signed in with the same cookies, so nobody signs out
 * or changes the account from here: that would sign Riff out as well.
 */
internal fun gameWay(url: String, whole: Boolean, tapped: Boolean): GameWay = when {
    !whole -> if (url.startsWith("https://") || url.startsWith("about:") || url.startsWith("blob:")) GameWay.Here else GameWay.Nowhere
    httpsAddressOn(url, YOUTUBE) != null -> if (changesAccount(url, tapped)) GameWay.Nowhere else GameWay.Here
    tapped && url.startsWith("https://") -> GameWay.Outside
    else -> GameWay.Nowhere }

/** YouTube's site may itself go past its sign-in while it opens, which a tap may not. */
private fun changesAccount(url: String, tapped: Boolean): Boolean = httpsAddressOn(url, YOUTUBE)?.pathSegments.orEmpty().firstOrNull()?.lowercase().let { it == "logout" || tapped && it == "signin" }
/** What Riff has a page of its own for, and a better one. */
private fun shownByRiff(url: String?): WatchLink? = watchLinkOf(url)?.takeIf { it !is WatchLink.Page }

private enum class GameState { Loading, There, Failed }

/** One of the games, over the whole screen. What Riff plays stops, since the game has a sound of its own. */
@Composable internal fun WatchGameScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) {
    val id = route.id; val context = LocalContext.current; val title = route.title.ifBlank { string(R.string.watch_place_games) }
    if (!isGameId(id)) { UnderTop(title, "watch_game_title", nav, padding, "watch_game") { item("none") { ContentEmpty(string(R.string.watch_game_failed), Modifier.padding(horizontal = WatchLook.edge)) } }; return }
    var turn by remember(id) { mutableIntStateOf(0) }; var state by remember(id, turn) { mutableStateOf(GameState.Loading) }
    LaunchedEffect(id) { if (model.playback.state.wantsPlayback) model.playback.pause() }
    LaunchedEffect(id, turn, state) { if (state == GameState.Loading) { delay(GAME_WAITS_MS); state = GameState.Failed } }
    LaunchedEffect(state, turn) { placeLog { "game $state turn=$turn" } }; val away = statusBarAway()
    fun outside() { if (!openAtYouTube(context, gameAddress(id))) model.notice(string(R.string.watch_places_on_youtube_none)) }
    Dialog(nav::back, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { KeepStatusBarAway(away)
        Column(Modifier.fillMaxSize().background(WatchLook.ground).systemBarsPadding().testTag("watch_game")) {
            WatchTop(title, "watch_game_title", nav::back) { WatchRound(WatchSigns.Again, string(R.string.watch_game_again), "watch_game_again") { turn++ }; WatchRound(WatchSigns.Open, string(R.string.watch_places_on_youtube), "watch_game_outside") { outside() } }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (state != GameState.Failed) key(id, turn) { GameView(id, { if (state != GameState.Failed) state = it }) { link -> nav.back(); WatchInbox.value = link } }
                if (state == GameState.Loading) Box(Modifier.fillMaxSize().background(WatchLook.ground).testTag("watch_game_waits")) { WatchWaiting(1) }
                if (state == GameState.Failed) Column(Modifier.align(Alignment.Center).fillMaxWidth().padding(WatchLook.inset).semantics { liveRegion = LiveRegionMode.Polite }.testTag("watch_game_failed"), Arrangement.spacedBy(WatchLook.edge), Alignment.CenterHorizontally) {
                    Text(string(R.string.watch_game_failed), color = White, style = WatchLook.name); Text(string(R.string.watch_game_failed_help), color = WatchLook.dim, style = WatchLook.body)
                    PillAction(WatchSigns.Again, string(R.string.try_again), "watch_game_retry", light = true) { turn++ }; PillAction(WatchSigns.Open, string(R.string.watch_places_on_youtube), "watch_game_open") { outside() } }
            }
        }
    }
}
private const val GAME_WAITS_MS = 30_000L

/** The window itself. It rests while Riff is away, and is taken apart when the game is left. [onLeave]: the page led on to a video or a channel, which Riff shows itself. */
@Composable private fun GameView(id: String, onState: (GameState) -> Unit, onLeave: (WatchLink) -> Unit) {
    val context = LocalContext.current; val lifecycle = LocalLifecycleOwner.current.lifecycle; val tells by rememberUpdatedState(onState); val leaves by rememberUpdatedState(onLeave)
    // A phone whose browser part is missing or is just being replaced cannot make one.
    val web = remember { runCatching { gameWindow(context, id, { tells(it) }) { leaves(it) } }.getOrNull() }
    if (web == null) { LaunchedEffect(Unit) { tells(GameState.Failed) }; return }
    DisposableEffect(web, lifecycle) {
        // Only this window: stopping all timers would stop those of the sign-in and of the player as well.
        val watcher = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) web.onPause() else if (event == Lifecycle.Event.ON_RESUME) web.onResume() }
        lifecycle.addObserver(watcher); onDispose { lifecycle.removeObserver(watcher) } }
    AndroidView({ web }, Modifier.fillMaxSize().testTag("watch_game_window"), onRelease = { it.stopLoading(); it.onPause(); it.loadUrl("about:blank"); it.destroy() })
}

@SuppressLint("SetJavaScriptEnabled")
private fun gameWindow(context: Context, id: String, onState: (GameState) -> Unit, onLeave: (WatchLink) -> Unit): WebView = WebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); setBackgroundColor(android.graphics.Color.BLACK); keepScreenOn = true
    settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.setGeolocationEnabled(false)
    // There is only this window: a page that asks for another one gets it here, and so past [gameWay].
    settings.setSupportMultipleWindows(false); settings.javaScriptCanOpenWindowsAutomatically = false
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
    webViewClient = object : StrictWebViewClient() { private var broke = false; private var left = false
        private fun leaves(link: WatchLink) { if (!left) { left = true; onLeave(link) } }
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean { val url = request.url.toString()
            return when (gameWay(url, request.isForMainFrame, request.hasGesture())) {
                GameWay.Here -> { val link = if (request.isForMainFrame && request.hasGesture()) shownByRiff(url) else null; if (link != null) leaves(link); link != null }
                GameWay.Outside -> { openWebPage(view.context, url); true }
                GameWay.Nowhere -> true } }
        // YouTube's site changes its pages without loading anew, and then this alone tells of it.
        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { shownByRiff(url)?.let { leaves(it) } }
        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { broke = false }
        override fun onPageFinished(view: WebView, url: String?) { if (!broke && url != "about:blank") onState(GameState.There) }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) { if (request.isForMainFrame) { placeLog { "game error=${error.errorCode}" }; broke = true; onState(GameState.Failed) } }
        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) { if (request.isForMainFrame && response.statusCode >= 400) { placeLog { "game status=${response.statusCode}" }; broke = true; onState(GameState.Failed) } }
        // Without an answer here Android would end Riff together with the game.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { placeLog { "game window gone crashed=${detail.didCrash()}" }; broke = true; onState(GameState.Failed); return true } }
    loadUrl(gameAddress(id))
}
