package com.musicglass.desktop

import androidx.compose.runtime.*
import com.musicglass.data.encore.*

/** Rollups retain either a content-addressed local key or a remote URL; keep those acquisition paths distinct. */
internal fun encoreArtworkSong(item:EncoreItem,artwork:String):SongItem {
    val key=artwork.takeIf{it.matches(Regex("[a-f0-9]{64}"))}
    return EmptyDesktopTrack.copy(id="encore:${item.kind}:${item.key}",title=item.title,artist=item.subtitle,
        artworkKey=key,artworkUrl=artwork.takeIf{key==null&&it.startsWith("https://")})
}
