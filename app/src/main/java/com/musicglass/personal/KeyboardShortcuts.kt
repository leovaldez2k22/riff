package com.musicglass.personal

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/** 5.6.5: what a hardware key does when nothing focused has used it. */
internal enum class ShellShortcut { PlayPause, Search, Next, Previous, Back }

/**
 * The shell's keys, read on key-down. They reach the shell only when the focused element did not use them: a text
 * field takes the characters it types (Space, "/") and Ctrl+arrows (word moves), a button or row takes Space and
 * Enter. Media keys are the media session's, so they are not here.
 */
internal fun shellShortcut(key: Key, ctrl: Boolean): ShellShortcut? = when {
    key == Key.Spacebar && !ctrl -> ShellShortcut.PlayPause
    (ctrl && key == Key.F) || (!ctrl && key == Key.Slash) -> ShellShortcut.Search
    ctrl && key == Key.DirectionRight -> ShellShortcut.Next
    ctrl && key == Key.DirectionLeft -> ShellShortcut.Previous
    key == Key.Escape -> ShellShortcut.Back
    else -> null
}

internal fun shellShortcut(event: KeyEvent): ShellShortcut? =
    if (event.type != KeyEventType.KeyDown) null else shellShortcut(event.key, event.isCtrlPressed)

/** 5.6.5: Delete removes the focused queue row; Alt+Up and Alt+Down move it, as the swipe and the drag do. */
internal fun queueKeyAction(key: Key, alt: Boolean): QueueRowAction? = when {
    key == Key.Delete -> QueueRowAction.Remove
    alt && key == Key.DirectionUp -> QueueRowAction.MoveUp
    alt && key == Key.DirectionDown -> QueueRowAction.MoveDown
    else -> null
}

internal fun queueKeyAction(event: KeyEvent): QueueRowAction? =
    if (event.type != KeyEventType.KeyDown) null else queueKeyAction(event.key, event.isAltPressed)
