package com.musicglass.desktop

import com.musicglass.data.PrivacyPreferences
import com.musicglass.data.encore.*
import kotlinx.coroutines.flow.*

internal data class EncoreScreenState(val initialized:Boolean,val historyPrivacy:PrivacyPreferences,val encoreSeen:Set<String>,val goalHours:Int=0)
internal data class HistorySelectionRow(val key:String,val song:SongItem,val startedMs:Long)
internal data class HistorySelectionPage(val rows:List<HistorySelectionRow>,val hasMore:Boolean)
internal data class ScopedHistoryPage(
    val rows:List<HistorySelectionRow>,
    val hasMore:Boolean,
    val totalPlays:Int,
    val dailyTotalsMs:Map<String,Long>,
)
internal interface EncoreDataSource {
    val selectionHistoryAvailable:Boolean get()=false
    suspend fun selectionHistory(offset:Long):HistorySelectionPage=HistorySelectionPage(emptyList(),false)
    /** With [query], only plays that match it, and `totalPlays` counts those. */
    suspend fun scopedHistory(scope:String,offset:Long=0L,limit:Int=200,query:String=""):ScopedHistoryPage=ScopedHistoryPage(emptyList(),false,0,emptyMap())
    val genreLookupState:StateFlow<GenreLookupState>
    suspend fun encoreGenreFacts(names:List<String>):Map<String,List<String>>
    suspend fun encoreHistory(kind:String,key:String):EncoreHistory?
    suspend fun encoreTrack(id:String):SongItem?
    /** Songs played often once and not in the last two months, most listened first. */
    suspend fun encoreForgotten():List<EncoreItem> = emptyList()
    /** The songs of one day, most played first. */
    suspend fun encoreDay(day:java.time.LocalDate):List<EncoreItem> = emptyList()
    suspend fun encoreArtistPhoto(artist:EncoreItem):String?
    fun observeEncore(period:EncorePeriod):Flow<EncoreSummary?>
}
