package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier

@Composable internal fun WhatsNew() {
    val changes=remember{checkNotNull(DesktopBuildIdentity::class.java.getResourceAsStream("/CHANGELOG.md")){"Bundled changelog missing"}.bufferedReader(Charsets.UTF_8).use{it.readText()}}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        changes.lines().filter{it.isNotBlank()}.forEach{line->RiffText(line.removePrefix("# ").removePrefix("## "),style=if(line.startsWith("#"))RiffText.sectionHeading else RiffText.body,maxLines=20)}
    }
}
