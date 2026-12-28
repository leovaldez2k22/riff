package com.musicglass.personal

import android.content.SharedPreferences
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

/**
 * What the user answered to "Riff X is available" (item 2). The day is the phone's own date: Later means until
 * tomorrow, and a clock that is set back asks again rather than going silent.
 */
internal class UpdatePromptAnswers(private val prefs: SharedPreferences, installed: ReleaseVersion?, private val clocks: AppClocks) {
    init {
        val edit = prefs.edit()
        // The old snackbar's mark: it meant "shown for a few seconds once", which is not an answer.
        if (prefs.contains(OLD_NOTICED)) edit.remove(OLD_NOTICED)
        for (key in listOf(SEEN, SKIPPED)) {
            val version = ReleaseVersion.parseTag(prefs.getString(key, null)) ?: continue
            if (installed != null && version <= installed) { edit.remove(key); if (key == SEEN) edit.remove(SEEN_DAY) }
        }
        edit.apply()
    }

    private fun today() = Instant.ofEpochMilli(clocks.wallTimeMillis()).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    fun due(version: ReleaseVersion): Boolean = version.toString() != prefs.getString(SKIPPED, null) &&
        !(version.toString() == prefs.getString(SEEN, null) && prefs.getLong(SEEN_DAY, Long.MIN_VALUE) == today())

    fun seen(version: ReleaseVersion) = prefs.edit().putString(SEEN, version.toString()).putLong(SEEN_DAY, today()).apply()

    fun skip(version: ReleaseVersion) = prefs.edit().putString(SKIPPED, version.toString()).apply()

    companion object {
        private const val OLD_NOTICED = "noticed_version"
        private const val SEEN = "prompt_version"
        private const val SEEN_DAY = "prompt_day"
        private const val SKIPPED = "skipped_version"
    }
}

/** The questions a start may ask first. Android gives a new dialog the focus late on a slow start, so they are named here too. */
internal object StartQuestions {
    var whatsNewAsked by mutableStateOf(false)
    var whatsNewOpen by mutableStateOf(false)
    var restoreAsked by mutableStateOf(false)
    var restoreOpen by mutableStateOf(false)
    val answered get() = whatsNewAsked && restoreAsked && !whatsNewOpen && !restoreOpen
}

/** Whether something of the edition's stands over the whole app (the full Riff's intro and its choice of side): the questions a start asks wait for it. */
internal val LocalStartCovered = androidx.compose.runtime.compositionLocalOf { false }

/** How long Home must be in front and uncovered first, so the pop-up never races another dialog at start. */
internal const val UPDATE_PROMPT_SETTLE_MS = 900L

/**
 * "Riff X is available" as a pop-up over Home. [homeClear] is true while Home is showing with nothing of the shell's
 * over it; every dialog, menu and sheet is a window of its own, so the window's focus covers those.
 */
@Composable internal fun UpdatePromptHost(homeClear: Boolean, updates: UpdateChecker, installer: UpdateInstaller) {
    val context = LocalContext.current
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    val clear = homeClear && LocalWindowInfo.current.isWindowFocused && installer.state is InstallState.Idle
    LaunchedEffect(clear, updates.available, updates.enabled) {
        if (!clear || shown != null) return@LaunchedEffect
        delay(UPDATE_PROMPT_SETTLE_MS)
        shown = updates.promptDue()?.version?.toString()
    }
    val version = shown ?: return
    val release = updates.available?.takeIf { updates.enabled && it.version.toString() == version }
    if (release == null) { LaunchedEffect(version) { shown = null }; return }
    val target = updates.updateTarget?.takeIf { it.version == release.version }
    fun later() { updates.promptSeen(release); shown = null }
    FrostedAlertDialog(onDismissRequest = ::later,
        title = { Text(string(R.string.riff_version_is_available, version)) },
        text = {
            Column(Modifier.testTag("update_prompt"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                updates.installedVersion?.let { Text(string(R.string.update_prompt_installed, it.toString())) }
                target?.let { Text(string(R.string.update_prompt_size, Formatter.formatShortFileSize(context, it.asset.bytes))) }
                if (target != null && MeteredNetwork.metered) Text(string(R.string.update_install_metered))
            }
        },
        confirmButton = { TextButton(onClick = hapticClick {
            updates.promptSeen(release); shown = null
            // This is the answer to "Install X?" too, so the installer does not ask again.
            if (target != null) { installer.offer(target); installer.confirm() } else openWebPage(context, release.page, updates.pageHosts)
        }, modifier = Modifier.testTag("update_prompt_update")) {
            Text(string(if (target != null) R.string.update_action else R.string.view_release), color = Pink)
        } },
        dismissButton = {
            TextButton(onClick = hapticClick { updates.promptSkipped(release); shown = null }, modifier = Modifier.testTag("update_prompt_skip")) {
                Text(string(R.string.update_prompt_skip), color = White) }
            TextButton(onClick = hapticClick(::later), modifier = Modifier.testTag("update_prompt_later")) {
                Text(string(R.string.update_prompt_later), color = White) }
        })
    // Counted once it is drawn, not when it is decided.
    LaunchedEffect(version) { withFrameNanos { }; withFrameNanos { }; updates.promptSeen(release) }
}
