package com.musicglass.personal

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.net.http.HttpEngine
import android.os.Build
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresExtension
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpEngineDataSource
import androidx.media3.datasource.TransferListener
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import okhttp3.OkHttpClient

/**
 * Phase 5: HTTP/3 (QUIC) media streaming via Android's platform [HttpEngine] (Connectivity APEX Cronet),
 * with transparent fallback to [OkHttpStreamDataSource] when unavailable or disabled.
 *
 * Sits below [ProviderMediaDataSource], [ChunkedStreamDataSource], [StreamUrlDataSource], and [MusicDiskCache].
 * Stores only public QUIC/Alt-Svc host hints in `cacheDir/http-engine-quic` (`HTTP_CACHE_DISK_NO_HTTP`, 1 MiB) —
 * never signed URLs, cookies, or audio bytes.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object MediaHttpTransport {
    internal const val QUIC_CACHE_DIR = "http-engine-quic"
    internal const val QUIC_CACHE_BYTES = 1L * 1024L * 1024L
    internal const val TIMEOUT_MS = 8_000
    internal const val PRECONNECT_TIMEOUT_MS = 5_000

    /** One-flag fallback switch to [OkHttpStreamDataSource] if a device or test needs to disable HttpEngine. */
    @Volatile var httpEngineEnabled: Boolean = true

    private val lock = Any()
    private var engineAttempted = false
    @Volatile private var cachedEngine: Any? = null
    @Volatile private var transportLogged = false

    private val callbackExecutor: ExecutorService by lazy {
        Executors.newFixedThreadPool(2) { runnable ->
            Thread(runnable, "riff-http-engine").apply { isDaemon = true }
        }
    }

    /** True on Android 14+ (API 34+) or Android 12–13 (API 31–33) with Connectivity APEX S-extension >= 7. */
    fun isHttpEngineSupported(
        sdkInt: Int = Build.VERSION.SDK_INT,
        extS: () -> Int = { if (sdkInt >= Build.VERSION_CODES.R) SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) else 0 },
    ): Boolean = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE || (sdkInt >= Build.VERSION_CODES.S && extS() >= 7)

    /** Returns the process-owned platform [HttpEngine], or null when unsupported, disabled, or creation fails. */
    internal fun getOrCreateEngine(
        context: Context,
        supported: Boolean = isHttpEngineSupported(),
        create: (Context) -> Any = { ctx -> PlatformHttpEngine.create(ctx) },
    ): Any? {
        if (!httpEngineEnabled || !supported) return null
        cachedEngine?.let { return it }
        synchronized(lock) {
            if (engineAttempted) return cachedEngine
            engineAttempted = true
            cachedEngine = try { create(context.applicationContext) } catch (_: Throwable) { null }
            return cachedEngine
        }
    }

    /** Creates an [HttpDataSource] backed by platform [HttpEngine] when available, otherwise [OkHttpStreamDataSource]. */
    fun createDataSource(
        context: Context,
        fallbackClient: OkHttpClient,
        headers: Map<String, String>,
        events: PlaybackEventLog? = null,
    ): HttpDataSource {
        val engine = getOrCreateEngine(context)
        logTransportOnce(engine != null, events)
        if (engine != null && isHttpEngineSupported()) {
            try {
                val base = PlatformHttpEngine.createDataSource(engine, callbackExecutor, headers)
                return FirstByteHttpDataSource(base)
            } catch (_: Throwable) {
                // Fall back to OkHttp seamlessly if an OEM HttpEngine fails at source creation.
            }
        }
        return OkHttpStreamDataSource(fallbackClient, headers)
    }

    /** Returns a [DataSource.Factory] creating HTTP/3 [HttpEngine] sources with OkHttp fallback. */
    fun factory(
        context: Context,
        fallbackClient: OkHttpClient,
        headers: Map<String, String> = emptyMap(),
        events: PlaybackEventLog? = null,
    ): DataSource.Factory = DataSource.Factory { createDataSource(context, fallbackClient, headers, events) }

    /** Warms the active transport (HttpEngine QUIC/HTTP3 or OkHttp HTTP/2) via zero-body `/generate_204`. */
    fun preconnect(context: Context, host: String, fallbackClient: OkHttpClient) {
        val engine = getOrCreateEngine(context)
        if (engine != null && isHttpEngineSupported()) {
            val warmed = runCatching { PlatformHttpEngine.preconnect(engine, host) }.isSuccess
            if (warmed) return
        }
        MediaHostPrewarm.okHttpPreconnect(host, fallbackClient)
    }

    private fun logTransportOnce(http3: Boolean, events: PlaybackEventLog?) {
        if (events == null || transportLogged) return
        synchronized(lock) {
            if (transportLogged) return
            transportLogged = true
        }
        events.append("media_transport transport=${if (http3) "http3" else "okhttp"}")
    }

    internal fun resetForTests() = synchronized(lock) {
        httpEngineEnabled = true
        engineAttempted = false
        cachedEngine = null
        transportLogged = false
    }
}

/** Isolated API 34 / S-extension-7 helper so minSdk 31 lint and class loading never touch [HttpEngine] when unsupported. */
@SuppressLint("NewApi")
@RequiresExtension(extension = Build.VERSION_CODES.S, version = 7)
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private object PlatformHttpEngine {
    fun create(appContext: Context): HttpEngine {
        val quicDir = File(appContext.cacheDir, MediaHttpTransport.QUIC_CACHE_DIR)
        val builder = HttpEngine.Builder(appContext)
            .setEnableQuic(true)
            .setEnableHttp2(true)
            .setEnableBrotli(false)
            .addQuicHint("googlevideo.com", 443, 443)
        if (quicDir.exists() || quicDir.mkdirs()) {
            builder.setStoragePath(quicDir.absolutePath)
            builder.setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISK_NO_HTTP, MediaHttpTransport.QUIC_CACHE_BYTES)
        } else {
            builder.setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_IN_MEMORY, MediaHttpTransport.QUIC_CACHE_BYTES)
        }
        return builder.build()
    }

    fun createDataSource(engine: Any, executor: Executor, headers: Map<String, String>): HttpDataSource {
        val factory = HttpEngineDataSource.Factory(engine as HttpEngine, executor)
            .setConnectionTimeoutMs(MediaHttpTransport.TIMEOUT_MS)
            .setReadTimeoutMs(MediaHttpTransport.TIMEOUT_MS)
            .setKeepPostFor302Redirects(false)
            .setHandleSetCookieRequests(false)
            .setResetTimeoutOnRedirects(true)
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            System.getProperty("http.agent")?.let { factory.setUserAgent(it) }
        }
        if (headers.isNotEmpty()) factory.setDefaultRequestProperties(headers)
        return factory.createDataSource()
    }

    fun preconnect(engine: Any, host: String) {
        val connection = (engine as HttpEngine).openConnection(URL("https://$host/generate_204")) as HttpURLConnection
        try {
            connection.connectTimeout = MediaHttpTransport.PRECONNECT_TIMEOUT_MS
            connection.readTimeout = MediaHttpTransport.PRECONNECT_TIMEOUT_MS
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.responseCode
            runCatching { connection.inputStream?.close() }
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Thin [HttpDataSource] wrapper recording [StartupDiagnostics.Stage.FirstByte] on the first non-zero [read]
 * of each opened request while delegating all HTTP/range/error behavior untouched.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class FirstByteHttpDataSource(
    private val delegate: HttpDataSource,
    private val onFirstByte: () -> Unit = { StartupDiagnostics.point(StartupDiagnostics.Stage.FirstByte, StartupDiagnostics.Kind.Media) },
) : HttpDataSource {
    private var firstByte = false

    override fun addTransferListener(transferListener: TransferListener) = delegate.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        firstByte = false
        return delegate.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val count = delegate.read(buffer, offset, length)
        if (!firstByte && count > 0) {
            firstByte = true
            onFirstByte()
        }
        return count
    }

    override fun getUri(): Uri? = delegate.uri
    override fun getResponseCode(): Int = delegate.responseCode
    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders
    override fun setRequestProperty(name: String, value: String) = delegate.setRequestProperty(name, value)
    override fun clearRequestProperty(name: String) = delegate.clearRequestProperty(name)
    override fun clearAllRequestProperties() = delegate.clearAllRequestProperties()
    override fun close() = delegate.close()
}
