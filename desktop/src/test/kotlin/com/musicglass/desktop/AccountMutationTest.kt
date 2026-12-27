package com.musicglass.desktop
import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*

internal class FakeAccountMutations:AccountMutationClient {
 val ratings=java.util.concurrent.ConcurrentHashMap<String,Boolean>()
 val lists=java.util.concurrent.ConcurrentHashMap<String,MutableList<String>>()
 val sends=java.util.concurrent.CopyOnWriteArrayList<Pair<String,Boolean>>()
 val additions=java.util.concurrent.CopyOnWriteArrayList<Pair<String,String>>()
 var made=0;var rejectLikes=false;var unknownLikes=false;var nullRating=false;var ratingFailure=false;var unknownAdds=false;var rejectAddAt:Int?=null;var unknownCreates=false
 var beforeRate:suspend()->Unit={}
 override suspend fun rating(id:String):Boolean? {if(ratingFailure)throw java.io.IOException("invented private rating failure");return if(nullRating)null else ratings[id]?:false}
 override suspend fun rate(id:String,liked:Boolean):MutationReply {sends+=id to liked;beforeRate();if(rejectLikes)return MutationReply(403,"{}");ratings[id]=liked;return if(unknownLikes)MutationReply(500,"")else MutationReply(200,"""{"responseContext":{}}""")}
 override suspend fun append(playlist:String,id:String):MutationReply {if(rejectAddAt==additions.size+1)return MutationReply(403,"{}");additions+=playlist to id;lists.getOrPut(playlist){mutableListOf()}+=id;return if(unknownAdds)MutationReply(500,"")else MutationReply(200,"""{"status":"STATUS_SUCCEEDED"}""")}
 val requests=java.util.concurrent.CopyOnWriteArrayList<Int>();var lostAnswerAt:Int?=null;var refuseAt:Int?=null
 override suspend fun createFilled(title:String,ids:List<String>):MutationReply {requests+=ids.size;val reply=create(title);if(!unknownCreates)lists.getValue("VLPLcreated$made")+=ids;return reply}
 override suspend fun appendMany(playlist:String,ids:List<String>):MutationReply {requests+=ids.size;if(refuseAt==requests.size)return MutationReply(403,"{}");lists.getOrPut(playlist){mutableListOf()}+=ids
  return if(lostAnswerAt==requests.size)MutationReply(500,"")else MutationReply(200,"{\"status\":\"STATUS_SUCCEEDED\"}")}
 override suspend fun create(title:String):MutationReply {made++;if(unknownCreates)return MutationReply(200,"{}");val id="PLcreated$made";lists["VL$id"]=mutableListOf();return MutationReply(200,"""{"playlistId":"$id"}""")}
}
class AccountMutationTest {
 private val owner=musicScopeFor("fixture-write")
 private fun service(fake:FakeAccountMutations,editable:Boolean=true,current:()->Boolean={true},request:(suspend(DesktopCommand.BrowseProvider)->DesktopCatalogPage)?=null)=ProviderLibrary(AccountToken(owner,1,"fixture"),1,request?:{cmd->DesktopCatalogPage(fake.lists[cmd.id].orEmpty().map{ProviderHomeCard(it,"Fixture",null,videoId=it)},null,editable=editable)},current,fake)
 @Test fun parserRequiresAndroidsActualEditableSignals(){
    for(body in listOf("""{"isEditable":true}""","""{"musicEditablePlaylistDetailHeaderRenderer":{}}""","""{"playlistEditEndpoint":{}}"""))assertTrue(parseDesktopCatalogPage(kotlinx.serialization.json.Json.parseToJsonElement(body)).editable)
    assertFalse(parseDesktopCatalogPage(kotlinx.serialization.json.Json.parseToJsonElement("{}" )).editable)
 }
 @Test fun mutationAcknowledgementsMatchAndroidAndHttpSuccessAloneIsUnknown(){
    assertEquals(MutationOutcome.Unknown,likeOutcome(MutationReply(200,"{}")));assertEquals(MutationOutcome.Acknowledged,likeOutcome(MutationReply(200,"""{"responseContext":{}}""")))
    assertEquals(MutationOutcome.Unknown,playlistEditOutcome(MutationReply(200,"{}")));assertEquals(MutationOutcome.Acknowledged,playlistEditOutcome(MutationReply(200,"""{"status":"STATUS_SUCCEEDED"}""")))
    for(code in listOf(408,500,503))assertEquals(MutationOutcome.Unknown,likeOutcome(MutationReply(code,"{}")))
    assertEquals(MutationOutcome.Unknown,playlistEditOutcome(MutationReply(200,"""{"status":{}}""")));assertEquals(MutationOutcome.Unknown,createPlaylistOutcome(MutationReply(200,"""{"playlistId":{}}""")))
    assertEquals(MutationOutcome.Rejected,likeOutcome(MutationReply(403,"{}")));assertEquals(MutationOutcome.Rejected,createPlaylistOutcome(MutationReply(200,"""{"error":{}}""")))
 }
 @Test fun likeUnlikeAndUnknownAnswerReadBackDoNotBlindlyResend():Unit=runBlocking{
    val fake=FakeAccountMutations();val library=service(fake);assertTrue(library.setLiked("fx000000001",true).success);assertTrue(library.setLiked("fx000000001",false).success)
    fake.unknownLikes=true;fake.nullRating=true;val uncertain=library.setLiked("fx000000001",true);assertFalse(uncertain.success);assertTrue(uncertain.unconfirmed);assertEquals(3,fake.sends.size)
    assertFalse(library.setLiked("fx000000001",true).success);assertEquals(3,fake.sends.size)
    fake.nullRating=false;fake.ratingFailure=true;assertTrue(library.setLiked("fx000000001",true).unconfirmed);assertEquals(3,fake.sends.size);fake.ratingFailure=false;assertTrue(library.setLiked("fx000000001",true).success);assertEquals(3,fake.sends.size)
 }
 @Test fun selectionCountsExistingAndRepeatedSongsWithoutAddingTwice():Unit=runBlocking{
    val fake=FakeAccountMutations();fake.lists["VLdest"]=mutableListOf("fx000000001");val library=service(fake)
    val result=library.addToPlaylist("VLdest",listOf("fx000000001","fx000000002","fx000000002","fx000000003"));assertTrue(result.success);assertEquals(2,result.added);assertEquals(2,result.alreadyThere);assertEquals(2,fake.additions.size)
    val again=library.addToPlaylist("VLdest",listOf("fx000000001","fx000000002"));assertEquals(0,again.added);assertEquals(2,again.alreadyThere)
 }
 @Test fun readOnlyAndIncompleteCollectionsRefuseBeforeWriting():Unit=runBlocking{
    val fake=FakeAccountMutations();assertFalse(service(fake,false).addToPlaylist("VLdest",listOf("fx000000001")).success)
    val looping=service(fake,request={DesktopCatalogPage(emptyList(),"same",editable=true)})
    assertFalse(looping.addToPlaylist("VLdest",listOf("fx000000001")).success);assertTrue(fake.additions.isEmpty())
 }
 @Test fun anUnansweredAddIsSettledByReadingAndCopyAppendPreservesOccurrences():Unit=runBlocking{
    val fake=FakeAccountMutations().apply{unknownAdds=true};val library=service(fake)
    assertTrue(library.addToPlaylist("VLdest",listOf("fx000000001")).success);assertEquals(1,fake.additions.size)
    assertTrue(library.appendOccurrence("VLdest","fx000000001").isSuccess);assertEquals(listOf("fx000000001","fx000000001"),fake.lists["VLdest"]?.toList())
 }
 @Test fun accountChangeDuringTheReadPreventsEveryMutation():Unit=runBlocking{
    val fake=FakeAccountMutations();var active=true;val library=service(fake,current={active},request={active=false;DesktopCatalogPage(emptyList(),null,editable=true)})
    assertFailsWith<CancellationException>{library.addToPlaylist("VLdest",listOf("fx000000001"))};assertTrue(fake.additions.isEmpty())
 }
 @Test fun unconfirmedCreationHasItsOwnOutcomeAndSpecialPlaylistsAreRefused():Unit=runBlocking{
    val fake=FakeAccountMutations().apply{unknownCreates=true};assertIs<com.musicglass.data.PlaylistCreateUnconfirmed>(service(fake).createPlaylist("Mix").exceptionOrNull())
    for(id in listOf("VLLM","VLSE","https://bad","bad"))assertFalse(service(fake).addToPlaylist(id,listOf("fx000000001")).success)
 }
}
