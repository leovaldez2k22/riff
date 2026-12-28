package com.musicglass.personal

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.metrolist.innertubex.sabr.SabrVideoStream
import com.metrolist.innertubex.sabr.SabrAudioStream
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrResponseDiagnostics
import com.metrolist.innertubex.sabr.SabrFailureKind
import com.metrolist.innertubex.sabr.SabrProtocolException
import io.ktor.client.HttpClient
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.collect

/** The UI and media service share a process; keep signed SABR details out of session bundles. */
internal object SabrPlaybackRegistry {
    private val pending = LinkedHashMap<String, SabrBootstrap>()

    @Synchronized fun register(bootstrap: SabrBootstrap): String {
        if (pending.size >= 4) pending.remove(pending.keys.first())
        return UUID.randomUUID().toString().also { pending[it] = bootstrap }
    }

    @Synchronized fun take(key: String): SabrBootstrap? = pending.remove(key)
}

internal val SABR_SCHEMES = setOf("sabr", "sabrvideo")

/** Routes ordinary HTTPS media to Media3 and SABR media to the segmented stream adapter. */
@OptIn(ExperimentalSabrApi::class)
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class ProviderMediaDataSource(
    private val http: DataSource,
    private val sabrHttp: HttpClient,
    private val findBootstrap: (String) -> SabrBootstrap?,
    private val onSabrResponse: (SabrResponseDiagnostics) -> Unit,
) : DataSource {
    private var active: DataSource? = null

    override fun open(dataSpec: DataSpec): Long {
        check(active == null) { "Data source is already open" }
        val source = if (dataSpec.uri.scheme in SABR_SCHEMES) {
            SabrAudioDataSource(sabrHttp, findBootstrap, onSabrResponse,dataSpec.uri.scheme=="sabrvideo")
        } else http
        active = source
        return try { source.open(dataSpec) }
        catch (error: Exception) { active = null; source.close(); throw error }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull(active) { "Data source is not open" }.read(buffer, offset, length)

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        active?.responseHeaders.orEmpty()

    override fun addTransferListener(transferListener: TransferListener) {
        http.addTransferListener(transferListener)
    }

    override fun close() {
        active?.close()
        active = null
    }
}

/** SABR failure without the library message (it can contain signed URLs), keeping the kind for recovery. */
internal open class SabrPlaybackFailure(message: String, val kind: SabrFailureKind?) : IOException(message)

/**
 * Presents ordered SABR audio chunks as a progressive byte stream for Media3. Every reader of one bootstrap key shares
 * one download ([SabrAcquisitions], 4.4): a reopen at 3 MB reads what already arrived instead of downloading and
 * discarding the first 3 MB again.
 */
@OptIn(ExperimentalSabrApi::class)
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private class SabrAudioDataSource(
    private val http: HttpClient,
    private val findBootstrap: (String) -> SabrBootstrap?,
    private val onResponse: (SabrResponseDiagnostics) -> Unit,
    private val video:Boolean=false,
) : DataSource {
    private var acquisition: SabrAcquisition? = null
    private var stream: SabrBootstrap? = null
    private var name = ""
    private var readOffset = 0L
    private var bytesRemaining = Long.MAX_VALUE
    @Volatile private var openedUri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        if (openedUri != null) throw IOException("SABR source is already open")
        val key = dataSpec.uri.host ?: throw IOException("SABR playback session expired")
        val bootstrap = findBootstrap(key) ?: throw IOException("SABR playback session expired")
        if (dataSpec.position < 0 || dataSpec.length < C.LENGTH_UNSET.toLong())
            throw IOException("Invalid SABR byte range")
        readOffset = dataSpec.position
        bytesRemaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) Long.MAX_VALUE else dataSpec.length
        openedUri = dataSpec.uri
        name = "${dataSpec.uri.scheme}:$key"; stream = bootstrap
        val near = SabrAcquisitions.near(name, readOffset)
        if (video && BuildConfig.DEBUG) android.util.Log.i("RiffPlayback", "sabrvideo_open joined=${near != null}")
        val startMs = if (near == null && readOffset > 0) SabrJumps.startMs(name, readOffset) else null
        if (startMs != null) SabrAcquisitions.closeIdleJumps(name)
        acquisition = near ?: download(bootstrap, readOffset.takeIf { startMs != null } ?: 0, startMs ?: 0)
        return C.LENGTH_UNSET.toLong()
    }

    /** Everything from the start, or for a jump everything from [startMs], where byte [from] is. */
    private fun download(bootstrap: SabrBootstrap, from: Long, startMs: Long) = SabrAcquisitions.attach(name, from) { emit ->
        // Fault injection stays with the download, so recovery tests still meet it once per acquisition.
        if (!video && SabrFaultInjection.consume())
            throw SabrProtocolException("Injected attestation failure", SabrFailureKind.ATTESTATION_REQUIRED)
        val chunks = SabrServers.stream(http, bootstrap.serverAbrStreamingUrl) { own ->
            if (video) SabrVideoStream(own, bootstrap, onResponse = onResponse, initialPlayerTimeMs = startMs).chunks()
            else SabrAudioStream(own, bootstrap, onResponse = onResponse, initialPlayerTimeMs = startMs).chunks()
        }
        var begun = from == 0L
        chunks.collect { chunk ->
            // A jump's reader has the stream's head already.
            if (from > 0 && chunk.isInitialization) return@collect
            if (!begun) { begin(chunk.startRange); begun = true }
            emit(chunk.data)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val source = acquisition
        if (openedUri == null || source == null) throw IOException("SABR source is not open")
        if (offset < 0 || length < 0 || offset > buffer.size - length)
            throw IndexOutOfBoundsException()
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val wanted = minOf(length.toLong(), bytesRemaining).toInt()
        val count = try { source.read(readOffset, buffer, offset, wanted) { openedUri != null } } catch (error: SabrPlaybackFailure) {
            val bootstrap = stream; if (!source.isMissedJump() || bootstrap == null) throw error
            source.detach(); source.close(); acquisition = null
            download(bootstrap, 0, 0).also { acquisition = it }.read(readOffset, buffer, offset, wanted) { openedUri != null }
        }
        if (count < 0) return C.RESULT_END_OF_INPUT
        readOffset += count
        bytesRemaining -= count
        return count
    }

    override fun getUri(): Uri? = openedUri

    override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()

    override fun addTransferListener(transferListener: TransferListener) = Unit

    override fun close() {
        openedUri = null
        acquisition?.detach()
        acquisition = null; stream = null
        readOffset = 0
        bytesRemaining = Long.MAX_VALUE
    }
}
