package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** One version's notes for listeners: its heading (the version) and its lines, newest version first. */
internal data class ReleaseNotes(val version:String,val lines:List<String>)

/**
 * The desktop's own notes for listeners, from `whats-new.md` ("# version" then one line per change). Overnight wireframe,
 * 22 November 2026: About used to show the phone's CHANGELOG.md, maintainers' notes and Android install details included.
 */
internal fun desktopReleaseNotes(text:String=checkNotNull(DesktopBuildIdentity::class.java.getResourceAsStream("/whats-new.md")){"Bundled release notes missing"}
    .bufferedReader(Charsets.UTF_8).use{it.readText()}):List<ReleaseNotes> {
    val notes=mutableListOf<ReleaseNotes>()
    text.lines().map{it.trim()}.filter{it.isNotEmpty()}.forEach{line->
        if(line.startsWith("# "))notes+=ReleaseNotes(line.removePrefix("# ").trim(),emptyList())
        else if(notes.isNotEmpty())notes[notes.lastIndex]=notes.last().let{it.copy(lines=it.lines+line)}
    }
    return notes
}

@Composable internal fun WhatsNew(notes: List<ReleaseNotes> = remember { desktopReleaseNotes() }) {
    Column(Modifier.fillMaxWidth().testTag("whats_new"),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        notes.forEach{release->
            RiffSectionCard("What’s new in ${release.version}",tint=RiffSettingsHome.about) {
                release.lines.forEach{RiffText("·  $it",maxLines=4)}
            }
        }
    }
}

/** Launch state belongs to the installation, independently of the signed-in account. */
internal class DesktopLaunchPrompts(private val directory: File) {
    private val versionFile = File(directory, "whats-new-version")
    private val linksFile = File(directory, "links-tip")

    fun takeReleaseCards(current: UpdateVersion?, notes: List<ReleaseNotes>): List<ReleaseNotes> {
        current ?: return emptyList()
        val previous = if (versionFile.isFile) UpdateVersion.parse(versionFile.readText().trim()) else null
        if (previous == current) return emptyList()
        save(versionFile, current.toString())
        if (previous == null || previous >= current) return emptyList()
        return notes.filter { release ->
            val version = UpdateVersion.parse(release.version)
            version != null && version > previous && version <= current && release.lines.isNotEmpty()
        }
    }

    fun takeLinksTip(): Boolean {
        if (linksFile.isFile) return false
        save(linksFile, "shown")
        return true
    }

    fun dismissLinksTip() = save(linksFile, "dismissed")

    private fun save(file: File, value: String) {
        Files.createDirectories(directory.toPath())
        val temporary = Files.createTempFile(directory.toPath(), "launch-prompt-", ".tmp")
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

@Composable
internal fun LaunchPromptPanel(notes: List<ReleaseNotes>, close: () -> Unit) {
    Column(
        Modifier.comesAndGoes(sheet = true).widthIn(max = RiffDesktop.dialogWidth).fillMaxWidth()
            .heightIn(max = RiffDesktop.dialogMaximumHeight)
            .background(RiffColors.ink, RoundedCornerShape(RiffDesktop.panelRadius))
            .padding(RiffSpace.screenEdge).testTag("launch_prompt"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.block)
    ) {
        if (notes.isEmpty()) {
            RiffText("Paste a YouTube Music link into Search", style = RiffText.sectionHeading, maxLines = 2)
            RiffText("Press Ctrl+K to open Search, then paste a song, album or playlist link.", color = RiffColors.muted, maxLines = 3)
        } else {
            RiffLazyColumn(Modifier.weight(1f, fill = false), wrapHeight = true) {
                item { WhatsNew(notes) }
            }
        }
        RiffButton("Dismiss", close, Modifier.align(Alignment.End).testTag("launch_prompt_dismiss"))
    }
}

/**
 * Whether a card may open by itself. Not under the start-up logo: the card is a popup, which nothing in the window covers,
 * so it stood on top of the logo (24 December 2026).
 */
internal fun launchPromptMayShow(windowSeen: Boolean, initialized: Boolean, mode: WindowMode, startupLogo: Boolean): Boolean =
    windowSeen && initialized && mode == WindowMode.Main && !startupLogo

@Composable
internal fun LaunchPrompt(notes: List<ReleaseNotes>, close: () -> Unit) {
    Popup(
        alignment = Alignment.Center,
        onDismissRequest = close,
        properties = PopupProperties(focusable = true)
    ) {
        LaunchPromptPanel(notes, close) // motion: its panel
    }
}
