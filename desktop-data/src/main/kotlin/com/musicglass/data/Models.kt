package com.musicglass.data

import kotlinx.coroutines.flow.StateFlow

object Scopes {
    const val LOCAL="local"
    const val GUEST="guest"
    fun validate(scope:String):String=scope.also{require(it.matches(Regex("[a-z][a-z0-9_-]{0,96}"))){"Invalid opaque storage scope"}}
}
data class TrackRecord(
    val scope:String,val id:String,val title:String,val artist:String="",val album:String="",val durationMs:Long=0,
    val sourceKind:String="local",val sourcePath:String?=null,val fileIdentity:String?=null,
    val artistId:String?=null,val albumId:String?=null,val artworkKey:String?=null,val artworkUrl:String?=null,
    val available:Boolean=true,val codec:String?=null,val addedMs:Long=System.currentTimeMillis(),val isEpisode:Boolean=false,val isLive:Boolean=false,val isVideo:Boolean=false,val trackNumber:Int?=null,
    /** 0 when the file was read and names no disc; null when nobody has looked. */
    val discNumber:Int?=null
)
const val MOST_DISCS=1000
data class PlaylistRecord(val scope:String,val id:String,val title:String,val description:String,val updatedMs:Long,val remoteId:String?=null)
data class PlaylistEntry(val entryId:String,val ordinal:Long,val track:TrackRecord)
data class LocalRoot(val id:String,val path:String,val recursive:Boolean=true)
data class ScanProgress(val rootId:String,val discovered:Long,val imported:Long,val rejected:Long,val reconciliationRequired:Boolean=false,val complete:Boolean=false,val error:String?=null,val fresh:Long=0)
/** What Riff knows of one watched folder: its songs that can be played now, and their size. */
data class RootSummary(val songs:Int,val bytes:Long)
data class ImportAudit(val digest:String,val imported:Long,val quarantined:Long,val backupPath:String,val reportPath:String)
data class ListeningSpan(val scope:String,val id:String,val occurrence:String,val trackId:String,val startedMs:Long,val listenedMs:Long,val completed:Boolean=false)
data class EncoreSummary(val listenedMs:Long,val plays:Long,val distinctTracks:Long,val distinctArtists:Long,val topTracks:List<Pair<TrackRecord,Long>>)
/** What the app shows outside Encore: all listening, the plays it counts, and the listening since this week began. */
data class ListeningTotals(val listenedMs:Long,val plays:Long,val weekMs:Long=0)
/** [retentionDays] 0 keeps listening history for good, the default since 24 December 2026 (owner); it was 90 days. */
data class PrivacyPreferences(val saveHistory:Boolean=true,val retentionDays:Int=0,val keepTotals:Boolean=false,val genreLookup:Boolean=false)
data class SyncOperation(val scope:String,val id:String,val kind:String,val target:String,val state:String,val createdMs:Long)
sealed interface PageState<out T> {
    data object Loading:PageState<Nothing>
    data object Empty:PageState<Nothing>
    data class Ready<T>(val items:List<T>,val cursor:String?=null,val cached:Boolean=false):PageState<T>
    /** [offline]: the network itself was unreachable (Feature 28), so the page offers Downloads rather than Retry. */
    data class Failed(val message:String,val retryable:Boolean,val offline:Boolean=false):PageState<Nothing>
    data object NotFound:PageState<Nothing>
    data class Unsupported(val reason:String):PageState<Nothing>
}

data class HistoryOccurrenceRecord(val scope:String,val occurrence:String,val startedMs:Long,val track:TrackRecord)
