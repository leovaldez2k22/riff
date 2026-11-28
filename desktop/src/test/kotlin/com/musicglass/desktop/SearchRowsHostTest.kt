package com.musicglass.desktop

import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** R3.19: a search keeps its rows while the next one runs, and clears them when they no longer belong. */
class SearchRowsHostTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()

    private fun song(title:String)=FixtureTracks.cinnamonGirl.copy(id="youtube:${title.padEnd(11,'x').take(11)}",title=title)

    private fun host(gate:CompletableDeferred<Unit>?=null,provider:(suspend (String)->List<SongItem>)?=null):DesktopHost {
        val directory=kotlin.io.path.createTempDirectory("riff-search-").toFile()
        return DesktopHost(directory=directory,audioBridge=testAudioBridge(directory),executor=Executor{it.run()},audioExecutor=Executor{it.run()},
            initialState=HostSnapshot(searchSuggestionsEnabled=false),enableDataLayer=false,describeSource={key,_->DurableAudioSource.Provider(key)},
            searchProvider=provider?:{q->if(q=="second")gate!!.await();listOf(song(q))})
    }
    private fun await(what:String,condition:()->Boolean) {
        val end=System.nanoTime()+20_000_000_000
        while(!condition()){check(System.nanoTime()<end){"Timed out: $what"};Thread.sleep(10)}
    }
    private fun context(host:DesktopHost)=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext

    @Test fun typingASecondQueryKeepsTheFirstRowsUntilItsAnswerArrives() {
        val gate=CompletableDeferred<Unit>()
        host(gate).use{h->
            h.awaitIdle().get(20,TimeUnit.SECONDS)
            h.dispatch(DesktopCommand.SetSearchQuery("first"))
            await("the first answer"){h.snapshot.searchResults.any{it.title=="first"}&&!h.snapshot.searchUpdating}
            h.dispatch(DesktopCommand.SetSearchQuery("second"))
            assertTrue(h.snapshot.searchUpdating,"the second search is running")
            assertTrue(h.snapshot.searchResults.any{it.title=="first"},"the first query's rows stay while it runs")
            gate.complete(Unit)
            await("the second answer"){h.snapshot.searchResults.any{it.title=="second"}&&!h.snapshot.searchUpdating}
            assertTrue(h.snapshot.searchResults.none{it.title=="first"},"the old rows go with the answer")
        }
    }

    @Test fun aBlankQueryClearsTheRows() {
        host().use{h->
            h.awaitIdle().get(20,TimeUnit.SECONDS)
            h.dispatch(DesktopCommand.SetSearchQuery("first"))
            await("the answer"){h.snapshot.searchResults.any{it.title=="first"}&&!h.snapshot.searchUpdating}
            h.dispatch(DesktopCommand.SetSearchQuery(""))
            assertTrue(h.snapshot.searchResults.isEmpty());assertFalse(h.snapshot.searchUpdating)
        }
    }

    @Test fun rowsFoundUnderAnotherAccountAreNotKept() {
        host().use{h->
            h.awaitIdle().get(20,TimeUnit.SECONDS)
            h.dispatch(DesktopCommand.SetSearchQuery("first"))
            await("the answer"){h.snapshot.searchResults.any{it.title=="first"}&&!h.snapshot.searchUpdating}
            val c=context(h)
            c.mutableState.value=c.snapshot.copy(searchOwner="account_elsewhere")
            h.dispatch(DesktopCommand.SetSearchQuery("third"))
            assertTrue(h.snapshot.searchResults.isEmpty(),"another owner's rows would be wrong, not merely old")
        }
    }
}
