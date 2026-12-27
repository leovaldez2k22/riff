package com.musicglass.desktop

import kotlinx.serialization.json.*

internal enum class MutationOutcome { Acknowledged,Rejected,Unknown }
internal class MutationReply(val status:Int,val body:String){override fun toString()="MutationReply(status=$status,[redacted])"}
internal interface AccountMutationClient {
    suspend fun rating(id:String):Boolean?
    suspend fun rate(id:String,liked:Boolean):MutationReply
    suspend fun append(playlist:String,id:String):MutationReply
    suspend fun create(title:String):MutationReply
    /** A new private playlist with its first songs in it, and up to [LINKED_AT_ONCE] more at the end of one, repeats too. */
    suspend fun createFilled(title:String,ids:List<String>):MutationReply = MutationReply(501, "")
    suspend fun appendMany(playlist:String,ids:List<String>):MutationReply = MutationReply(501, "")
    suspend fun dislike(id:String):MutationReply = MutationReply(501, "")
    suspend fun feedback(tokens:List<String>):MutationReply = MutationReply(501, "")
    suspend fun nextForFeedback(id:String):MutationReply = MutationReply(501, "")
    suspend fun renamePlaylist(playlist:String,title:String):MutationReply = MutationReply(501, "")
    suspend fun deletePlaylist(playlist:String):MutationReply = MutationReply(501, "")
    suspend fun movePlaylistSong(playlist:String,setVideoId:String,successorSetVideoId:String?):MutationReply = MutationReply(501, "")
    suspend fun removePlaylistSong(playlist:String,setVideoId:String,videoId:String):MutationReply = MutationReply(501, "")
    /** Feature 54: the song counts as played on the account. */
    suspend fun reportPlay(id:String):MutationReply = MutationReply(501, "")
    suspend fun saveAlbum(playlistId:String,saved:Boolean):MutationReply = MutationReply(501, "")
}
internal data class WriteResult(val success:Boolean,val added:Int=0,val alreadyThere:Int=0,val message:String?=null,val unconfirmed:Boolean=false)
internal class AccountMutationUnconfirmed:IllegalStateException("YouTube Music did not confirm this change. Check your account before trying again.")
internal class AccountMutationRejected:IllegalStateException("YouTube Music did not accept this change. The playlist may be read-only.")
internal data class AccountPlaylistContents(val ids:List<String>,val editable:Boolean)
private fun bodyObject(body:String)=runCatching{Json.parseToJsonElement(body) as? JsonObject}.getOrNull()
private fun statusOutcome(status:Int):MutationOutcome?=when{status==408||status>=500->MutationOutcome.Unknown;status>=400->MutationOutcome.Rejected;else->null}
internal fun likeOutcome(reply:MutationReply):MutationOutcome {
    statusOutcome(reply.status)?.let{return it};val o=bodyObject(reply.body)?:return MutationOutcome.Unknown
    return when{ o["error"]!=null->MutationOutcome.Rejected;o["responseContext"] is JsonObject->MutationOutcome.Acknowledged;else->MutationOutcome.Unknown }
}
internal fun playlistEditOutcome(reply:MutationReply):MutationOutcome {
    statusOutcome(reply.status)?.let{return it};val o=bodyObject(reply.body)?:return MutationOutcome.Unknown
    if(o["error"]!=null)return MutationOutcome.Rejected
    return when((o["status"] as? JsonPrimitive)?.contentOrNull){"STATUS_SUCCEEDED"->MutationOutcome.Acknowledged;null->MutationOutcome.Unknown;else->MutationOutcome.Rejected}
}
internal fun createdPlaylistId(reply:MutationReply):String?=(bodyObject(reply.body)?.get("playlistId") as? JsonPrimitive)?.contentOrNull?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{3,200}"))}
internal fun createPlaylistOutcome(reply:MutationReply):MutationOutcome {
    statusOutcome(reply.status)?.let{return it};val o=bodyObject(reply.body)?:return MutationOutcome.Unknown
    return when{ o["error"]!=null->MutationOutcome.Rejected;createdPlaylistId(reply)!=null->MutationOutcome.Acknowledged;else->MutationOutcome.Unknown }
}
internal fun parseAccountRating(root:JsonElement):Boolean?=when(catalogValue(root,"likeStatus")){"LIKE"->true;"DISLIKE","INDIFFERENT"->false;else->null}
internal fun checkedRemotePlaylist(id:String)=id.also{require(it.matches(Regex("VL[A-Za-z0-9_-]{1,198}"))&&it !in setOf("VLLM","VLSE")){"Choose an editable account playlist"}}
internal fun SongItem.accountVideoId():String?=playbackSource.takeIf{it.startsWith("youtube:")}?.removePrefix("youtube:")?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{11}"))}
internal fun canLikeOnAccount(song:SongItem,state:HostSnapshot)=state.accountState is AccountState.SignedIn&&state.accountToken?.scope?.startsWith("account_")==true&&song.accountVideoId()!=null&&song.scope in setOf("local","guest",state.accountToken?.scope)&&!song.isLive&&!song.isEpisode
