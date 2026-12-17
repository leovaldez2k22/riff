package com.musicglass.personal

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.*
import java.io.ByteArrayInputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.selects.select
import kotlinx.serialization.json.*

/** Longest wait for WebView to answer one script. Well above what the phone takes, and below a song's 30 s lookup deadline. */
internal const val TOKEN_SCRIPT_DEADLINE_MS = 15_000L

/** Network-blocked runtime for the validated Google attestation interpreter; no native JavaScript bridge. */
internal class AndroidTokenRuntime(private val context: Context, private val scriptDeadlineMs: Long = TOKEN_SCRIPT_DEADLINE_MS) : AutoCloseable {
    private var web: WebView? = null
    private var loaded = false
    private val gone = CompletableDeferred<Unit>()
    /** False once Android has ended this WebView's renderer: the minter inside it went too, so a new runtime is needed. */
    val alive get() = !gone.isCompleted
    internal val viewForTest get() = web

    suspend fun evaluate(script: String): String = withContext(Dispatchers.Main.immediate) {
        require(script.length <= 12*1024*1024)
        ensurePage()
        eval(script)
    }
    /** The engine's own user agent: BotGuard fingerprints it, so it must be sent unchanged with the attestation. */
    suspend fun userAgent(): String = withContext(Dispatchers.Main.immediate) {
        ensurePage()
        val agent = web?.settings?.userAgentString.orEmpty()
        check(agent.isNotBlank()) { "Token WebView has no user agent" }
        agent
    }
    private suspend fun ensurePage() {
        check(alive) { RENDERER_GONE }
        if (web != null) return
        web = WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false; settings.allowContentAccess = false
            settings.blockNetworkLoads = true; settings.domStorageEnabled = false
            webViewClient = object : StrictWebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                    WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true
                override fun onPageFinished(v: WebView, url: String) { loaded = true }
                /**
                 * Android may end this off-screen renderer while the app sits idle. Unhandled, that kills the whole
                 * app process, playback included. Here it costs only a new attestation at the next lookup.
                 */
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (web === view) { web = null; loaded = false }
                    gone.complete(Unit)
                    view.destroy()
                    return true
                }
            }
            loadDataWithBaseURL("https://www.youtube.com/robots.txt", "<!doctype html><html><head></head><body></body></html>", "text/html", "UTF-8", null)
        }
        StartupDiagnostics.await(StartupDiagnostics.Stage.WebviewLoad, StartupDiagnostics.Kind.Token) {
            withTimeoutOrNull(10000) { while (!loaded) { check(alive) { RENDERER_GONE }; delay(25) } } ?: error("Token WebView load timed out")
        }
        eval(PAGE_BOUND_TOKEN_SCRIPT)
    }
    /** A renderer that has gone or stopped answering never calls back, so neither may be waited for without limit. */
    private suspend fun eval(script: String): String = StartupDiagnostics.await(StartupDiagnostics.Stage.Javascript, StartupDiagnostics.Kind.Token) {
        val answer = CompletableDeferred<String>()
        checkNotNull(web).evaluateJavascript(script) { raw ->
            answer.complete(runCatching { Json.parseToJsonElement(raw).jsonPrimitive.content }.getOrDefault(""))
        }
        withTimeoutOrNull(scriptDeadlineMs) {
            select<String> {
                answer.onAwait { it }
                gone.onAwait { error(RENDERER_GONE) }
            }
        } ?: error("Token script did not answer")
    }
    fun dispose() {
        Handler(Looper.getMainLooper()).post { web?.apply { stopLoading(); destroy() }; web = null; loaded = false }
    }
    override fun close() = dispose()

    private companion object { const val RENDERER_GONE = "Token renderer is gone" }
}

internal const val PAGE_BOUND_TOKEN_SCRIPT = """
var bgVmFunctions = null;
var poTokenMinter = null;
function loadBotGuard(challengeData) {
  var bgVm = window[challengeData.globalName];
  bgVmFunctions = null;
  if (!bgVm || !bgVm.a) throw new Error("BotGuard VM is unavailable");
  var vmLoad = bgVm.a(challengeData.program, function(asyncSnapshotFunction, shutdownFunction, passEventFunction, checkCameraFunction) {
    bgVmFunctions = { asyncSnapshotFunction: asyncSnapshotFunction, shutdownFunction: shutdownFunction,
      passEventFunction: passEventFunction, checkCameraFunction: checkCameraFunction };
  }, true, undefined, function() {}, [[], []], undefined, false,
    [function() {}, function() {}, function() {}, function() {}, function() {}]);
  return Promise.resolve(vmLoad).then(function() {
    return new Promise(function(resolve, reject) {
      var attempts = 0;
      var interval = setInterval(function() {
        if (bgVmFunctions && bgVmFunctions.asyncSnapshotFunction) { clearInterval(interval); resolve(bgVmFunctions); }
        else if (++attempts >= 10000) { clearInterval(interval); reject(new Error("Timed out waiting for BotGuard snapshot")); }
      }, 1);
    });
  });
}
function snapshot(vmFunctions, webPoSignalOutput) {
  return new Promise(function(resolve, reject) {
    try { vmFunctions.asyncSnapshotFunction(function(response) { resolve(response); },
      [undefined, undefined, webPoSignalOutput, undefined]); } catch (error) { reject(error); }
  });
}
function runBotGuard(challengeData) {
  var interpreter = challengeData.interpreterJavascript.privateDoNotAccessOrElseSafeScriptWrappedValue;
  if (!interpreter) throw new Error("BotGuard interpreter is unavailable");
  new Function(interpreter)();
  var webPoSignalOutput = [];
  return loadBotGuard({ globalName: challengeData.globalName, program: challengeData.program })
    .then(function(vmFunctions) { return snapshot(vmFunctions, webPoSignalOutput); })
    .then(function(response) { return { webPoSignalOutput: webPoSignalOutput, botguardResponse: response }; });
}
async function createPoTokenMinter(webPoSignalOutput, integrityToken) {
  var getMinter = webPoSignalOutput[0];
  if (typeof getMinter !== "function") throw new Error("BotGuard minter factory is unavailable");
  poTokenMinter = await getMinter(integrityToken);
  if (typeof poTokenMinter !== "function") throw new Error("BotGuard minter is unavailable");
}
async function obtainPoToken(identifier) {
  if (!poTokenMinter) throw new Error("BotGuard minter has not been initialized");
  var result = await poTokenMinter(identifier);
  if (!(result instanceof Uint8Array)) throw new Error("BotGuard returned an invalid token");
  return result;
}
"""
