package com.musicglass.desktop

import androidx.compose.runtime.*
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

@Composable internal fun WhatsNew() {
    val notes=remember{desktopReleaseNotes()}
    Column(Modifier.fillMaxWidth().testTag("whats_new"),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        notes.forEach{release->
            RiffSectionCard("What’s new in ${release.version}",tint=RiffSettingsHome.about) {
                release.lines.forEach{RiffText("·  $it",maxLines=4)}
            }
        }
    }
}
