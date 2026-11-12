package com.musicglass.desktop

import com.musicglass.data.PrivacyPreferences
import com.musicglass.data.encore.*
import kotlinx.coroutines.flow.*

internal data class EncoreScreenState(val initialized:Boolean,val historyPrivacy:PrivacyPreferences,val encoreSeen:Set<String>)
internal data class HistorySelectionRow(val key:String,val song:SongItem,val startedMs:Long)
internal data class HistorySelectionPage(val rows:List<HistorySelectionRow>,val hasMore:Boolean)
internal interface EncoreDataSource {
    val selectionHistoryAvailable:Boolean get()=false
    suspend fun selectionHistory(offset:Long):HistorySelectionPage=HistorySelectionPage(emptyList(),false)
    val genreLookupState:StateFlow<GenreLookupState>
    suspend fun encoreGenreFacts(names:List<String>):Map<String,List<String>>
    suspend fun encoreHistory(kind:String,key:String):EncoreHistory?
    suspend fun encoreTrack(id:String):SongItem?
    suspend fun encoreArtistPhoto(artist:EncoreItem):String?
    fun observeEncore(period:EncorePeriod):Flow<EncoreSummary?>
}
