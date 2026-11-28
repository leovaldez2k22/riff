package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.flow.StateFlow

internal data class LibraryTableRecord(val song:SongItem,val addedMs:Long)
internal interface LibraryPageSource {
    val revisions:StateFlow<Long>
    fun identities(sort:TrackSort,descending:Boolean):List<String>
    fun page(sort:TrackSort,descending:Boolean,offset:Int,limit:Int):List<LibraryTableRecord>
    fun tracks(ids:List<String>):List<SongItem>
}
internal class SqliteLibraryPages(private val library:DesktopLibraryController):LibraryPageSource {
    override val revisions get()=library.store.metadataRevisions
    override fun identities(sort:TrackSort,descending:Boolean)=library.store.trackIdentities(Scopes.LOCAL,sort,descending)
    override fun page(sort:TrackSort,descending:Boolean,offset:Int,limit:Int)=library.store.pagedTracks(Scopes.LOCAL,sort,offset,limit,descending).map{LibraryTableRecord(library.song(it),it.addedMs)}
    override fun tracks(ids:List<String>)=ids.mapNotNull{library.store.get(Scopes.LOCAL,it)?.let(library::song)}
}
