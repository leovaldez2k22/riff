package com.musicglass.personal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.sp

internal object PlayerBottom {
    val icon = 30.dp
    /** One line for the three icons and one under it for the device's name, so a name never moves an icon. */
    val iconLine = 44.dp
    val nameLine = 20.dp
    val row = 72.dp
    val name = 14.sp
    /** The middle column's share beside 1 for each side: room for a longer name. */
    const val MIDDLE = 1.45f
}

/** Lyrics, where the sound plays, and the queue (item 15). [outputName] is null with large text. */
@Composable
internal fun PlayerBottomRow(output: OutputKind, outputName: String?, remote: Boolean, outputLabel: String, queueLabel: String,
    onLyrics: () -> Unit, onOutput: () -> Unit, onOutputBounds: (IntRect) -> Unit, onQueue: () -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).height(PlayerBottom.row).clickable(onClick = hapticClick(onLyrics)).testTag("player_lyrics"),
            horizontalAlignment = Alignment.CenterHorizontally) {
            BottomIcon(PlayerIcons.Lyrics, White, "player_lyrics_icon", string(R.string.open_lyrics))
        }
        Column(Modifier.weight(PlayerBottom.MIDDLE).height(PlayerBottom.row).clickable(onClick = onOutput)
            .semantics { contentDescription = outputLabel }.onGloballyPositioned { onOutputBounds(it.boundsInWindow().roundToIntRect()) }
            .testTag("player_output"), horizontalAlignment = Alignment.CenterHorizontally) {
            BottomIcon(output.icon, if (remote) Pink else White, "player_output_icon")
            if (outputName != null) Box(Modifier.height(PlayerBottom.nameLine), contentAlignment = Alignment.Center) {
                Text(outputName, color = if (remote) Pink else White.copy(alpha = .86f), fontSize = PlayerBottom.name, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = RiffSpace.tight))
            }
        }
        Column(Modifier.weight(1f).height(PlayerBottom.row).clickable(enabled = !remote, onClick = hapticClick(onQueue))
            .testTag("player_queue_bottom"), horizontalAlignment = Alignment.CenterHorizontally) {
            BottomIcon(PlayerIcons.Queue, if (remote) White.copy(alpha = .38f) else White, "player_queue_icon", queueLabel)
        }
    }
}

@Composable
private fun BottomIcon(icon: ImageVector, tint: Color, tag: String, label: String? = null) {
    Box(Modifier.height(PlayerBottom.iconLine).testTag(tag), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(PlayerBottom.icon))
    }
}
