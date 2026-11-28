package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.input.key.*

/** R4.21: the one confirmation dialog: a glass Card over a dark veil, Cancel left, the action right. */
internal enum class DialogStyle { Normal, Destructive }

@Composable
internal fun RiffGlassDialog(title: String, body: String, confirm: String,
    style: DialogStyle = DialogStyle.Normal, dismiss: String = "Cancel",
    onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    val confirmFirst = style == DialogStyle.Normal
    var confirmHasFocus by remember{mutableStateOf(false)}
    val mainFocus = remember { FocusRequester() }
    RiffGlassPopup(expanded = true, onDismissRequest = onDismiss, anchor = null, veil = true,
        width = RiffDialog.width, paneTitle = title, keyHandler = { event ->
            if (event.type != KeyEventType.KeyDown) false
            else when (event.key) {
                Key.Enter, Key.NumPadEnter -> {
                    if(style==DialogStyle.Destructive&&!confirmHasFocus)onDismiss()else onConfirm();true
                }
                Key.Escape -> { onDismiss(); true }
                else -> false
            }
        }) {
        Column(Modifier.fillMaxWidth().padding(RiffDialog.pad).focusRequester(focus).focusable(),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(title, style = RiffText.rowTitle.copy(fontSize = RiffDialog.titleSize), maxLines = 2)
            RiffText(body, style = RiffText.body.copy(fontSize = RiffDialog.bodySize), color = RiffColors.muted, maxLines = 6)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item,
                Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                RiffButton(dismiss, onDismiss, emphasis = ButtonEmphasis.Quiet,
                    modifier = if (!confirmFirst) Modifier.focusRequester(mainFocus) else Modifier)
                DialogMain(confirm, style, (if (confirmFirst) Modifier.focusRequester(mainFocus) else Modifier)
                    .onFocusChanged{confirmHasFocus=it.hasFocus}, onConfirm)
            }
        }
        LaunchedEffect(Unit) { withFrameNanos{}; mainFocus.requestFocus() }
    }
}

@Composable
private fun DialogMain(label: String, style: DialogStyle, modifier: Modifier, onClick: () -> Unit) {
    if (style == DialogStyle.Destructive) {
        Box(modifier.height(RiffDesktop.iconTarget).clip(androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card))
            .background(RiffDialog.destructive).riffClickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = RiffDesktop.buttonInset), contentAlignment = Alignment.Center) {
            RiffText(label, style = RiffText.body, color = RiffColors.white)
        }
    } else RiffButton(label, onClick, modifier = modifier, emphasis = ButtonEmphasis.Primary)
}
