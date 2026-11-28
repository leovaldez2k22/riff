package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.flow.StateFlow

internal data class CollectionCard(val id:String,val title:String,val subtitle:String,val trackCount:Long,val cover:SongItem)
internal interface CollectionPageSource {
    val revisions:StateFlow<Long>
    fun identities(kind:LibraryCollectionKind,artistId:String?=null):List<String>
    fun records(kind:LibraryCollectionKind,ids:List<String>):List<CollectionCard>
}
internal class SqliteCollectionPages(private val library:DesktopLibraryController):CollectionPageSource {
    override val revisions get()=library.store.metadataRevisions
    override fun identities(kind:LibraryCollectionKind,artistId:String?)=library.store.collectionIdentities(Scopes.LOCAL,kind,artistId)
    override fun records(kind:LibraryCollectionKind,ids:List<String>)=library.store.collectionRecords(Scopes.LOCAL,kind,ids).map{CollectionCard(it.id,it.title,it.subtitle,it.trackCount,library.song(it.representative))}
}
