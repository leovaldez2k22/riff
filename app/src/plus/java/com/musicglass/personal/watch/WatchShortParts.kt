package com.musicglass.personal.watch

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage

/** A picture that can stand for a Short. [wide]: 16 by 9, with the Short in its middle between darkened copies of itself. */
internal data class ShortStill(val address: String, val wide: Boolean = false)
/** YouTube has not every one of these for every Short, so each is tried in turn: first those of the Short's own shape. */
internal fun shortStills(short: WatchShort): List<ShortStill> = (listOf(short.picture) + UPRIGHT_NAMES.map { "https://i.ytimg.com/vi/${short.id}/$it.jpg" }).distinct().map { ShortStill(it) } +
    listOf(true, false).map { large -> ShortStill(watchPicture(short.id, large), wide = true) }
private val UPRIGHT_NAMES = listOf("oar2", "frame0")

/** What stands in a Short's place until it plays. Of a wide picture only the upright middle is ever seen: the copies beside it are not the Short. */
@Composable internal fun ShortPicture(short: WatchShort, modifier: Modifier) {
    val stills = remember(short.id) { shortStills(short) }; var turn by remember(short.id) { mutableIntStateOf(0) }; val now = turn; val still = stills.getOrNull(now) ?: return
    AsyncImage(still.address, null, modifier.background(Color.Black), contentScale = if (still.wide) ContentScale.Crop else ContentScale.Fit, onError = { if (turn == now) turn = now + 1 })
}

/** What stands below the dislike of a Short: how many there are, or with [part] which part of all ratings; null when nobody told. */
internal fun shortDislikes(count: Long?, likes: String, part: Boolean): String? = count?.let { (if (part) dislikedPart(likes, it) else null) ?: shortNumber(it) }
