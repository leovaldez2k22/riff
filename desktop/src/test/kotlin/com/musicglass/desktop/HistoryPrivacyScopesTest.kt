package com.musicglass.desktop

import com.musicglass.data.*
import org.junit.Test
import java.io.File
import kotlin.test.*

/**
 * Owner, 23 November 2026: Settings' listening-history choices reach every scope, signed-in accounts included, as on
 * the phone. Before, they reached only `local` and `guest`, so an account's plays kept the defaults (saved, 90 days)
 * and were never cleared or pruned by the owner's choice.
 */
class HistoryPrivacyScopesTest {
    private val account="account_fixture1"
    private val day=86_400_000L
    private fun track(scope:String,id:String)=TrackRecord(scope,id,"Song $id","Artist",durationMs=200_000,sourceKind="youtube")
    private fun span(scope:String,id:String,at:Long)=ListeningSpan(scope,"span-$scope-$id-$at","event-$scope-$id-$at",id,at,5000)
    /** Plays kept for [scope]: each fixture play is one 5 s span. */
    private fun spans(history:HistoryRepository,scope:String)=history.summary(scope).plays.toLong()

    private fun withLibrary(before:(SqliteLibraryRepository,HistoryRepository)->Unit={_,_->},test:(DesktopLibraryController)->Unit){
        val directory=kotlin.io.path.createTempDirectory("riff-history-scopes-").toFile()
        SqliteLibraryRepository(File(directory,"library")).let{store->before(store,HistoryRepository(store));(store as? AutoCloseable)?.close()}
        val bridge=testAudioBridge(directory)
        try{DesktopLibraryController(directory,bridge,{},{}).use(test)}finally{bridge.close();directory.deleteRecursively()}
    }

    @Test fun anAccountTakesTheChosenSettingsAtStartAndItsOldPlaysArePruned()=withLibrary({store,history->
        val now=System.currentTimeMillis()
        store.setPrivacy(Scopes.LOCAL,PrivacyPreferences(retentionDays=30))
        store.upsert(track(account,"a"))
        history.record(span(account,"a",now-60*day))
        history.record(span(account,"a",now-day))
        assertEquals(2,spans(history,account))
        assertEquals(0,store.privacy(account).retentionDays,"kept for good by default")
    }){data->
        assertEquals(data.store.privacy(Scopes.LOCAL),data.store.privacy(account))
        assertEquals(30,data.store.privacy(account).retentionDays)
        // Lag audit (11 December 2026, 032bf89b): the start's retention pass runs on the library's own thread, so
        // wait for it rather than expect the prune to be done when the controller returns.
        val deadline=System.currentTimeMillis()+10_000
        while(spans(data.history,account)!=1L&&System.currentTimeMillis()<deadline)Thread.sleep(20)
        assertEquals(1,spans(data.history,account))
        assertTrue(account in data.history.scopes())
    }

    @Test fun aStoredNinetyDaysDeletesNothingUntilTheListenerAnswers() {
        fun oldPlay(history:HistoryRepository,store:SqliteLibraryRepository){store.upsert(track(account,"o"));history.record(span(account,"o",System.currentTimeMillis()-200*day))}
        withLibrary({store,history->store.setPrivacy(Scopes.LOCAL,PrivacyPreferences(retentionDays=OLD_HISTORY_DAYS));oldPlay(history,store)}){data->
            assertTrue(data.historyChoicePending)
            data.history.scopes().forEach(data.history::retain)
            assertEquals(1,spans(data.history,account),"the old play waits for the answer")
            data.setHistoryPrivacy(data.store.privacy(Scopes.LOCAL).copy(retentionDays=OLD_HISTORY_DAYS))
            assertFalse(data.historyChoicePending)
            assertEquals(0,spans(data.history,account),"90 days was the answer")
        }
        withLibrary({store,history->store.setPrivacy(Scopes.LOCAL,PrivacyPreferences(retentionDays=30));oldPlay(history,store)}){data->
            assertFalse(data.historyChoicePending,"30 days was never a default")
        }
        withLibrary({store,history->oldPlay(history,store)}){data->
            assertFalse(data.historyChoicePending);data.history.scopes().forEach(data.history::retain)
            assertEquals(1,spans(data.history,account),"nothing stored: kept for good")
        }
    }

    @Test fun historyOffAndClearHistoryReachAnAccountsPlays()=withLibrary{data->
        val now=System.currentTimeMillis()
        data.store.upsert(track(account,"b"))
        data.history.record(span(account,"b",now-1000))
        assertEquals(1,spans(data.history,account))
        data.setHistoryPrivacy(PrivacyPreferences(saveHistory=false,retentionDays=365))
        assertFalse(data.store.privacy(account).saveHistory)
        assertEquals(365,data.store.privacy(account).retentionDays)
        data.history.record(span(account,"b",now),data.history.epoch(account))
        assertEquals(1,spans(data.history,account),"history is off for the account too")
        data.clearHistory()
        assertEquals(0,spans(data.history,account))
        assertEquals(0,spans(data.history,Scopes.LOCAL))
    }

    @Test fun shorterRetentionPrunesEveryScopeAtOnce()=withLibrary{data->
        val now=System.currentTimeMillis()
        for(scope in listOf(Scopes.LOCAL,Scopes.GUEST,account)){data.store.upsert(track(scope,"c"));data.history.record(span(scope,"c",now-45*day));data.history.record(span(scope,"c",now-day))}
        data.setHistoryPrivacy(PrivacyPreferences(retentionDays=30))
        for(scope in listOf(Scopes.LOCAL,Scopes.GUEST,account))assertEquals(1,spans(data.history,scope),scope)
        assertEquals(24L*60*60*1000,HISTORY_RETAIN_EVERY_MS)
    }
}
