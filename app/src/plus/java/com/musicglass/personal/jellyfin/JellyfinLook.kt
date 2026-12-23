package com.musicglass.personal.jellyfin

import androidx.compose.ui.unit.dp

/** Sizes on the pages of the user's own server. */
internal object JellyfinLook {
    /** A song's cover in a list. */
    val songCover = 52.dp
    /** The mark on a song that is on the phone. */
    val mark = 18.dp
    /** The widest an album's own cover gets, on a tablet or a phone on its side. */
    val coverMost = 280.dp
    /** About how wide, in dp, one cover of a grid is. */
    const val COLUMN = 170
}
