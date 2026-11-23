package com.musicglass.data
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*

class AccountPlaylistCopyTest {
 private fun test(block:suspend(File,SqliteLibraryRepository)->Unit):Unit=runBlocking{val dir=kotlin.io.path.createTempDirectory("riff-account-copy-").toFile();try{SqliteLibraryRepository(dir).use{block(dir,it)}}finally{dir.deleteRecursively()}}
 private fun songs()=listOf("fx000000001","fx000000002","fx000000001").map{TrackRecord("guest","youtube:$it",it,sourceKind="youtube")}
 private fun saved(db:SqliteLibraryRepository,source:String="guest"):String {val id=UUID.randomUUID().toString();if(source==Scopes.LOCAL){val p=PlaylistRepository(db).create(source,"Device mix");songs().forEach{PlaylistRepository(db).add(source,p,it)};return p};PlaylistImportRepository(db).save(source,id,"Device mix",songs());return id}
 @Test fun unknownCreateSurvivesRestartAndOnlyAnExplicitExistingTargetCanResume()=test{dir,db->
    val repo=PlaylistImportRepository(db);val id=saved(db);var creates=0;val remote=mutableListOf<String>()
    val target=PlaylistCopyTarget({creates++;Result.failure(PlaylistCreateUnconfirmed())},{Result.success(remote.toList())},{_,v->remote+=v;Result.success(Unit)})
    assertNotNull(PlaylistCopyService(repo).copy("account_a",id,true,target,{true},sourceScope="guest").error)
    assertEquals(COPY_CREATE_PENDING,repo.copyState("account_a",id,"guest").remoteId)
    SqliteLibraryRepository(dir).use{reopened->
        val again=PlaylistCopyService(PlaylistImportRepository(reopened));assertNotNull(again.copy("account_a",id,true,target,{true},sourceScope="guest").error);assertEquals(1,creates)
        assertNull(again.copy("account_a",id,true,target,{true},sourceScope="guest",existingRemote="VLexisting").error)
    }
    assertEquals(listOf("fx000000001","fx000000002","fx000000001"),remote);assertEquals(1,creates);assertEquals("VLexisting",repo.copyState("account_a",id,"guest").remoteId)
 }
 @Test fun explicitGuestAndLocalCopiesAreTargetOwnerIsolatedWithoutAdoptingDeviceData()=test{_,db->
    val repo=PlaylistImportRepository(db);val guest=saved(db);val local=saved(db,Scopes.LOCAL);var made=0;val lists=mutableMapOf<String,MutableList<String>>()
    val target=PlaylistCopyTarget({val id="PLcopy${++made}";lists[id]=mutableListOf();Result.success(id)},{Result.success(lists.getValue(it).toList())},{id,v->lists.getValue(id)+=v;Result.success(Unit)})
    val service=PlaylistCopyService(repo)
    for(owner in listOf("account_a","account_b"))assertNull(service.copy(owner,guest,true,target,{true},sourceScope="guest").error)
    assertNull(service.copy("account_a",local,true,target,{true},sourceScope="local").error)
    assertNotEquals(repo.copyState("account_a",guest,"guest").remoteId,repo.copyState("account_b",guest,"guest").remoteId)
    assertNull(repo.playlist("account_a",guest));assertEquals(3,repo.entries("guest",guest).size);assertEquals(3,made)
    assertNotNull(service.copy("account_a",guest,true,target,{true},sourceScope="account_b").error);assertEquals(3,made)
 }
 @Test fun deleteUndoRetainsCrossOwnerCopyReceiptsAndDoesNotCreateAnotherPlaylist()=test{_,db->
    val repo=PlaylistImportRepository(db);val id=saved(db);val server=mutableListOf<String>();var made=0
    val target=PlaylistCopyTarget({made++;Result.success("PLcopied")},{Result.success(server.toList())},{_,v->server+=v;Result.success(Unit)})
    assertNull(PlaylistCopyService(repo).copy("account_a",id,true,target,{true},sourceScope="guest").error)
    val before=PlaylistRepository(db).snapshotLocal(id,"guest");PlaylistRepository(db).delete("guest",id);PlaylistRepository(db).restoreLocal(before)
    assertEquals(3,repo.copyState("account_a",id,"guest").copied.size)
    val resumed=PlaylistCopyService(repo).copy("account_a",id,true,target,{true},sourceScope="guest");assertEquals(0,resumed.added);assertEquals(3,resumed.alreadyThere);assertEquals(1,made);assertEquals(3,server.size)
 }
 @Test fun aKnownRejectedCreateCanBeRetriedButAnUnansweredCreateCannot()=test{_,db->
    val repo=PlaylistImportRepository(db);val id=saved(db);var attempts=0
    val target=PlaylistCopyTarget({attempts++;if(attempts==1)Result.failure(PlaylistCreateRejected())else Result.success("PLaccepted")},{Result.success(emptyList())},{_,_->Result.success(Unit)})
    assertNotNull(PlaylistCopyService(repo).copy("account_a",id,true,target,{true},sourceScope="guest").error);assertNull(repo.copyState("account_a",id,"guest").remoteId)
    assertNull(PlaylistCopyService(repo).copy("account_a",id,true,target,{true},sourceScope="guest").error);assertEquals(2,attempts)
 }
 @Test fun cancellationAfterCreateWasSentKeepsItsReservation()=test{_,db->
    val repo=PlaylistImportRepository(db);val id=saved(db);val entered=CompletableDeferred<Unit>();var creates=0
    val target=PlaylistCopyTarget({creates++;entered.complete(Unit);awaitCancellation()},{Result.success(emptyList())},{_,_->Result.success(Unit)})
    coroutineScope{val pending=launch{PlaylistCopyService(repo).copy("account_a",id,true,target,{true},sourceScope="guest")};entered.await();pending.cancelAndJoin()}
    assertEquals(COPY_CREATE_PENDING,repo.copyState("account_a",id,"guest").remoteId)
    assertNotNull(PlaylistCopyService(repo).copy("account_a",id,true,target,{true},sourceScope="guest").error);assertEquals(1,creates)
 }
 @Test fun confirmationAndLocalFileGuardsMakeNoRemoteRequest()=test{_,db->
    val repo=PlaylistImportRepository(db);val id=saved(db);var calls=0
    val target=PlaylistCopyTarget({calls++;Result.success("PLnever")},{calls++;Result.success(emptyList())},{_,_->calls++;Result.success(Unit)})
    assertNotNull(PlaylistCopyService(repo).copy("account_a",id,false,target,{true},sourceScope="guest").error)
    val local=PlaylistRepository(db).create("local","Files");PlaylistRepository(db).add("local",local,TrackRecord("local","file-id","File",sourceKind="local",sourcePath="fixture.wav"))
    assertNotNull(PlaylistCopyService(repo).copy("account_a",local,true,target,{true},sourceScope="local").error);assertEquals(0,calls)
 }
 @Test fun privateTransportErrorsNeverBecomeCopyNoticeText()=test{_,db->
    val repo=PlaylistImportRepository(db);val id=saved(db);repo.bindCopy("account_a",id,"VLfixture","guest");val marker="invented-private-reply-marker"
    val target=PlaylistCopyTarget({error("Must not create")},{Result.failure(java.io.IOException(marker))},{_,_->error("Must not add")})
    val result=PlaylistCopyService(repo).copy("account_a",id,true,target,{true},sourceScope="guest")
    assertNotNull(result.error);assertFalse(result.error!!.contains(marker))
 }
 @Test fun schemaThirteenUpgradePreservesOldSameOwnerCopyReceipts()=test{dir,db->
    val repo=PlaylistImportRepository(db);val id=saved(db,"account_a");repo.bindCopy("account_a",id,"PLold");repo.markCopied("account_a",id,repo.entries("account_a",id).first().entryId)
    java.sql.DriverManager.getConnection("jdbc:sqlite:${File(dir,"library.sqlite")}").use{c->c.createStatement().use{s->s.execute("DROP TABLE playlist_copy_target_entry");s.execute("DROP TABLE playlist_copy_target");s.dropTransitionFacts();s.execute("PRAGMA user_version=13")}}
    SqliteLibraryRepository(dir).use{upgraded->val copy=PlaylistImportRepository(upgraded).copyState("account_a",id);assertEquals("PLold",copy.remoteId);assertEquals(1,copy.copied.size);assertEquals("ok",upgraded.integrity());assertEquals(17L,upgraded.query("PRAGMA user_version"){it.getLong(1)}.single())}
 }
}
