package com.musicglass.personal

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.accessibility.AccessibilityManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The address the story's page lives at. ".invalid" can never exist on the internet (RFC 2606). */
internal const val TOYBOX_ORIGIN = "https://toybox.riff.invalid/"
/** How long the page may take to draw its first scene before the story in words is shown instead. */
private const val TOYBOX_START_MS = 20_000L

/** The only files the page may ask for, and what they are. Anything else, from anywhere, gets an empty answer. */
internal val TOYBOX_FILES: Map<String, String> = (listOf("base", "cat", "copy", "engine", "hand", "kit", "letters", "looks", "loop", "objects", "plain", "quirks", "shapes", "sound", "story", "ui", "year")
    .associate { "$it.js" to "text/javascript" } + mapOf("index.html" to "text/html", "plain.html" to "text/html", "style.css" to "text/css", "plain.css" to "text/css") +
    listOf("anybody", "caprasimo", "shrikhand", "unbounded").associate { "$it.woff2" to "font/woff2" })

/** The file [url] names on the app's own address, or null: no query, no folder, no other host. */
internal fun toyboxFile(url: String): String? = url.takeIf { it.startsWith(TOYBOX_ORIGIN) }?.removePrefix(TOYBOX_ORIGIN)
    ?.takeIf { it in TOYBOX_FILES || it == "facts.js" || it == "inter.ttf" }

/**
 * Toybox, the year-end story. The page in assets/toybox draws it; this is the window round it: a web view that can load
 * nothing but those files, keeps nothing, and can say only seven words back. It is an activity of its own so that Riff's
 * pages and glass are not drawn underneath while the phone's graphics are busy here.
 */
class ToyboxActivity : ComponentActivity() {
    private var web: WebView? = null
    private var facts: String? = null
    /** The story's pictures, by the page's name for each (ToyboxCovers.kt). */
    private var covers: Map<String, ByteArray> = emptyMap()
    private var loading = true
    private var plain = false
    private var room = "studio"; private var total = 0
    private val year by lazy { intent.getIntExtra(YEAR, 0) }
    private val memory by lazy { ToyboxMemory(this) }
    private var starting: Job? = null
    private var sharing = false
    private var lastHaptic = 0L
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var focus: AudioFocusRequest? = null
    private var soundtrack: ToyboxSoundtrackController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        window.setBackgroundDrawableResource(android.R.color.black)
        // The story's own bars are where the clock is; a swipe from the top brings the clock back for a moment.
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
        if (year !in 2000..2200) { finish(); return }
        plain = wordsOnly(this)
        showLoading()
        val loader = factsLoaderForTest
        lifecycleScope.launch {
            val loaded = if (loader != null) {
                suspendCatching { loader(this@ToyboxActivity, year) }.getOrNull()
            } else {
                val container = AppContainer.get(this@ToyboxActivity)
                withContext(container.runtime.dispatchers.io) {
                    suspendCatching {
                        container.stateReady.await()
                        container.toybox.facts(encoreScopes(container.provider.storageScopeKey()), year, container.runtime.clocks.wallTimeMillis(),
                            container.provider.accountProfile?.name.orEmpty(), sound = !audio.isMusicActive)
                    }.getOrNull()
                }
            }
            if (loaded == null) { loading = false; finish(); return@launch }
            val (coverUrls, bare) = loaded.takeToyCoverUrls()
            val fetch = coverFetchForTest ?: { url: String -> fetchToyCover(this@ToyboxActivity, url) }
            covers = if (coverUrls.isEmpty()) emptyMap() else withContext(kotlinx.coroutines.Dispatchers.IO) { loadToyCovers(coverUrls, fetch = fetch) }
                .mapKeys { toyCoverFile(it.key) }
            val block = bare.withToyCovers(covers.keys.mapNotNull(::toyCoverSlot).toSet())
            room = block.toyText("room"); total = block.toyText("total").toIntOrNull() ?: 0
            if (loader == null) {
                val trackKeys = (block["trackIds"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull {
                    (it as? kotlinx.serialization.json.JsonPrimitive)?.content
                }.orEmpty()
                val categorySongs = assignCategorySongs(TOYBOX_CATEGORIES, trackKeys)
                if (categorySongs.isNotEmpty()) {
                    val container = AppContainer.get(this@ToyboxActivity)
                    val seed = (block["seed"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: 0
                    soundtrack = ToyboxSoundtrackController(
                        scope = lifecycleScope,
                        io = container.runtime.dispatchers.io,
                        songKeys = trackKeys,
                        resolveAudio = { id -> container.provider.resolve(id, live = false, video = false) },
                        engine = ExoToyboxAudioEngine(this@ToyboxActivity),
                        onExternalSound = { active ->
                            if (!plain) web?.evaluateJavascript("if(typeof setExternalSound=='function')setExternalSound(${if (active) "true" else "false"})", null)
                        },
                        seed = seed,
                        peakCue = { id, _ -> toyboxCueMs(this@ToyboxActivity, id) },
                    )
                }
            }
            facts = toyboxScript(block)
            loading = false
            open()
        }
    }

    private fun showLoading() {
        loading = true
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            addView(android.widget.ProgressBar(this@ToyboxActivity).apply { isIndeterminate = true })
            addView(android.widget.TextView(this@ToyboxActivity).apply {
                text = string(R.string.encore_loading)
                setTextColor(Color.WHITE)
                gravity = android.view.Gravity.CENTER
                setPadding(0, 24, 0, 0)
            })
        }
        setContentView(box)
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun open() {
        close()
        val view = runCatching { WebView(this) }.getOrNull() ?: run { finish(); return }
        web = view
        view.setBackgroundColor(Color.BLACK)
        view.isVerticalScrollBarEnabled = plain; view.isHapticFeedbackEnabled = false; view.overScrollMode = android.view.View.OVER_SCROLL_NEVER
        view.setOnLongClickListener { true }
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false; allowFileAccess = false; allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false; setSupportMultipleWindows(false); setGeolocationEnabled(false)
            blockNetworkLoads = true; cacheMode = WebSettings.LOAD_NO_CACHE; textZoom = 100
            // The sound starts from the Play button; the page's own loop needs no second tap when it changes.
            mediaPlaybackRequiresUserGesture = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.webViewClient = client
        // The page's own messages in the log of a debug build only: a shader that does not compile says so nowhere else.
        if (BuildConfig.DEBUG) view.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean { android.util.Log.i("Toybox", "${m.messageLevel()} ${m.sourceId().substringAfterLast('/')}:${m.lineNumber()} ${m.message().take(600)}"); return true }
        }
        view.addJavascriptInterface(Ears(), "RiffToybox")
        setContentView(view)
        view.loadUrl(TOYBOX_ORIGIN + if (plain) "plain.html" else "index.html")
        starting?.cancel()
        starting = lifecycleScope.launch { delay(TOYBOX_START_MS); failed() }
    }

    /** No WebGL, a web view too old, or its process gone: the story in words; and if that fails too, back to Riff. */
    private fun failed() { starting?.cancel(); soundtrack?.onSoundEnabled(false); if (plain) finish() else { plain = true; quiet(); open() } }

    @SuppressLint("ResourceType") // A font file is read like any raw one.
    private val client = object : StrictWebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val url = request.url.toString()
            val picture = url.takeIf { it.startsWith(TOYBOX_ORIGIN) }?.removePrefix(TOYBOX_ORIGIN)?.let(covers::get)
            if (picture != null) return WebResourceResponse("image/jpeg", null, ByteArrayInputStream(picture))
            val name = toyboxFile(url)
            val body: InputStream? = try {
                when (name) {
                    null -> null
                    "facts.js" -> facts?.byteInputStream()
                    "inter.ttf" -> resources.openRawResource(R.font.inter_variable)
                    else -> assets.open("toybox/$name")
                }
            } catch (_: IOException) { null }
            if (body == null) return WebResourceResponse("text/plain", "UTF-8", 404, "Not here", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            return WebResourceResponse(TOYBOX_FILES[name] ?: if (name == "facts.js") "text/javascript" else "font/ttf", "UTF-8", body)
        }
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { if (view === web) failed() else view.destroy(); return true }
    }

    /** What the page can say. Called on a web view thread; every word is checked here and nothing is answered. */
    private inner class Ears {
        @JavascriptInterface fun say(what: String?, more: String?) {
            val word = what ?: return
            if (word.length > 10) return
            runOnUiThread { if (!isFinishing) heard(word, more.orEmpty()) }
        }
    }

    private fun heard(word: String, more: String) {
        if (BuildConfig.DEBUG) android.util.Log.i("Toybox", "said $word")
        when (word) {
            "ready" -> starting?.cancel()
            "fail" -> failed()
            "done" -> finish()
            "seen" -> toyboxSeen(more)?.let { (scenes, kinds) -> memory.seen(year, scenes, kinds, room, total) }
            "haptic" -> android.os.SystemClock.uptimeMillis().let { if (it - lastHaptic > 60) { lastHaptic = it; uiHaptic(HapticCue.Selection) } }
            "sound" -> if (more == "on") { takeSound(); soundtrack?.onSoundEnabled(true) } else { soundtrack?.onSoundEnabled(false); quiet() }
            "scenes" -> soundtrack?.onSceneList(more.split(','))
            "scene" -> soundtrack?.onScene(more)
            "pause" -> soundtrack?.onHoldPaused(more == "1")
            "share" -> { soundtrack?.onShareStarted(); share() }
            "shareDone" -> soundtrack?.onShareFinished()
        }
    }


    /** With its sound on, the story pauses the music for as long as it plays; Riff's player takes over again afterwards. */
    private fun takeSound() {
        if (focus != null) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener({ change -> if (change < 0) mute() }, Handler(Looper.getMainLooper())).build()
        if (audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focus = request else mute()
    }
    private fun quiet() { focus?.let(audio::abandonAudioFocusRequest); focus = null }
    private fun mute() { soundtrack?.onSoundEnabled(false); if (!plain) web?.evaluateJavascript("if(typeof sound=='function'&&on)sound(false)", null); quiet() }

    /** The page has put its buttons away and drawn: what is on the screen is the picture. Nothing leaves the phone but through Android's own share sheet. */
    private fun share() {
        val view = web ?: return
        if (sharing || view.width <= 0 || view.height <= 0) return
        sharing = true
        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val spot = IntArray(2).also(view::getLocationInWindow)
        fun done() { sharing = false; web?.evaluateJavascript("shotDone()", null) }
        runCatching {
            PixelCopy.request(window, android.graphics.Rect(spot[0], spot[1], spot[0] + view.width, spot[1] + view.height), shot, { result ->
                done()
                if (result == PixelCopy.SUCCESS) lifecycleScope.launch {
                    val intent = withContext(AppContainer.get(this@ToyboxActivity).runtime.dispatchers.io) { runCatching { lyricCardShareIntent(this@ToyboxActivity, encoreCard(shot)) }.getOrNull() }
                    val sent = intent != null && runCatching { startActivity(Intent.createChooser(intent, string(R.string.encore_share_title)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.isSuccess
                    if (!sent) uiHaptic(HapticCue.Reject)
                } else uiHaptic(HapticCue.Reject)
            }, Handler(Looper.getMainLooper()))
        }.onFailure { done() }
    }

    override fun onStart() { super.onStart(); web?.onResume() }
    override fun onStop() { mute(); web?.onPause(); super.onStop() }
    override fun onDestroy() { starting?.cancel(); soundtrack?.release(); soundtrack = null; quiet(); close(); super.onDestroy() }
    private fun close() { web?.let { it.removeJavascriptInterface("RiffToybox"); (it.parent as? android.view.ViewGroup)?.removeView(it); it.stopLoading(); it.destroy() }; web = null }

    internal val webForTest get() = web
    internal val plainForTest get() = plain
    internal val loadingForTest get() = loading
    internal val factsScriptForTest get() = facts

    companion object {
        private const val YEAR = "year"
        /** Test hook: injects a slow or scripted year-facts loader without touching SQLite or sample data. */
        internal var factsLoaderForTest: (suspend (Context, Int) -> kotlinx.serialization.json.JsonObject?)? = null
        /** Tests: how the story fetches a picture, in place of the image loader. */
        internal var coverFetchForTest: (suspend (String) -> ByteArray?)? = null
        fun open(context: Context, year: Int) = context.startActivity(intent(context, year))
        fun intent(context: Context, year: Int): Intent = Intent(context, ToyboxActivity::class.java).putExtra(YEAR, year)

        /** Reduced motion (Riff's own setting or the phone's) and TalkBack get the story in words. */
        internal fun wordsOnly(context: Context): Boolean {
            val still = android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            val touch = context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
            return still || touch || AccessibilitySettings(context).reduceMotion
        }
    }
}
