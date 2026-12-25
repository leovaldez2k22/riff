package com.musicglass.desktop
import com.musicglass.data.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class AccountWriteHostTest {
 @get:Rule val temporary=TemporaryFolder()
 private suspend fun waitFor(condition:()->Boolean){withTimeout(20000){while(!condition())delay(10)}}
 private val song get()=FixtureTracks.all.first().copy(id="youtube:fx000000001",scope="guest",sourcePath=null)
 private inner class Fixture(val directory:File=temporary.newFolder(),val vault:FakeMusicVault=FakeMusicVault(),val fake:FakeAccountMutations=FakeAccountMutations()):AutoCloseable {
    lateinit var account:DesktopAccountRuntime
    private val restored=CompletableDeferred<Unit>()
    private val observed=object:MusicSessionVault by vault{override fun load(scope:String,kind:String):ByteArray?=vault.load(scope,kind).also{if(kind=="music_active")restored.complete(Unit)}}
    val requestedOwners=java.util.concurrent.CopyOnWriteArrayList<String>()
    val host=DesktopHost(directory=directory,audioBridge=testAudioBridge(directory,PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)}),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=true,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},
        accountRuntimeFactory={d,a,s->account=DesktopAccountRuntime(d,a,s,FakeMusicBrowser(),observed,acceptingMusicProbe);account},
        accountMutationFactory={lease->requestedOwners+=lease.token.scope;fake},
        catalogGateway={request->when(request.id){
            AccountLibraryKind.Playlists.browseId->DesktopCatalogPage(listOf(ProviderHomeCard("Destination","Fixture",null,browseId="VLdest",kind=CatalogKind.Playlist)),null)
            AccountLibraryKind.Favorites.browseId->DesktopCatalogPage(fake.ratings.filterValues{it}.keys.map{ProviderHomeCard(it,"Fixture",null,videoId=it)},null)
            else->DesktopCatalogPage(fake.lists[request.id].orEmpty().toList().map{ProviderHomeCard(it,"Fixture",null,videoId=it)},null,editable=true)
        }})
    suspend fun signIn(id:String="writer-A"){restored.await();assertTrue(account.sessions.accept(fakeMusicSession(id)));waitFor{host.snapshot.accountState is AccountState.SignedIn&&host.snapshot.accountToken==host.accounts.token.value}}
    fun act(action:AccountWriteAction){host.dispatch(DesktopCommand.AccountWrite(action))}
    fun token()=host.accounts.token.value
    fun playlist():String {val id=UUID.randomUUID().toString();SqliteLibraryRepository(File(directory,"library")).use{PlaylistImportRepository(it).save("guest",id,"Device mix",listOf("fx000000001","fx000000002","fx000000001").map{v->TrackRecord("guest","youtube:$v",v,sourceKind="youtube")})};return id}
    override fun close(){host.close()}
 }
 @Test fun optimisticLikeSuccessAndFailedUnlikeRestoreTheConfirmedState():Unit=runBlocking{
    // The notice that the one song has nothing after it comes at its own time, and took the place of the like's answer.
    Fixture().use{f->f.host.dispatch(DesktopCommand.PlayTrack(song));waitFor{f.host.snapshot.notificationMessage==NO_MORE_RECOMMENDATIONS};f.signIn();waitFor{f.host.snapshot.accountLikes["fx000000001"]==false};val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();f.fake.beforeRate={entered.complete(Unit);release.await()}
        f.act(AccountWriteAction.Like(song,true,f.token()));assertEquals(true,f.host.snapshot.accountLikes["fx000000001"]);assertTrue(f.host.snapshot.isCurrentTrackSaved);entered.await();assertTrue(f.fake.ratings.isEmpty())
        release.complete(Unit);waitFor{f.host.snapshot.notificationMessage=="Liked on YouTube Music"};assertEquals(true,f.fake.ratings["fx000000001"])
        val rejectedEntered=CompletableDeferred<Unit>();val rejectedRelease=CompletableDeferred<Unit>();f.fake.beforeRate={rejectedEntered.complete(Unit);rejectedRelease.await()};f.fake.rejectLikes=true
        f.act(AccountWriteAction.Like(song,false,f.token()));rejectedEntered.await();assertEquals(false,f.host.snapshot.accountLikes["fx000000001"]);rejectedRelease.complete(Unit)
        waitFor{f.host.snapshot.accountLikes["fx000000001"]==true&&f.host.snapshot.notificationMessage.orEmpty().contains("could not confirm")};assertEquals(true,f.fake.ratings["fx000000001"])
        f.fake.beforeRate={};f.fake.rejectLikes=false;f.act(AccountWriteAction.Like(song,false,f.token()));waitFor{f.host.snapshot.notificationMessage=="Like removed on YouTube Music"};assertEquals(false,f.host.snapshot.accountLikes["fx000000001"]);assertEquals(false,f.fake.ratings["fx000000001"])
    }
 }
 @Test fun aNewerFailedIntentRollsBackToTheOlderAcknowledgementNotAnOptimisticGuess():Unit=runBlocking{
    Fixture().use{f->f.signIn();val first=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();var number=0
        f.fake.beforeRate={number++;if(number==1){first.complete(Unit);release.await()}else f.fake.rejectLikes=true}
        f.act(AccountWriteAction.Like(song,true,f.token()));first.await();f.act(AccountWriteAction.Like(song,false,f.token()));assertEquals(false,f.host.snapshot.accountLikes["fx000000001"])
        release.complete(Unit);waitFor{f.fake.sends.size==2&&f.host.snapshot.accountLikes["fx000000001"]==true};assertEquals(true,f.fake.ratings["fx000000001"])
    }
 }
 @Test fun signedOutLikeIsLocalAndAStaleAccountGestureNeverWrites():Unit=runBlocking{
    Fixture().use{f->f.host.dispatch(DesktopCommand.ToggleSavedTrack(song));assertTrue(f.fake.sends.isEmpty());assertTrue(f.requestedOwners.isEmpty())
        SqliteLibraryRepository(File(f.directory,"library")).use{assertTrue(PlaylistRepository(it).isSaved(song.id))}
        f.signIn("A");val old=f.token();f.signIn("B");f.act(AccountWriteAction.Like(song,true,old));delay(50)
        assertTrue(f.fake.sends.isEmpty());assertTrue(f.host.snapshot.accountLikes.isEmpty());assertEquals(musicScopeFor("B"),f.token().scope)
    }
 }
 @Test fun accountChangeDropsAnInFlightOptimisticLikeAndItsLateAnswer():Unit=runBlocking{
    Fixture().use{f->f.signIn("A");val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();f.fake.beforeRate={entered.complete(Unit);withContext(NonCancellable){release.await()}}
        f.act(AccountWriteAction.Like(song,true,f.token()));entered.await();f.signIn("B");release.complete(Unit);delay(100)
        assertTrue(f.host.snapshot.accountLikes.isEmpty());assertEquals(listOf(musicScopeFor("A")),f.requestedOwners.toList())
    }
 }
 @Test fun aPrivateSourceCannotBeFlattenedIntoTheSharedLocalOwner():Unit=runBlocking{
    Fixture().use{f->f.signIn();val id=SqliteLibraryRepository(File(f.directory,"library")).use{PlaylistRepository(it).create("local","Local target")}
        f.host.dispatch(DesktopCommand.AddToPlaylist(id,song.copy(scope=f.token().scope)))
        SqliteLibraryRepository(File(f.directory,"library")).use{assertEquals(0L,PlaylistRepository(it).count("local",id))}
        assertTrue(f.fake.additions.isEmpty());assertTrue(f.host.snapshot.notificationMessage.orEmpty().contains("owning account"))
    }
 }
 @Test fun selectionPickerAddsOnlyNewRecordingsAndReportsBothCounts():Unit=runBlocking{
    Fixture().use{f->f.signIn();f.fake.lists["VLdest"]=mutableListOf("fx000000001")
        val second=song.copy(id="youtube:fx000000002");f.act(AccountWriteAction.Playlists(listOf(song,second,second),f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.Playlists}
        assertTrue(f.fake.additions.isEmpty());f.act(AccountWriteAction.Add("VLdest",f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.Result}
        assertEquals(listOf("fx000000001","fx000000002"),f.fake.lists["VLdest"]?.toList());assertTrue(f.host.snapshot.accountWrite.message.orEmpty().contains("1 added; 2 already"))
    }
 }
 @Test fun confirmedGuestCopyResumesAfterHostRestartWithoutCreatingAnotherPlaylist():Unit=runBlocking{
    val directory=temporary.newFolder();val vault=FakeMusicVault();val fake=FakeAccountMutations().apply{rejectAddAt=2};var id=""
    Fixture(directory,vault,fake).use{f->f.signIn();id=f.playlist();f.act(AccountWriteAction.Sources(f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.Sources};assertTrue(f.host.snapshot.accountWrite.sources.any{it.scope=="guest"&&it.id==id})
        f.act(AccountWriteAction.Copy("guest",id,f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.ConfirmCopy};assertEquals(0,fake.made)
        f.act(AccountWriteAction.ConfirmCopy(f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.Result};assertEquals(1,fake.made);assertEquals(1,fake.additions.size)
    }
    fake.rejectAddAt=null
    Fixture(directory,vault,fake).use{f->waitFor{f.host.snapshot.accountState is AccountState.SignedIn&&f.host.snapshot.accountToken==f.token()};f.act(AccountWriteAction.Copy("guest",id,f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.ConfirmCopy};assertEquals(1,fake.made)
        f.act(AccountWriteAction.ConfirmCopy(f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.Result};assertEquals(1,fake.made);assertEquals(listOf("fx000000001","fx000000002","fx000000001"),fake.lists["VLPLcreated1"]?.toList())
    }
 }
 @Test fun unconfirmedCreateCanUseAnExplicitlyChosenExistingPlaylistOnlyAfterAnotherConfirmation():Unit=runBlocking{
    Fixture().use{f->f.signIn();val id=f.playlist();f.fake.unknownCreates=true
        f.act(AccountWriteAction.Copy("guest",id,f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.ConfirmCopy};f.act(AccountWriteAction.ConfirmCopy(f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.Result};assertEquals(1,f.fake.made)
        f.act(AccountWriteAction.ChooseExisting(f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.Playlists};f.act(AccountWriteAction.UseExisting("VLdest",f.token()));assertEquals(AccountWritePhase.ConfirmCopy,f.host.snapshot.accountWrite.phase);assertTrue(f.fake.additions.isEmpty())
        assertEquals("Destination",f.host.snapshot.accountWrite.copy?.targetTitle);assertEquals("Fixture listener",f.host.snapshot.accountWrite.accountName)
        f.act(AccountWriteAction.ConfirmCopy(f.token()));waitFor{f.host.snapshot.accountWrite.phase==AccountWritePhase.Result};assertEquals(1,f.fake.made);assertEquals(3,f.fake.additions.size)
    }
 }
}
