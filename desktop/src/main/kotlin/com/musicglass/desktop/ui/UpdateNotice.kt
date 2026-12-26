package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/*
 * Android's UpdateNotice.kt and UpdatePrompt.kt. Owner, 26 December 2026: on, as on the phone. [WindowsUpdateChecker]
 * reads GitHub's release list once a day and Home shows what it found; nothing here reads the network. Different from
 * Android: Riff does not install the update itself, so the pop-up opens the release page. The signed offers of
 * DesktopUpdateClient (Task 11.5) remain unused until Task 11.9 proves the install helper.
 */

/** What the notice and About's manual check say about an offer. */
internal sealed interface DesktopUpdateNotice {
    data class Newer(val version: String, val notes: String, val page: String = "") : DesktopUpdateNotice
    data object Current : DesktopUpdateNotice
    data object LocalBuild : DesktopUpdateNotice
    data object Disabled : DesktopUpdateNotice
    data object Unavailable : DesktopUpdateNotice
}

internal object UpdateNoticePolicy {
    /** Owner, 26 December 2026: Riff looks for new versions unless this is switched off in Settings, About. */
    const val ENABLED_BY_DEFAULT = true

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
 * still. [offer] is the newer version the check found, or null. [preview] lets the gallery and tests show the prompt on a local build without reading anything.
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
 * Where the pop-up may open: Home, as on the phone, and the page Riff opened on (it comes back to the last page used, so
 * waiting for Home could miss a whole visit). Once another page has been opened, it waits for Home or the next start.
 */
internal class UpdatePromptPages {
    private var first: WorkspaceRoute? = null
    private var left = false
    fun mayShowOn(route: WorkspaceRoute): Boolean {
        if (first == null) first = route else if (route != first) left = true
        return route == WorkspaceRoute.Home || !left
    }
}

/** How long Home must be in front and uncovered first, so the pop-up never races another dialog at start (as Android). */
internal const val UPDATE_PROMPT_SETTLE_MS = 900L

/**
 * What the user answered, kept for the installation as on the phone: **Skip this version** holds until a newer version,
 * and a pop-up that was shown or answered with **Later** waits for the next day.
 */
internal class UpdatePromptStore(
    private val directory: File,
    private val today: () -> Long = { java.time.LocalDate.now().toEpochDay() },
) {
    private val skippedFile = File(directory, "update-skipped-version")
    private val seenFile = File(directory, "update-seen-version")

    fun skippedVersion(): String? = runCatching {
        if (!skippedFile.isFile) null else UpdateVersion.parse(skippedFile.readText().trim())?.toString()
    }.getOrNull()

    /** The version already shown today. A clock that was set back asks again rather than going silent. */
    fun seenToday(): String? = runCatching {
        if (!seenFile.isFile) return null
        val (version, day) = seenFile.readText().trim().split(' ', limit = 2)
        UpdateVersion.parse(version)?.toString()?.takeIf { day.toLong() == today() }
    }.getOrNull()

    // Best effort: a folder that cannot be written must not stop the pop-up from closing.
    fun skip(version: String) { UpdateVersion.parse(version)?.let { runCatching { saveUpdateFile(skippedFile, it.toString()) } } }
    fun seen(version: String) { UpdateVersion.parse(version)?.let { runCatching { saveUpdateFile(seenFile, "$it ${today()}") } } }
}

/**
 * The Home pop-up, ported from the phone's `UpdatePrompt`: the new version, the installed one, and **Download**,
 * **Later** and **Skip this version**. It performs no check of its own; [UpdatePromptHost] owns the rule.
 */
@Composable
internal fun UpdatePrompt(
    notice: DesktopUpdateNotice.Newer,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    installed: String? = null,
    expanded: Boolean = true,
) {
    val heading = UpdateNoticePolicy.text(notice)!!
    RiffGlassPopup(expanded = expanded, onDismissRequest = onLater, anchor = null, placement = PopupPlacement.Centre,
        width = RiffDialog.width, veil = true, paneTitle = heading) {
        Column(modifier.fillMaxWidth().padding(RiffDialog.pad).testTag("update_prompt")
            .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(heading, style = RiffText.rowTitle.copy(fontSize = RiffDialog.titleSize), maxLines = 2)
            RiffText(listOfNotNull(installed?.let { "You have $it." },
                "Download opens the release page in your browser. Run the installer from there; your library and settings stay.").joinToString(" "),
                style = RiffText.body.copy(fontSize = RiffDialog.bodySize), color = RiffColors.muted, maxLines = 5)
            if (notice.notes.isNotBlank()) RiffText(notice.notes, style = RiffText.body.copy(fontSize = RiffDialog.bodySize),
                color = RiffColors.muted, maxLines = 6)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                RiffButton("Skip this version", onSkip, emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("update_prompt_skip"))
                RiffButton("Later", onLater, emphasis = ButtonEmphasis.Quiet,
                    modifier = Modifier.testTag("update_prompt_later"))
                RiffButton("Download", onUpdate, emphasis = ButtonEmphasis.Primary,
                    modifier = Modifier.testTag("update_prompt_update"))
            }
        }
    }
}

/**
 * Opens [UpdatePrompt] once Home has been in front with nothing over it for [settleMs]. It is counted as shown when it
 * opens, so it comes back the next day at the earliest, however it was closed.
 */
@Composable
internal fun UpdatePromptHost(
    notice: DesktopUpdateNotice.Newer?,
    homeInFront: Boolean,
    obstruction: HomeObstruction,
    store: UpdatePromptStore,
    onUpdate: (DesktopUpdateNotice.Newer) -> Unit,
    installed: String? = null,
    enabled: Boolean = UpdateNoticePolicy.ENABLED_BY_DEFAULT,
    settleMs: Long = UPDATE_PROMPT_SETTLE_MS,
) {
    // The version shown stays composed after an answer, so the prompt folds away instead of vanishing.
    var shown by remember { mutableStateOf<DesktopUpdateNotice.Newer?>(null) }
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clear = homeInFront && obstruction == HomeObstruction.None
    LaunchedEffect(clear, notice, enabled) {
        if (open || !clear || notice == null || !enabled) return@LaunchedEffect
        delay(settleMs) // motion: loop, letting another dialog at start go first, not an animation
        val (skipped, seen) = withContext(Dispatchers.IO) { store.skippedVersion() to store.seenToday() }
        if (!shouldShowUpdatePrompt(notice, enabled, homeInFront = homeInFront, obstruction = obstruction,
                skippedVersion = skipped, deferredVersion = seen)) return@LaunchedEffect
        shown = notice
        open = true
        scope.launch(Dispatchers.IO) { store.seen(notice.version) }
    }
    shown?.let { release ->
        UpdatePrompt(release, onUpdate = { open = false; onUpdate(release) }, onLater = { open = false },
            onSkip = { open = false; scope.launch(Dispatchers.IO) { store.skip(release.version) } },
            installed = installed, expanded = open && enabled)
    }
}
