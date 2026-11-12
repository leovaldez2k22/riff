package com.musicglass.personal

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Roadmap 5.6.5: the shell's and the queue's keys. */
class KeyboardShortcutsTest {
    @Test fun theShellKeys() {
        assertEquals(ShellShortcut.PlayPause, shellShortcut(Key.Spacebar, ctrl = false))
        assertEquals(ShellShortcut.Search, shellShortcut(Key.F, ctrl = true))
        assertEquals(ShellShortcut.Search, shellShortcut(Key.Slash, ctrl = false))
        assertEquals(ShellShortcut.Next, shellShortcut(Key.DirectionRight, ctrl = true))
        assertEquals(ShellShortcut.Previous, shellShortcut(Key.DirectionLeft, ctrl = true))
        assertEquals(ShellShortcut.Back, shellShortcut(Key.Escape, ctrl = false))
        // Plain arrows move focus, a plain F is a letter, and media keys belong to the media session.
        assertNull(shellShortcut(Key.DirectionRight, ctrl = false))
        assertNull(shellShortcut(Key.F, ctrl = false))
        assertNull(shellShortcut(Key.MediaPlayPause, ctrl = false))
    }

    @Test fun theQueueKeys() {
        assertEquals(QueueRowAction.Remove, queueKeyAction(Key.Delete, alt = false))
        assertEquals(QueueRowAction.MoveUp, queueKeyAction(Key.DirectionUp, alt = true))
        assertEquals(QueueRowAction.MoveDown, queueKeyAction(Key.DirectionDown, alt = true))
        // Without Alt the arrows move focus between rows; Backspace is not a delete.
        assertNull(queueKeyAction(Key.DirectionUp, alt = false))
        assertNull(queueKeyAction(Key.Backspace, alt = false))
    }
}
