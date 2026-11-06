package com.musicglass.desktop

import androidx.compose.runtime.staticCompositionLocalOf

/** Genuine imported metadata and provider search results; no built-in catalog records. */
/**
 * PLAN.md Task 3.3: built by [DesktopHost.catalog] on `Dispatchers.Default` when the library, search or detail lists
 * change, never per recomposition. [constructed] counts builds for the tests.
 */
internal class DesktopCatalog(val all:List<SongItem> = emptyList(), val searchResults:List<SongItem> = emptyList(), val playlists:List<PlaylistItem> = emptyList(),detailTracks:List<SongItem> = emptyList(),detailKind:String?=null,detailId:String?=null) {
    private val albumTracks=if(detailKind=="album")all.filterNot{it.albumId==detailId}+detailTracks else all
    val albums:List<AlbumItem> = albumTracks.filter{it.album.isNotBlank()}.groupBy{it.album to it.artist}.map{(key,tracks)->
        AlbumItem(tracks.first().albumId ?: "album:${key.first}:${key.second}",key.first,key.second,0,tracks.first().dominantColor,tracks)
    }
    private val artistTracks=if(detailKind=="artist")all.filterNot{it.artistId==detailId}+detailTracks else all
    // One pass over the albums, not one per artist.
    private val albumIdsByArtist:Map<String,List<String>> = albums.groupBy({it.artist},{it.id})
    val artists:List<ArtistItem> = artistTracks.filter{it.artist.isNotBlank()&&it.artist!="Unknown artist"}.groupBy{it.artist}.map{(name,tracks)->
        ArtistItem(tracks.first().artistId ?: "artist:$name",name,"",tracks.first().dominantColor,tracks,albumIdsByArtist[name].orEmpty())
    }
    val podcasts:List<PodcastItem> = emptyList()
    val radioStations:List<RadioStationItem> = emptyList()
    init { constructed.incrementAndGet() }
    companion object { val constructed = java.util.concurrent.atomic.AtomicLong() }
}
internal val LocalDesktopCatalog = staticCompositionLocalOf { DesktopCatalog() }