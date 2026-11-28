package com.musicglass.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import java.net.URI

internal sealed interface UpdatePipelineResult {
    /** Automatic updates are off, or no feed is configured: nothing was fetched. */
    data object Disabled : UpdatePipelineResult
    /** The signed metadata named nothing to install now (up to date, ineligible or rejected). */
    data class NotOffered(val check: UpdateCheckResult) : UpdatePipelineResult
    data class TransportFailed(val code: UpdateTransportError) : UpdatePipelineResult
    /** Size, hash, Authenticode and publisher all passed; only the helper may install it. */
    data class Ready(val installer: AuthenticatedInstaller) : UpdatePipelineResult
}

/**
 * Task 11.4 joined to the metadata client (night of 23 November 2026): collect the signed envelope, let
 * [DesktopUpdateClient] alone decide on it, stage exactly the signed installer, then check it with Windows'
 * Authenticode and the publisher pin. A file that fails any step is removed. Off unless [enabled] is set, which
 * nothing in the shipped app does: automatic updates stay disabled, and no live update host is configured.
 */
internal class DesktopUpdatePipeline(
    private val client: DesktopUpdateClient,
    private val collector: UpdateHttpCollector,
    private val downloader: BoundedArtifactDownloader,
    private val staging: VerifiedStagingStore,
    private val verify: (StagedArtifact) -> AuthenticatedInstaller,
    private val feed: URI? = null,
    private val enabled: Boolean = false,
) {
    suspend fun checkAndStage(progress: MutableStateFlow<DownloadProgress> = MutableStateFlow(DownloadProgress())): UpdatePipelineResult {
        val source = feed?.takeIf { enabled } ?: return UpdatePipelineResult.Disabled
        val envelope = try { collector.collect(source) } catch (error: UpdateTransportException) { return UpdatePipelineResult.TransportFailed(error.code) }
        val offer = when (val check = client.check(envelope.bytes)) {
            is UpdateCheckResult.Eligible -> check.offer
            UpdateCheckResult.Disabled -> return UpdatePipelineResult.Disabled
            else -> return UpdatePipelineResult.NotOffered(check)
        }
        val staged = try { downloader.stage(offer, progress) } catch (error: UpdateTransportException) { return UpdatePipelineResult.TransportFailed(error.code) }
        return verifyStagedOrClean(staging, staged, verify)
    }
}

/**
 * Pass E (23 November 2026): a staged installer that did not pass verification never stays in staging, however the
 * check failed. A refusal becomes [UpdatePipelineResult.TransportFailed]; any other failure is passed on unchanged.
 */
internal fun verifyStagedOrClean(staging: VerifiedStagingStore, staged: StagedArtifact,
    verify: (StagedArtifact) -> AuthenticatedInstaller): UpdatePipelineResult =
    try { UpdatePipelineResult.Ready(verify(staged)) }
    catch (error: UpdateTransportException) { staging.clean(); UpdatePipelineResult.TransportFailed(error.code) }
    catch (error: Throwable) { staging.clean(); throw error }
