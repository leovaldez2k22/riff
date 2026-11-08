package com.musicglass.desktop

import androidx.compose.runtime.*
import com.musicglass.data.encore.*
import java.util.Locale

@Composable internal fun rememberEncoreArtistPhotos(summary:EncoreSummary?,host:EncoreDataSource):Map<String,String> {
    var photos by remember(host){mutableStateOf<Map<String,String>>(emptyMap())}
    val artists=remember(summary){EncoreSort.entries.flatMap{summary?.top(EncoreKind.ARTIST,it).orEmpty()}.distinctBy{it.title.lowercase(Locale.ROOT)}.take(20)}
    LaunchedEffect(artists,host){artists.forEach{artist->
        val name=artist.title.lowercase(Locale.ROOT)
        if(name !in photos)host.encoreArtistPhoto(artist)?.let{photos=photos+(name to it)}
    }}
    return photos
}
internal fun List<EncoreItem>.withArtistPhotos(photos:Map<String,String>,songs:List<EncoreItem>)=map{artist->
    if(artist.artwork!=null)artist else artist.copy(artwork=photos[artist.title.lowercase(Locale.ROOT)]?:songs.firstOrNull{it.subtitle.contains(artist.title,true)}?.artwork)
}

/** Rollups retain either a content-addressed local key or a remote URL; keep those acquisition paths distinct. */
internal fun encoreArtworkSong(item:EncoreItem,artwork:String):SongItem {
    val key=artwork.takeIf{it.matches(Regex("[a-f0-9]{64}"))}
    return EmptyDesktopTrack.copy(id="encore:${item.kind}:${item.key}",title=item.title,artist=item.subtitle,
        artworkKey=key,artworkUrl=artwork.takeIf{key==null&&it.startsWith("https://")})
}
