package com.musicglass.desktop

import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Feature 26 (undo removals): one timed notice per removal, its Undo tied to its own message. */
class Feature26UndoTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    private fun waitFor(test:()->Boolean){val until=System.nanoTime()+10_000_000_000L;while(!test()){check(System.nanoTime()<until){"Condition not reached"};Thread.sleep(5)}}

    @Test fun aQueueRemovalOffersUndoInTheSharedNoticeAndStandsWhenItGoes() {
        val host=hosts.create();val removed=host.snapshot.queueEntries[1]
        host.dispatch(DesktopCommand.RemoveQueueEntry(removed.queueId))
        assertEquals(REMOVED_FROM_QUEUE,host.snapshot.notificationMessage)
        var sent:DesktopCommand?=null
        assertNotNull(noticeUndo(host.snapshot){sent=it}).invoke()
        assertEquals(DesktopCommand.UndoQueueAction,sent)
        host.dispatch(DesktopCommand.DismissNotification())
        assertNull(host.snapshot.lastRemovedQueueItem,"the offer ends with its notice")
        assertTrue(host.snapshot.queueEntries.none{it.queueId==removed.queueId},"and the removal stands")
        assertNull(noticeUndo(host.snapshot){})
    }

    @Test fun undoPutsTheRowBackAndClearsTheNotice() {
        val host=hosts.create();val removed=host.snapshot.queueEntries[1]
        host.dispatch(DesktopCommand.RemoveQueueEntry(removed.queueId))
        host.dispatch(DesktopCommand.UndoQueueAction)
        assertEquals(removed.queueId,host.snapshot.queueEntries[1].queueId)
        assertNull(host.snapshot.notificationMessage);assertNull(noticeUndo(host.snapshot){})
    }

    @Test fun aLaterUnrelatedNoticeCarriesNoUndo() {
        val offered=HostSnapshot(notificationMessage=PLAYLIST_UPDATED,undoMessage=PLAYLIST_UPDATED,playlistUndoAvailable=true)
        assertNotNull(noticeUndo(offered){})
        assertNull(noticeUndo(offered.copy(notificationMessage="Changing Windows audio output")){},"Undo would take back a removal this message does not name")
        val second=offered.copy(notificationMessage=REMOVED_FROM_QUEUE,undoMessage=REMOVED_FROM_QUEUE,lastRemovedQueueItem=0 to QueueEntry(song=FixtureTracks.all.first()))
        var sent:DesktopCommand?=null;noticeUndo(second.copy(playlistUndoAvailable=false)){sent=it}!!.invoke()
        assertEquals(DesktopCommand.UndoQueueAction,sent,"the newest removal's own Undo")
    }

    /** Desktop list K3: the older Undo used to answer the newer notice, so the playlist song came back instead. */
    @Test fun undoAnswersTheNoticeShownNotAnOlderOneStillWaiting() {
        val waiting=HostSnapshot(playlistUndoAvailable=true,djUndoAvailable=true,pendingDownloadRemoval="guest" to "a",
            lastRemovedQueueItem=0 to QueueEntry(song=FixtureTracks.all.first()),clearedSearches=listOf("old"))
        mapOf(REMOVED_FROM_QUEUE to DesktopCommand.UndoQueueAction,DOWNLOAD_REMOVED to DesktopCommand.UndoDownloadRemoval,PLAYLIST_UPDATED to DesktopCommand.UndoPlaylistEdit,PLAYLIST_DELETED to DesktopCommand.UndoPlaylistEdit,
            DJ_ORDER_APPLIED to DesktopCommand.Dj(DjAction.Undo),SEARCHES_CLEARED to DesktopCommand.UndoClearSearchHistory).forEach { (notice,expected)->
            var sent:DesktopCommand?=null;assertNotNull(noticeUndo(waiting.copy(notificationMessage=notice,undoMessage=notice)){sent=it},notice).invoke()
            assertEquals(expected,sent,notice)
        }
    }

    @Test fun clearingRecentSearchesCanBeUndone() {
        val host=hosts.create()
        listOf("first","second").forEach{host.dispatch(DesktopCommand.SubmitSearch(it))}
        waitFor{host.snapshot.recentSearches["guest"].orEmpty().size==2}
        val before=host.snapshot.recentSearches.getValue("guest")
        host.dispatch(DesktopCommand.ClearSearchHistory)
        assertTrue(host.snapshot.recentSearches["guest"].isNullOrEmpty())
        assertEquals(SEARCHES_CLEARED,host.snapshot.notificationMessage)
        var sent:DesktopCommand?=null;noticeUndo(host.snapshot){sent=it}!!.invoke()
        assertEquals(DesktopCommand.UndoClearSearchHistory,sent)
        host.dispatch(DesktopCommand.SubmitSearch("third"));waitFor{host.snapshot.recentSearches["guest"]?.firstOrNull()=="third"}
        host.dispatch(DesktopCommand.UndoClearSearchHistory)
        assertEquals(listOf("third")+before,host.snapshot.recentSearches["guest"],"put back after what was typed since")
        assertNull(host.snapshot.clearedSearches)
    }

    @Test fun clearingThenDismissingKeepsThemCleared() {
        val host=hosts.create()
        host.dispatch(DesktopCommand.SubmitSearch("gone"));waitFor{host.snapshot.recentSearches["guest"].orEmpty().isNotEmpty()}
        host.dispatch(DesktopCommand.ClearSearchHistory);host.dispatch(DesktopCommand.DismissNotification())
        host.dispatch(DesktopCommand.UndoClearSearchHistory)
        assertTrue(host.snapshot.recentSearches["guest"].isNullOrEmpty())
    }
}
