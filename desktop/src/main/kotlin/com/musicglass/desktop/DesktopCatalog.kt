package com.musicglass.desktop

import androidx.compose.runtime.compositionLocalOf

/** Genuine imported metadata and provider search results; no built-in catalog records. */
/**
 * PLAN.md Task 3.3: built by [DesktopHost.catalog] on `Dispatchers.Default` when the library, search or detail lists
 * change, never per recomposition. [constructed] counts builds for the tests.
 */
internal class DesktopCatalog(val all:List<SongItem> = emptyList(), val searchResults:List<SongItem> = emptyList(), val playlists:List<PlaylistItem> = emptyList(),detailTracks:List<SongItem> = emptyList(),detailKind:String?=null,detailId:String?=null) {
    private val albumTracks=if(detailKind=="album")all.filterNot{it.albumId==detailId}+detailTracks else all
    val albums:List<AlbumItem> = albumTracks.filter{it.album.isNotBlank()}.groupBy{it.localAlbum()?:("album:${it.album}:${it.artist}")}.map{(_,tracks)->
        val first=tracks.first();val artist=albumArtist(tracks)
        AlbumItem(first.albumId ?: "album:${first.album}:$artist",first.album,artist,0,first.dominantColor,tracks)
    }
    private val artistTracks=if(detailKind=="artist")all.filterNot{it.artistId==detailId}+detailTracks else all
    // One pass over the albums, not one per artist.
    private val albumIdsByArtist:Map<String,List<String>> = albums.groupBy({it.artist},{it.id})
    val artists:List<ArtistItem> = artistTracks.filter{it.artist.isNotBlank()&&it.artist!="Unknown artist"}.groupBy{it.artist}.map{(name,tracks)->
        ArtistItem(tracks.first().artistId ?: "artist:$name",name,"",tracks.first().dominantColor,tracks,albumIdsByArtist[name].orEmpty())
    }
    val podcasts:List<PodcastItem> = emptyList()
    val radioStations:List<RadioStationItem> = emptyList()
    /** 0.50.0 Phase 2.3 (T4.3): the record pages opened from this catalog, bounded so a fast browse cannot grow the heap. */
    val recordPages = CatalogPageCache()
    init { constructed.incrementAndGet() }
    companion object { val constructed = java.util.concurrent.atomic.AtomicLong() }
}
/** N12: a local song's album goes by the id its scan gave it, so songs that name a guest stay with the rest. */
private fun SongItem.localAlbum():String?=albumId?.takeIf{it.startsWith("local-album:")}
/** The artist most of [tracks] name, leaving guests out; "Various artists" when no one has more than half. */
private fun albumArtist(tracks:List<SongItem>):String {
    val names=tracks.groupingBy{it.artist}.eachCount();if(names.size==1)return tracks.first().artist
    val leads=tracks.groupBy{com.musicglass.data.SqliteLibraryRepository.firstArtist(it.artist)}.values.maxBy{it.size}
    return if(leads.size*2>tracks.size)leads.minBy{it.artist.length}.artist else "Various artists"
}
/** The most record pages kept for `RecordDetails`; older ones are dropped first. */
internal const val MAX_RECORD_PAGES = 64

/**
 * 0.50.0 Phase 2.3 (T4.3): a bounded, thread-safe newest-last cache of the album pages a page shows. A record opened
 * before is free; one passed over long ago is fetched again instead of being held for the session.
 */
internal class CatalogPageCache(private val max:Int = MAX_RECORD_PAGES) {
    private val pages=LinkedHashMap<String,DesktopCatalogPage>()
    @Synchronized fun get(id:String):DesktopCatalogPage? {
        val page=pages.remove(id) ?: return null
        pages[id]=page
        return page
    }
    @Synchronized fun put(id:String,page:DesktopCatalogPage) {
        pages.remove(id)
        pages[id]=page
        while(pages.size>max.coerceAtLeast(1))pages.remove(pages.keys.first())
    }
    @Synchronized fun remove(id:String) { pages.remove(id) }
    @Synchronized fun clear() { pages.clear() }
    @Synchronized fun size():Int = pages.size
}
/**
 * State split (11 December 2026): an ordinary (not static) local. The catalog changes many times a second while the
 * library syncs; as a static local each change rebuilt the whole window (every kept page and the player bar, about 20
 * times a second after start). Now only the pages that read it rerun.
 */
internal val LocalDesktopCatalog = compositionLocalOf { DesktopCatalog() }