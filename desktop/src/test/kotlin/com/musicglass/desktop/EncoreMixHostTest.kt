package com.musicglass.desktop

import com.musicglass.data.*
import com.musicglass.data.encore.*
import java.time.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.Rule
import kotlin.test.*

class EncoreMixHostTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    private val artist="UCabcdefghijklmnopqrstuv"
    private fun seed(dir:java.io.File,owner:String=Scopes.GUEST){
        SqliteLibraryRepository(java.io.File(dir,"library")).use{store->
            store.setPrivacy(owner,PrivacyPreferences(retentionDays=0))
            val history=HistoryRepository(store)
            val at=LocalDate.now().minusDays(2).atTime(9,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            (1..10).forEach{n->val key="youtube:mix%08d".format(n)
                store.upsert(TrackRecord(owner,key,"Mix song $n","Band",sourceKind="youtube",artistId=artist))
                repeat(2){i->store.transaction{repeat(36){part->history.record(ListeningSpan(owner,"$n-$i-$part","$n-$i",key,at+part*5000,5000))}}}
            }
            // Device files and episodes are not queued by Android's mix feature, even with plenty of plays.
            store.upsert(TrackRecord(owner,"yt:legacy00001","Legacy unresolved ID","Band",sourceKind="youtube"))
            store.upsert(TrackRecord(owner,"local-file","Device file","Band",sourceKind="local"))
            store.upsert(TrackRecord(owner,"youtube:talk0000001","Talk","Speaker",sourceKind="youtube",isEpisode=true))
            repeat(5){i->listOf("local-file","youtube:talk0000001","yt:legacy00001").forEach{key->store.transaction{repeat(36){part->history.record(ListeningSpan(owner,"$key-$i-$part","$key-$i",key,at+part*5000,5000))}}}}
        }
    }
    private suspend fun waitFor(condition:()->Boolean){withTimeout(20000){while(!condition())delay(10)}}
    @Test fun homeMixesRespectCurrentSongAndArtistBlocksImmediately():Unit=runBlocking{
        val dir=kotlin.io.path.createTempDirectory("riff-mix-host-").toFile()
        try{seed(dir);val host=hosts.create(directory=dir,enableDataLayer=true)
            host.awaitIdle().get(20,TimeUnit.SECONDS);host.dispatch(DesktopCommand.LoadEncoreMixes)
            waitFor{host.snapshot.encoreMixes.isNotEmpty()}
            assertTrue(host.snapshot.encoreMixes.flatMap{it.tracks}.all{it.id.startsWith("youtube:mix")&&!it.isEpisode})
            val first=host.snapshot.encoreMixes.first().tracks.first();val token=host.accounts.token.value
            host.dispatch(DesktopCommand.SetNeverPlay(NeverPlayEntry(neverPlayVideoId(first)!!,false,first.title),true,token))
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertTrue(host.snapshot.encoreMixes.flatMap{it.tracks}.none{it.id==first.id})
            host.dispatch(DesktopCommand.SetNeverPlay(NeverPlayEntry(artist,true,"Band"),true,token));host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertTrue(host.snapshot.encoreMixes.isEmpty())
            host.close()
        }finally{dir.deleteRecursively()}
    }
    @Test fun clearHistoryRetiresTheVisibleShelfAndCachedLists():Unit=runBlocking{
        val dir=kotlin.io.path.createTempDirectory("riff-mix-clear-").toFile()
        try{seed(dir);val host=hosts.create(directory=dir,enableDataLayer=true)
            host.awaitIdle().get(20,TimeUnit.SECONDS);host.dispatch(DesktopCommand.LoadEncoreMixes);waitFor{host.snapshot.encoreMixes.isNotEmpty()}
            host.dispatch(DesktopCommand.ClearHistory);host.awaitIdle().get(20,TimeUnit.SECONDS);assertTrue(host.snapshot.encoreMixes.isEmpty())
            host.dispatch(DesktopCommand.LoadEncoreMixes);delay(500);assertTrue(host.snapshot.encoreMixes.isEmpty());host.close()
        }finally{dir.deleteRecursively()}
    }
    @Test fun accountChangesRetireGuestMixesAndRebuildForTheNewOwner():Unit=runBlocking{
        val dir=kotlin.io.path.createTempDirectory("riff-mix-owner-").toFile()
        try{seed(dir);val accountScope=musicScopeFor("mix-owner");seed(dir,accountScope)
            lateinit var runtime:DesktopAccountRuntime
            DesktopHost(directory=dir,audioBridge=testAudioBridge(dir),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=true,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)},
                accountRuntimeFactory={d,a,scope->runtime=DesktopAccountRuntime(d,a,scope,FakeMusicBrowser(),FakeMusicVault(),acceptingMusicProbe);runtime}).use{host->
                waitFor{host.snapshot.initialized&&host.snapshot.accountState==AccountState.SignedOut}
                host.dispatch(DesktopCommand.LoadEncoreMixes);waitFor{host.snapshot.encoreMixes.isNotEmpty()}
                assertTrue(host.snapshot.encoreMixes.flatMap{it.tracks}.all{it.scope==Scopes.GUEST})
                assertTrue(runtime.sessions.accept(fakeMusicSession("mix-owner")))
                waitFor{host.snapshot.encoreMixes.isNotEmpty()&&host.snapshot.encoreMixes.flatMap{it.tracks}.all{it.scope==accountScope}}
                runtime.signOut(host.accounts.token.value).join()
                waitFor{host.snapshot.encoreMixes.isNotEmpty()&&host.snapshot.encoreMixes.flatMap{it.tracks}.all{it.scope==Scopes.GUEST}}
            }
        }finally{dir.deleteRecursively()}
    }
    @Test fun newListeningInvalidatesEmptyMixCacheAndPopulatesHomeMixes():Unit=runBlocking{
        val dir=kotlin.io.path.createTempDirectory("riff-mix-grow-").toFile()
        try{
            // Seed a single play first so historyStart is already non-null while mixes are still empty.
            SqliteLibraryRepository(java.io.File(dir,"library")).use{store->
                store.setPrivacy(Scopes.GUEST,PrivacyPreferences(retentionDays=0))
                val history=HistoryRepository(store)
                val at=LocalDate.now().minusDays(2).atTime(9,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                store.upsert(TrackRecord(Scopes.GUEST,"youtube:mix00000001","Mix song 1","Band",sourceKind="youtube",artistId=artist))
                history.record(ListeningSpan(Scopes.GUEST,"seed-1","seed-occ-1","youtube:mix00000001",at,5000))
            }
            val host=hosts.create(directory=dir,enableDataLayer=true)
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.LoadEncoreMixes)
            delay(300)
            assertTrue(host.snapshot.encoreMixes.isEmpty())
            // Now record enough listening to qualify for On Repeat without changing historyStart or history_epoch.
            seed(dir,Scopes.GUEST)
            host.dispatch(DesktopCommand.LoadEncoreMixes)
            waitFor{host.snapshot.encoreMixes.any{it.kind==MixKind.OnRepeat}}
            host.close()
        }finally{dir.deleteRecursively()}
    }
    @Test fun signedInEncoreObservesAccountPlaysHistoryAndTracks():Unit=runBlocking{
        val dir=kotlin.io.path.createTempDirectory("riff-encore-signedin-").toFile()
        try{
            val accountScope=musicScopeFor("encore-owner")
            seed(dir,accountScope)
            lateinit var runtime:DesktopAccountRuntime
            DesktopHost(directory=dir,audioBridge=testAudioBridge(dir),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=true,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)},
                accountRuntimeFactory={d,a,scope->runtime=DesktopAccountRuntime(d,a,scope,FakeMusicBrowser(),FakeMusicVault(),acceptingMusicProbe);runtime}).use{host->
                waitFor{host.snapshot.initialized&&host.snapshot.accountState==AccountState.SignedOut}
                val period=EncorePeriod.containing(EncoreRange.All,LocalDate.now(),EncorePeriod.firstDayOfWeek(),LocalDate.now().minusDays(30))
                assertTrue(host.observeEncore(period).filterNotNull().first().empty)
                assertTrue(runtime.sessions.accept(fakeMusicSession("encore-owner")))
                waitFor{host.snapshot.accountToken?.scope==accountScope}
                val summary=withTimeout(15000){host.observeEncore(period).filterNotNull().first{!it.empty}}
                assertTrue(summary.plays>=20,"Expected signed-in Encore plays, got ${summary.plays}")
                assertTrue(summary.songs>=10,"Expected signed-in Encore songs, got ${summary.songs}")
                assertEquals(accountScope,host.encoreTrack("youtube:mix00000001")?.scope)
                assertNotNull(host.encoreHistory(EncoreKind.SONG,"youtube:mix00000001"))
                waitFor{(host.snapshot.encore?.plays?:0L)>=20L}
            }
        }finally{dir.deleteRecursively()}
    }

}
