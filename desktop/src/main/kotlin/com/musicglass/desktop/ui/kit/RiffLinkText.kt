package com.musicglass.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration

/**
 * Words that open something: an artist or album name inside a row that does something else (24 December 2026, problem 21).
 * Underlined while pointed at. Without [onClick] it is plain text, and a click goes to the row behind it.
 */
@Composable
internal fun RiffLinkText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, opens: String = text, tracked: Boolean = true,
    maxLines: Int = 1, onClick: (() -> Unit)?) {
    if (onClick == null) {
        RiffText(text, modifier = modifier, style = style, color = color, maxLines = maxLines, tracked = tracked)
        return
    }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    RiffText(text, style = if (hovered) style.copy(textDecoration = TextDecoration.Underline) else style, color = color, maxLines = maxLines, tracked = tracked,
        modifier = modifier.hoverable(source).pointerHoverIcon(PointerIcon.Hand).riffFocusRing()
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClickLabel = opens, onClick = onClick)
            .semantics { contentDescription = opens })
}
