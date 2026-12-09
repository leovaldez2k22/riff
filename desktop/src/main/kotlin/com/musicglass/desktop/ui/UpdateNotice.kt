package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/*
 * Android's UpdateNotice.kt, adapted for Task 11.5. Android reads GitHub's release list once a day; desktop's offers
 * are signed metadata that DesktopUpdateClient has already verified (Ed25519, freshness, scope), so nothing here reads
 * the network. Kept from Android: the setting, one notice per version, no notice for a local or modified build, and the
 * wording. Different: the setting is off by default and stays off until Task 11.9 (owner), and Install appears only
 * when the helper can actually install, which no build can yet.
 */

/** What the notice and About's manual check say about an offer. */
internal sealed interface DesktopUpdateNotice {
    data class Newer(val version: String, val notes: String) : DesktopUpdateNotice
    data object Current : DesktopUpdateNotice
    data object LocalBuild : DesktopUpdateNotice
    data object Disabled : DesktopUpdateNotice
    data object Unavailable : DesktopUpdateNotice
}

internal object UpdateNoticePolicy {
    /** Task 11.5 and owner: updating is off until Task 11.9 packages and proves the helper on a clean VM. */
    const val ENABLED_BY_DEFAULT = false

    fun notice(result: UpdateCheckResult, enabled: Boolean, releaseBuild: Boolean): DesktopUpdateNotice = when {
        !enabled -> DesktopUpdateNotice.Disabled
        result is UpdateCheckResult.Eligible -> DesktopUpdateNotice.Newer(result.offer.manifest.version.toString(), result.offer.manifest.releaseNotes)
        !releaseBuild -> DesktopUpdateNotice.LocalBuild
        result is UpdateCheckResult.UpToDate -> DesktopUpdateNotice.Current
        else -> DesktopUpdateNotice.Unavailable
    }

    /** The automatic notice: only a newer version, only once per version, never for a local build. */
    fun pending(notice: DesktopUpdateNotice, releaseBuild: Boolean, noticed: String?): DesktopUpdateNotice.Newer? =
        (notice as? DesktopUpdateNotice.Newer)?.takeIf { releaseBuild && it.version != noticed }

    /** Android's wording for a manual check. Null when the check sent nothing (off). */
    fun text(notice: DesktopUpdateNotice): String? = when (notice) {
        is DesktopUpdateNotice.Newer -> "Riff ${notice.version} is available"
        DesktopUpdateNotice.Current -> "Riff is up to date."
        DesktopUpdateNotice.LocalBuild -> "This is a local build, so it is never called current."
        DesktopUpdateNotice.Unavailable -> "Couldn't check for updates. Try again later."
        DesktopUpdateNotice.Disabled -> null
    }
}

/** The one-time notice for a newer version. [onInstall] is null until the helper ships, so no Install button shows. */
@Composable internal fun UpdateNoticeCard(notice: DesktopUpdateNotice.Newer, onDismiss: () -> Unit, onInstall: (() -> Unit)?, modifier: Modifier = Modifier) {
    RiffSectionCard(UpdateNoticePolicy.text(notice)!!, modifier.testTag("update_notice").semantics { liveRegion = LiveRegionMode.Polite }) {
        if (notice.notes.isNotBlank()) RiffText(notice.notes, color = RiffColors.muted, maxLines = 6)
        Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            onInstall?.let { RiffButton("Install and restart", it) }
            RiffButton("Not now", onDismiss)
        }
    }
}

/**
 * 0.50.0 Phase 9.1 (T11.1): what sits over Home. The update prompt is a dialog of its own, so it waits until the page
 * is in front with nothing over it; anything else here defers it to the next unobstructed visit.
 */
internal enum class HomeObstruction { None, Dialog, Sheet, Menu, SignIn, Player, LaunchPrompt }

/**
 * T11.1 and owner gate G4=A: the one rule for the Home update prompt, pure so callers and tests hold every condition
 * still. [offer] is the verified offer the update client produced; with checks dormant it stays null unless a test or
 * preview supplies one. [preview] lets the gallery and tests show the prompt on a local build without reading anything.
 */
internal fun shouldShowUpdatePrompt(
    offer: DesktopUpdateNotice.Newer?,
    enabled: Boolean = UpdateNoticePolicy.ENABLED_BY_DEFAULT,
    preview: Boolean = false,
    releaseBuild: Boolean = true,
    homeInFront: Boolean = true,
    obstruction: HomeObstruction = HomeObstruction.None,
    skippedVersion: String? = null,
    deferredVersion: String? = null,
): Boolean = offer != null && (enabled || preview) && (releaseBuild || preview) && homeInFront &&
    obstruction == HomeObstruction.None && offer.version != skippedVersion && offer.version != deferredVersion

/**
 * T11.1: "Skip this version" belongs to the installation, so it survives a restart until a newer version arrives. One
 * atomic text file in the app's own directory, the same small-store shape as [DesktopLaunchPrompts].
 */
internal class UpdatePromptStore(private val directory: File) {
    private val skippedFile = File(directory, "update-skipped-version")

    fun skippedVersion(): String? = runCatching {
        if (!skippedFile.isFile) null else UpdateVersion.parse(skippedFile.readText().trim())?.toString()
    }.getOrNull()

    fun skip(version: String) {
        val parsed = UpdateVersion.parse(version) ?: return
        save(skippedFile, parsed.toString())
    }

    fun clear() {
        runCatching { Files.deleteIfExists(skippedFile.toPath()) }
    }

    private fun save(file: File, value: String) {
        Files.createDirectories(directory.toPath())
        val temporary = Files.createTempFile(directory.toPath(), "update-prompt-", ".tmp")
        try {
            Files.writeString(temporary, value)
            try {
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}

/** T11.1: "Later" is session-scoped; [store] keeps only "Skip this version" across restarts. */
internal class UpdatePromptSession(private val store: UpdatePromptStore? = null) {
    var deferredVersion by mutableStateOf<String?>(null)
        private set

    fun later(version: String) {
        deferredVersion = version
    }

    fun skip(version: String) {
        // The prompt must still close if the installation's folder is not writable; persistence is best effort.
        deferredVersion = version
        runCatching { store?.skip(version) }
    }

    fun shouldShow(
        offer: DesktopUpdateNotice.Newer?,
        enabled: Boolean = UpdateNoticePolicy.ENABLED_BY_DEFAULT,
        preview: Boolean = false,
        releaseBuild: Boolean = true,
        homeInFront: Boolean = true,
        obstruction: HomeObstruction = HomeObstruction.None,
    ): Boolean = shouldShowUpdatePrompt(offer, enabled, preview, releaseBuild, homeInFront, obstruction,
        store?.skippedVersion(), deferredVersion)
}

/**
 * T11.1 (G4=A): the frosted Home update prompt, ported from the phone's `UpdatePrompt`. It is the shared dialog glass
 * over the veil: the verified version, its notes and **Update**, **Later** and **Skip this version**. It performs no
 * check of its own and reads nothing; [UpdatePromptHost] owns the rule and both dismissals.
 */
@Composable
internal fun UpdatePrompt(
    notice: DesktopUpdateNotice.Newer,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
) {
    val heading = UpdateNoticePolicy.text(notice)!!
    RiffGlassPopup(expanded = expanded, onDismissRequest = onLater, anchor = null, placement = PopupPlacement.Centre,
        width = RiffDialog.width, veil = true, paneTitle = heading) {
        Column(modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("update_prompt")
            .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(heading, style = RiffText.rowTitle.copy(fontSize = RiffDialog.titleSize), maxLines = 2)
            RiffText("Update now to get the newest Riff.", style = RiffText.body.copy(fontSize = RiffDialog.bodySize),
                color = RiffColors.muted, maxLines = 2)
            if (notice.notes.isNotBlank()) RiffText(notice.notes, style = RiffText.body.copy(fontSize = RiffDialog.bodySize),
                color = RiffColors.muted, maxLines = 6)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                RiffButton("Skip this version", onSkip, emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("update_prompt_skip"))
                RiffButton("Later", onLater, emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("update_prompt_later"))
                RiffButton("Update", onUpdate, emphasis = ButtonEmphasis.Primary,
                    modifier = Modifier.testTag("update_prompt_update"))
            }
        }
    }
}

/**
 * T11.1: composes [UpdatePrompt] only while [shouldShowUpdatePrompt] holds. Home passes what is over the page; a
 * hoisted [session] remembers "Later" for the whole app run, and the [store] remembers "Skip this version".
 */
@Composable
internal fun UpdatePromptHost(
    notice: DesktopUpdateNotice.Newer?,
    homeInFront: Boolean,
    obstruction: HomeObstruction,
    store: UpdatePromptStore?,
    onUpdate: (DesktopUpdateNotice.Newer) -> Unit,
    releaseBuild: Boolean = true,
    enabled: Boolean = UpdateNoticePolicy.ENABLED_BY_DEFAULT,
    preview: Boolean = false,
    session: UpdatePromptSession? = null,
) {
    val remembered = remember(store) { UpdatePromptSession(store) }
    val active = session ?: remembered
    val skipped = remember(store) { store?.skippedVersion() }
    val show = shouldShowUpdatePrompt(notice, enabled, preview, releaseBuild, homeInFront, obstruction,
            skipped, active.deferredVersion)
    // The last notice shown stays composed after Later or Skip, so the prompt folds away instead of vanishing.
    var lastShown by remember { mutableStateOf<DesktopUpdateNotice.Newer?>(null) }
    if (show) lastShown = requireNotNull(notice)
    lastShown?.let { shown ->
        UpdatePrompt(shown, onUpdate = { onUpdate(shown) }, onLater = { active.later(shown.version) },
            onSkip = { active.skip(shown.version) }, expanded = show)
    }
}
