package com.musicglass.desktop

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.musicglass.data.foldSearchText

/** Feature 17: Ctrl+F means "find in the lyrics" while a page of lyrics is open, and Search everywhere else. */
@Stable internal class LyricsFindRequests {
    private var pages = 0
    var asked by mutableIntStateOf(0); private set
    fun shown() { pages++ }
    fun gone() { pages-- }
    /** True when a page of lyrics took the request. */
    fun ask(): Boolean { if (pages <= 0) return false; asked++; return true }
}
internal val LocalLyricsFind = staticCompositionLocalOf { LyricsFindRequests() }

/** The lines that hold [words], in what is sung or in the translation on show; accents and capitals do not matter. */
internal fun lyricMatches(lines: List<LyricLine>, words: String, language: String? = null): List<Int> {
    fun plain(text: String) = foldSearchText(text).lowercase()
    val wanted = plain(words).trim()
    if (wanted.isEmpty()) return emptyList()
    return lines.indices.filter { i ->
        val line = lines[i]
        !line.gap && listOfNotNull(line.text, line.backing?.text, language?.let { line.translations[it] }).any { wanted in plain(it) }
    }
}

/** What "Copy" takes: the chosen lines, or all of them. */
internal fun lyricsText(lines: List<LyricLine>, chosen: IntRange?): String =
    (if (chosen == null) lines else lines.slice(chosen)).mapNotNull(::lyricShareText).joinToString("\n")

@Composable
internal fun LyricsFindBox(text: String, onText: (String) -> Unit, at: Int, found: Int, onStep: (Int) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    EscapeLayer(onEscape = onClose)
    val focus = remember { FocusRequester() }
    val asked = LocalLyricsFind.current.asked
    LaunchedEffect(asked) { withFrameNanos {}; runCatching { focus.requestFocus() } }
    val shape = RoundedCornerShape(RiffRedesignPlayer.groupCorner)
    Row(modifier.width(RiffPlayerBar.lyricBubbleMaxWidth).height(RiffRedesignPlayer.groupHeight).riffGlass(RiffGlassRole.Field, shape)
        .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignPlayer.groupRimAlpha), shape)
        .padding(start = RiffSpace.block, end = RiffSpace.tight), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) RiffText("Find in the lyrics", style = RiffText.body, color = RiffColors.muted)
            BasicTextField(text, { onText(it.take(100)) }, singleLine = true, textStyle = RiffText.body.copy(color = RiffColors.white), cursorBrush = SolidColor(LocalAccent.current),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).riffTypingField().testTag("lyrics_find")
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                            Key.Enter, Key.NumPadEnter -> { onStep(if (event.isShiftPressed) -1 else 1); true }
                            Key.DirectionDown -> { onStep(1); true }
                            Key.DirectionUp -> { onStep(-1); true }
                            Key.Escape -> { onClose(); true }
                            else -> false
                        }
                    }.semantics { contentDescription = "Find in the lyrics" })
        }
        if (text.isNotBlank()) RiffText(if (found == 0) "None" else "${at + 1} of $found", style = RiffText.subtitle, color = RiffColors.muted)
        RiffIconButton(RiffIcons.Close, "Close find") { onClose() }
    }
}
