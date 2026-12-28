package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*

internal fun libraryCard(kind:AccountLibraryKind,title:String)=when(kind){
    AccountLibraryKind.Favorites,AccountLibraryKind.Songs->ProviderHomeCard(title,"Fixture artist",null,videoId="fx000000001",durationMs=120000)
    AccountLibraryKind.Playlists->ProviderHomeCard(title,"Fixture",null,browseId="VLfixtureList",kind=CatalogKind.Playlist)
    AccountLibraryKind.Albums->ProviderHomeCard(title,"Fixture",null,browseId="MPREb_fixtureAlbum",kind=CatalogKind.Album)
    AccountLibraryKind.Artists,AccountLibraryKind.Landing->ProviderHomeCard(title,"Fixture",null,browseId="UCfixtureArtist",kind=CatalogKind.Artist)
}
class ProviderLibraryHostTest {
 @get:Rule val temporary=TemporaryFolder()
 private suspend fun waitFor(condition:()->Boolean){withTimeout(20000){while(!condition())delay(10)}}
 private inner class Fixture(val directory:File=temporary.newFolder(),val vault:FakeMusicVault=FakeMusicVault(),probe: MusicSessionProbe = acceptingMusicProbe,gateway:suspend (DesktopCommand.BrowseProvider)->DesktopCatalogPage):AutoCloseable {
    lateinit var runtime:DesktopAccountRuntime
    val host=DesktopHost(directory=directory,audioBridge=testAudioBridge(directory),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=true,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway=gateway,
        accountRuntimeFactory={d,a,s->runtime=DesktopAccountRuntime(d,a,s,FakeMusicBrowser(),vault,probe,healthWait={});runtime})
    suspend fun signIn(id:String){assertTrue(runtime.sessions.accept(fakeMusicSession(id)))}
    fun page(kind:AccountLibraryKind)=host.snapshot.accountLibrary.pages[kind] as? PageState.Ready
    suspend fun complete(owner:String){waitFor{host.snapshot.accountLibrary.owner==owner&&!host.snapshot.accountLibrary.refreshing&&host.snapshot.accountLibrary.pages.size==AccountLibraryKind.entries.size}}
    fun saved(owner:String)=SqliteLibraryRepository(File(directory,"library")).use{ProviderLibraryCache(it).load(owner)}
    override fun close(){host.close()}
 }
 private fun kind(request:DesktopCommand.BrowseProvider)=AccountLibraryKind.entries.first{it.browseId==request.id}
 @Test fun signOutHidesRowsAndReconnectingShowsSavedRowsBeforeRefresh():Unit=runBlocking {
    val version=AtomicReference("before");val gate=AtomicReference<CompletableDeferred<Unit>?>(null);val calls=AtomicInteger()
    val reply = AtomicReference<MusicProbeResult>(MusicProbeResult.Accepted(fakeMusicProfile))
    Fixture(probe = MusicSessionProbe { reply.get() }){request->calls.incrementAndGet();gate.get()?.await();DesktopCatalogPage(listOf(libraryCard(kind(request),version.get())),null)}.use{f->
        f.signIn("owner-A");val owner=musicScopeFor("owner-A");f.host.dispatch(DesktopCommand.LoadAccountLibrary);f.complete(owner);assertEquals(AccountLibraryKind.entries.size,f.saved(owner)!!.rows.size)
        f.runtime.signOut(f.host.accounts.token.value).join();waitFor{f.host.snapshot.accountLibrary.owner==null};assertEquals(AccountLibraryKind.entries.size,f.saved(owner)!!.rows.size)
        val resume=CompletableDeferred<Unit>();gate.set(resume);version.set("after");f.signIn("owner-A")
        waitFor{f.page(AccountLibraryKind.Playlists)?.cached==true};assertEquals("before",f.page(AccountLibraryKind.Playlists)!!.items.single().title)
        resume.complete(Unit);f.complete(owner);assertEquals("after",f.page(AccountLibraryKind.Playlists)!!.items.single().title);assertEquals(AccountLibraryKind.entries.size,f.saved(owner)!!.rows.size)
        val beforeExpiry=calls.get();reply.set(MusicProbeResult.Refused);f.runtime.checkSession(f.host.accounts.token.value, forced = true).await();waitFor{!f.host.snapshot.accountLibrary.connected&&f.page(AccountLibraryKind.Playlists)?.cached==true&&!f.host.snapshot.accountLibrary.refreshing}
        assertEquals(owner,f.host.snapshot.accountLibrary.owner);assertEquals(beforeExpiry,calls.get())
    }
 }
 @Test fun firstPageIsShownWhileContinuationLoadsAndSwitchCancelsItsCommit():Unit=runBlocking {
    val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val a=musicScopeFor("A")
    Fixture{request->val k=kind(request);if(request.accountScope==a&&k==AccountLibraryKind.Favorites){
        if(request.cursor==null)DesktopCatalogPage(listOf(libraryCard(k,"A first")),"next")else{entered.complete(Unit);withContext(NonCancellable){release.await()};DesktopCatalogPage(listOf(libraryCard(k,"A late").copy(videoId="fx000000002")),null)}
    }else DesktopCatalogPage(listOf(libraryCard(k,"${request.accountScope} item")),null)}.use{f->
        f.signIn("A");f.host.dispatch(DesktopCommand.LoadAccountLibrary);entered.await();waitFor{f.page(AccountLibraryKind.Favorites)?.items?.singleOrNull()?.title=="A first"};f.host.snapshot.accountLibrary.let{assertTrue(it.refreshing,"refreshing ended early: message=${it.message} pages=${it.pages}")}
        f.signIn("B");val b=musicScopeFor("B");f.complete(b);release.complete(Unit);delay(100);assertEquals(b,f.host.snapshot.accountLibrary.owner);assertNull(f.saved(a));assertEquals(AccountLibraryKind.entries.size,f.saved(b)!!.rows.size)
    }
 }
 /** 29 December 2026: the account settles while the first load is under way, so a second one takes over half-way. */
 @Test fun aLoadThatTakesOverFillsWhatIsStillBlank():Unit=runBlocking {
    val asked=AtomicInteger();val release=CompletableDeferred<Unit>()
    Fixture{request->val k=kind(request);if(k==AccountLibraryKind.Favorites){
        if(request.cursor==null){if(asked.getAndIncrement()==0)release.await();DesktopCatalogPage(listOf(libraryCard(k,"First")),"next")}else{release.await();DesktopCatalogPage(listOf(libraryCard(k,"Late").copy(videoId="fx000000002")),null)}
    }else DesktopCatalogPage(listOf(libraryCard(k,"Item")),null)}.use{f->
        f.signIn("A");f.host.dispatch(DesktopCommand.LoadAccountLibrary);waitFor{asked.get()>0&&f.page(AccountLibraryKind.Artists)!=null};if(asked.get()==1)assertNull(f.page(AccountLibraryKind.Favorites))
        f.host.dispatch(DesktopCommand.RefreshAccountLibrary);waitFor{f.page(AccountLibraryKind.Favorites)?.items?.singleOrNull()?.title=="First"};assertTrue(f.host.snapshot.accountLibrary.refreshing)
        release.complete(Unit);f.complete(musicScopeFor("A"));assertEquals(2,f.page(AccountLibraryKind.Favorites)!!.items.size)
    }
 }
 @Test fun failedRefreshKeepsTheLastCompleteSnapshot():Unit=runBlocking {
    val fail=AtomicReference(false);val title=AtomicReference("before")
    Fixture{request->if(fail.get()&&kind(request)==AccountLibraryKind.Artists)throw java.io.IOException("fixture")
        DesktopCatalogPage(listOf(libraryCard(kind(request),title.get())),null)}.use{f->
        f.signIn("A");val owner=musicScopeFor("A");f.host.dispatch(DesktopCommand.LoadAccountLibrary);f.complete(owner);val before=f.saved(owner)!!
        fail.set(true);title.set("after");f.host.dispatch(DesktopCommand.RefreshAccountLibrary);waitFor{!f.host.snapshot.accountLibrary.refreshing&&f.host.snapshot.accountLibrary.message!=null}
        assertEquals(before,f.saved(owner));fail.set(false);f.host.dispatch(DesktopCommand.RefreshAccountLibrary);f.complete(owner);assertTrue(f.saved(owner)!!.rows.all{decodeLibraryCard(it.payload).title=="after"})
    }
 }
 @Test fun restartUsesTheSameOwnersSavedLibraryAndOldCollectionActionsAreRejected():Unit=runBlocking {
    val directory=temporary.newFolder();val vault=FakeMusicVault();val owner=musicScopeFor("A")
    val first=Fixture(directory,vault){request->DesktopCatalogPage(listOf(libraryCard(kind(request),"Saved")),null)}
    try{first.signIn("A");first.host.dispatch(DesktopCommand.LoadAccountLibrary);first.complete(owner)}finally{first.close()}
    val gate=CompletableDeferred<Unit>();val calls=AtomicInteger()
    Fixture(directory,vault){request->calls.incrementAndGet();gate.await();DesktopCatalogPage(listOf(libraryCard(kind(request),"Fresh")),null)}.use{f->
        waitFor{f.host.accounts.state.value is AccountState.SignedIn};f.host.dispatch(DesktopCommand.LoadAccountLibrary);waitFor{f.page(AccountLibraryKind.Playlists)?.cached==true};assertEquals("Saved",f.page(AccountLibraryKind.Playlists)!!.items.single().title)
        gate.complete(Unit);f.complete(owner);f.runtime.signOut(f.host.accounts.token.value).join();waitFor{f.host.snapshot.accountLibrary.owner==null};val count=calls.get()
        f.host.dispatch(DesktopCommand.BrowseProvider("VLfixtureList",accountScope=owner));assertIs<PageState.Failed>(f.host.snapshot.catalogPage);assertEquals(count,calls.get())
    }
 }
 @Test fun privateCollectionFailureDoesNotExposeTransportDetails():Unit=runBlocking {
    val marker="fake-private-transport-marker"
    Fixture{throw java.io.IOException(marker)}.use{f->
        f.signIn("A");f.host.dispatch(DesktopCommand.BrowseProvider("VLfixtureList",accountScope=musicScopeFor("A")));waitFor{f.host.snapshot.catalogPage is PageState.Failed}
        assertFalse(f.host.snapshot.toString().contains(marker));assertEquals("Account collection could not be loaded.",(f.host.snapshot.catalogPage as PageState.Failed).message)
    }
 }

}
