package com.musicglass.personal.watch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import androidx.compose.foundation.combinedClickable
import com.musicglass.personal.HapticCue

/** The way to a channel from wherever its face or its name stands. What would lie over the channel goes ([WatchNav.over]): the video shrinks, full screen ends, the comments of a post or a Short close. */
internal class ChannelDoor(private val model: WatchModel, private val nav: WatchNav) {
    // On its own page there is nowhere to go, but the page has to be seen.
    fun open(id: String, name: String) { if ((nav.route as? WatchRoute.Channel)?.id != id) nav.open(WatchRoute.Channel(id, name)) else model.over.leaves() }
}
internal val LocalChannelDoor = staticCompositionLocalOf<ChannelDoor?> { null }

/** Makes a face the way to its channel. Where YouTube does not say whose it is, and for what lies on the user's own server, it stays a picture. */
@Composable internal fun Modifier.toChannel(id: String?, name: String, shape: Shape = CircleShape, onHold: (() -> Unit)? = null): Modifier { val door = LocalChannelDoor.current
    return if (door == null || id.isNullOrBlank()) this else clip(shape).combinedClickable(onClickLabel = string(R.string.watch_open_channel), role = Role.Button, onLongClick = onHold?.let { hold -> { uiHaptic(HapticCue.Peek); hold() } }) { uiHaptic(); door.open(id, name) } }
/** The same for a name in a line of text. */
@Composable internal fun Modifier.nameToChannel(id: String?, name: String): Modifier = toChannel(id, name, RoundedCornerShape(WatchLook.badgeCorner))

/** Only what is touched itself is meant: a name stands close under a title, and a finger that comes down on the title wants the video. */
@Composable internal fun JustThere(content: @Composable () -> Unit) { val given = LocalViewConfiguration.current; val close = remember(given) { object : ViewConfiguration by given { override val minimumTouchTargetSize get() = DpSize.Zero } }
    CompositionLocalProvider(LocalViewConfiguration provides close, content = content) }
