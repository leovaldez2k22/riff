package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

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
