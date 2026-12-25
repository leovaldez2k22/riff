package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.musicglass.personal.BentoToggle
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.MotionPolicy
import com.musicglass.personal.Pink
import com.musicglass.personal.PinkInk
import com.musicglass.personal.R
import com.musicglass.personal.RiffArtist
import com.musicglass.personal.RiffText
import com.musicglass.personal.blockTouchesBelow
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/* Between Listen and Watch with one tap: the switch for it on Listen's own settings, and the one note that says it is there. */

private const val NOTE_PREFS = "watch"
/** The note waits until the chooser has been met twice from the icon: once shows what it is, and twice that it is in the way. */
private const val NOTE_AFTER = 2
internal fun countChooser(context: Context) { val prefs = context.getSharedPreferences(NOTE_PREFS, Context.MODE_PRIVATE); prefs.edit().putInt("chooser_used", prefs.getInt("chooser_used", 0).coerceAtMost(NOTE_AFTER) + 1).apply() }
internal fun oneTapNoteDue(context: Context, choices: WatchChoices): Boolean { val prefs = context.getSharedPreferences(NOTE_PREFS, Context.MODE_PRIVATE)
    return choices.onlySide == null && !choices.on(WatchSwitch.OneTap) && !prefs.getBoolean("one_tap_told", false) && prefs.getInt("chooser_used", 0) >= NOTE_AFTER }
/** It is said once, ever, whatever is answered. */
internal fun oneTapNoteSaid(context: Context) = context.getSharedPreferences(NOTE_PREFS, Context.MODE_PRIVATE).edit().putBoolean("one_tap_told", true).apply()

/** Listen's settings, Look and feel. Where one side is hidden there is nothing to switch to. */
@Composable internal fun OneTapTile() { val context = LocalContext.current; val choices = remember(context) { WatchChoices(context) }
    if (choices.onlySide == null) BentoToggle(string(R.string.side_one_tap), choices.on(WatchSwitch.OneTap), { choices.set(WatchSwitch.OneTap, it) }, Icons.Rounded.SwapHoriz, "settings_one_tap", Modifier.fillMaxWidth(), subtitle = string(R.string.side_one_tap_help)) }

/** Under the icon it speaks of, in the words of the side that shows. It stays until it is answered or the side is left. */
@Composable internal fun BoxScope.SideNote(shown: Boolean, listens: Boolean, policy: MotionPolicy, onTurnOn: () -> Unit, onDismiss: () -> Unit) = AnimatedVisibility(shown, Modifier.align(Alignment.TopCenter),
    enter = if (policy.reduced) fadeIn(GlassMotion.timed(GlassMotion.selectionMs, policy)) else fadeIn(GlassMotion.timed(GlassMotion.selectionMs, policy)) + slideInVertically(GlassMotion.timed(GlassMotion.screenMs, policy)) { -it / 4 },
    exit = if (policy.reduced) fadeOut(GlassMotion.exit(GlassMotion.selectionMs, policy)) else fadeOut(GlassMotion.exit(GlassMotion.selectionMs, policy)) + slideOutVertically(GlassMotion.exit(GlassMotion.selectionMs, policy)) { -it / 4 }) {
    Column(Modifier.safeDrawingPadding().padding(top = WatchLook.nav, start = WatchLook.edge, end = WatchLook.edge).widthIn(max = WatchLook.panelMost).fillMaxWidth().clip(RoundedCornerShape(WatchLook.cardCorner)).background(WatchLook.raised).blockTouchesBelow()
        .semantics { liveRegion = LiveRegionMode.Polite }.testTag("side_note").padding(WatchLook.card), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        Text(string(R.string.side_note_title), color = Color.White, style = if (listens) RiffArtist.button else WatchLook.name, modifier = Modifier.semantics { heading() })
        Text(string(R.string.side_note), color = Color.White, style = if (listens) RiffText.body else WatchLook.body)
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), verticalAlignment = Alignment.CenterVertically) { val words = if (listens) RiffArtist.title else WatchLook.button
            NoteButton(string(R.string.not_now), words, "side_note_no", WatchLook.pill, Color.White, onDismiss)
            NoteButton(string(R.string.turn_on), words, "side_note_yes", if (listens) Pink else WatchLook.accent, if (listens) PinkInk else WatchLook.onAccent, onTurnOn) }
    } }
@Composable private fun NoteButton(words: String, style: TextStyle, tag: String, ground: Color, ink: Color, onClick: () -> Unit) = Box(Modifier.clip(CircleShape).background(ground).clickable(role = Role.Button) { uiHaptic(); onClick() }.heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.card).testTag(tag), contentAlignment = Alignment.Center) {
    Text(words, color = ink, style = style, maxLines = 1) }
