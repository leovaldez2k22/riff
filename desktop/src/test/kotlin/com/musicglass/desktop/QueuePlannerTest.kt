package com.musicglass.desktop

import kotlin.test.*

/**
 * PLAN.md Task 2.9: one row per user action. Entries are `a`..`f`; each plays the song of the same letter unless a
 * row says otherwise (`a2` is a second occurrence of song `a`).
 */
class QueuePlannerTest {
    private fun view(vararg ids: String, current: String? = ids.firstOrNull(), positionMs: Long = 0, songs: Map<String, String> = emptyMap(), engine: EngineQueue = EngineQueue.Loaded) =
        QueueView(ids.toList(), current, positionMs, ids.associateWith { songs[it] ?: "song-${it.take(1)}" }, engine)

    private fun plan(old: QueueView, new: QueueView, sourcesChanged: Boolean = false) = planAudio(old, new, sourcesChanged)
    private val abc = view("a", "b", "c", "d", current = "b")

    // --- Edits around the current entry: a patch ---

    @Test fun playNext() = assertEquals(AudioPlan.Patch(listOf("a", "b", "e", "c", "d"), "b", listOf("e")), plan(abc, view("a", "b", "e", "c", "d", current = "b")))
    @Test fun addToEnd() = assertEquals(AudioPlan.Patch(listOf("a", "b", "c", "d", "e"), "b", listOf("e")), plan(abc, view("a", "b", "c", "d", "e", current = "b")))
    @Test fun addSeveral() = assertEquals(AudioPlan.Patch(listOf("a", "b", "e", "f", "c", "d"), "b", listOf("e", "f")), plan(abc, view("a", "b", "e", "f", "c", "d", current = "b")))
    @Test fun removeEarlier() = assertEquals(AudioPlan.Patch(listOf("b", "c", "d"), "b"), plan(abc, view("b", "c", "d", current = "b")))
    @Test fun removeNext() = assertEquals(AudioPlan.Patch(listOf("a", "b", "d"), "b"), plan(abc, view("a", "b", "d", current = "b")))
    @Test fun reorderLater() = assertEquals(AudioPlan.Patch(listOf("a", "b", "d", "c"), "b"), plan(abc, view("a", "b", "d", "c", current = "b")))
    @Test fun moveCurrent() = assertEquals(AudioPlan.Patch(listOf("b", "a", "c", "d"), "b"), plan(abc, view("b", "a", "c", "d", current = "b")))
    @Test fun shuffle() = assertEquals(AudioPlan.Patch(listOf("b", "d", "a", "c"), "b"), plan(abc, view("b", "d", "a", "c", current = "b")))

    @Test fun undoRestoresTheEarlierList() =
        // Undo brings c back under its old entry id. It is new to the list the engine has, so it is prepared again.
        assertEquals(AudioPlan.Patch(listOf("a", "b", "c", "d"), "b", listOf("c")), plan(view("a", "b", "d", current = "b"), abc))

    // --- Moving the current entry on an unchanged list: a select ---

    @Test fun nextTrack() = assertEquals(AudioPlan.Select("c", 0), plan(abc, view("a", "b", "c", "d", current = "c")))
    @Test fun previousTrack() = assertEquals(AudioPlan.Select("a", 0), plan(abc, view("a", "b", "c", "d", current = "a")))
    @Test fun pickAnEntry() = assertEquals(AudioPlan.Select("d", 0), plan(abc, view("a", "b", "c", "d", current = "d")))
    @Test fun pickWithAPosition() = assertEquals(AudioPlan.Select("d", 42_000), plan(abc, view("a", "b", "c", "d", current = "d", positionMs = 42_000)))
    @Test fun restartingTheCurrentEntryIsASeekNotAQueueChange() = assertEquals(AudioPlan.None, plan(abc, view("a", "b", "c", "d", current = "b", positionMs = 0)))
    @Test fun unchanged() = assertEquals(AudioPlan.None, plan(abc, abc))

    // --- Both: a patch, then a select ---

    @Test fun removeTheCurrentEntry() = assertEquals(
        AudioPlan.PatchThenSelect(AudioPlan.Patch(listOf("a", "c", "d"), "c"), AudioPlan.Select("c", 0)),
        plan(abc, view("a", "c", "d", current = "c")))

    @Test fun removeTheCurrentLastEntry() = assertEquals(
        AudioPlan.PatchThenSelect(AudioPlan.Patch(listOf("a", "b", "c"), "c"), AudioPlan.Select("c", 0)),
        plan(view("a", "b", "c", "d", current = "d"), view("a", "b", "c", current = "c")))

    @Test fun playNowAddsAndSelects() = assertEquals(
        AudioPlan.PatchThenSelect(AudioPlan.Patch(listOf("a", "b", "e", "c", "d"), "e", listOf("e")), AudioPlan.Select("e", 0)),
        plan(abc, view("a", "b", "e", "c", "d", current = "e")))

    @Test fun replaceTheQueueWithAnAlbum() {
        // Every entry is new, but the engine has a queue: still a patch and a select, not a reload.
        val album = view("x1", "x2", "x3", current = "x1", songs = mapOf("x1" to "song-x1", "x2" to "song-x2", "x3" to "song-x3"))
        assertEquals(AudioPlan.PatchThenSelect(AudioPlan.Patch(listOf("x1", "x2", "x3"), "x1", listOf("x1", "x2", "x3")), AudioPlan.Select("x1", 0)), plan(abc, album))
    }

    // --- Duplicate songs (several entries, one recording) ---

    @Test fun duplicateSongsAreDistinctEntries() {
        val songs = mapOf("a2" to "song-a", "a3" to "song-a")
        val old = view("a", "b", "a2", "c", current = "a2", songs = songs)
        // Remove the earlier copy of the playing song and add a third copy next: a patch, current stays a2.
        assertEquals(AudioPlan.Patch(listOf("b", "a2", "a3", "c"), "a2", listOf("a3")), plan(old, view("b", "a2", "a3", "c", current = "a2", songs = songs)))
        // Moving to the other copy is a select of that entry, though the song is the same.
        assertEquals(AudioPlan.Select("a", 0), plan(old, view("a", "b", "a2", "c", current = "a", songs = songs)))
    }

    @Test fun duplicateEntryIdsReload() = assertEquals(AudioPlan.Reload(ReloadReason.DUPLICATE_ENTRY_IDS), plan(abc, view("a", "b", "b", "c", current = "b")))

    // --- Sources ---

    @Test fun aChangedSourceOfTheCurrentEntryReloads() {
        assertEquals(AudioPlan.Reload(ReloadReason.CURRENT_SOURCE_CHANGED), plan(abc, view("a", "b", "c", "d", current = "b", songs = mapOf("b" to "song-b-hq"))))
        assertEquals(AudioPlan.Reload(ReloadReason.CURRENT_SOURCE_CHANGED), plan(abc, abc, sourcesChanged = true))
    }

    @Test fun aChangedSourceOfAnotherEntryIsPreparedNotReloaded() =
        assertEquals(AudioPlan.Patch(listOf("a", "b", "c", "d"), "b", listOf("c")), plan(abc, view("a", "b", "c", "d", current = "b", songs = mapOf("c" to "song-c-local"))))

    @Test fun sourcesChangedOnlyConcernsAStayingCurrentEntry() =
        // The flag is about the current entry; when the current entry changes the new one is opened fresh anyway.
        assertEquals(AudioPlan.Select("c", 0), plan(abc, view("a", "b", "c", "d", current = "c"), sourcesChanged = true))

    // --- Empty queues, cold start, worker restart ---

    @Test fun clearingTheQueueReloads() = assertEquals(AudioPlan.Reload(ReloadReason.QUEUE_CLEARED), plan(abc, view()))
    @Test fun anEmptyQueueStaysEmpty() = assertEquals(AudioPlan.None, plan(view(), view()))
    @Test fun fillingAnEmptyQueueIsAStart() = assertEquals(AudioPlan.Reload(ReloadReason.COLD_START), plan(view(), view("a", "b")))
    @Test fun coldStart() = assertEquals(AudioPlan.Reload(ReloadReason.COLD_START), plan(view(engine = EngineQueue.Cold), view("a", "b")))
    @Test fun coldStartEvenWithTheSameQueue() = assertEquals(AudioPlan.Reload(ReloadReason.COLD_START), plan(abc.copy(engine = EngineQueue.Cold), abc))
    @Test fun workerRestart() = assertEquals(AudioPlan.Reload(ReloadReason.WORKER_RESTART), plan(abc.copy(engine = EngineQueue.Restarted), abc))
    @Test fun aRestartedWorkerWithAnEmptyQueueStillLoadsTheEmptyQueue() = assertEquals(AudioPlan.Reload(ReloadReason.QUEUE_CLEARED), plan(view(engine = EngineQueue.Restarted), view()))

    @Test fun aQueueWithoutAValidCurrentEntryReloads() {
        assertEquals(AudioPlan.Reload(ReloadReason.NO_CURRENT_ENTRY), plan(abc, view("a", "b", current = null)))
        assertEquals(AudioPlan.Reload(ReloadReason.NO_CURRENT_ENTRY), plan(abc, view("a", "b", current = "z")))
    }

    // --- Size and purity ---

    @Test fun aFiveThousandEntryEditIsAPatch() {
        val ids = List(4_999) { "e$it" }
        val old = QueueView(ids, "e2000", 0, ids.associateWith { "s${it.hashCode() % 5}" })
        val new = old.copy(entryIds = ids.take(2001) + "e4999" + ids.drop(2001), sources = old.sources + ("e4999" to "s1"))
        val planned = assertIs<AudioPlan.Patch>(plan(old, new))
        assertEquals("e2000", planned.current); assertEquals(listOf("e4999"), planned.prepare); assertEquals(5_000, planned.ids.size)
    }

    @Test fun planningChangesNeitherInput() {
        val ids = mutableListOf("a", "b", "c")
        val old = QueueView(ids.toList(), "a", 0, mapOf("a" to "1", "b" to "2", "c" to "3"))
        val new = QueueView(ids, "a", 0, mapOf("a" to "1", "b" to "2", "c" to "3"))
        val first = plan(old, new.copy(entryIds = listOf("a", "c", "b")))
        assertEquals(first, plan(old, new.copy(entryIds = listOf("a", "c", "b"))))
        assertEquals(listOf("a", "b", "c"), ids)
    }

    @Test fun viewFromHostEntries() {
        // The same song twice, under two entry ids: one source key, two entries.
        val song = FixtureTracks.all.first()
        val entries = listOf(QueueEntry("q1", song), QueueEntry("q2", song))
        val built = QueueView.of(entries, "q2", 500)
        assertEquals(listOf("q1", "q2"), built.entryIds); assertEquals("q2", built.currentEntryId); assertEquals(500, built.positionMs)
        assertEquals(mapOf("q1" to song.playbackSource, "q2" to song.playbackSource), built.sources)
        assertEquals(EngineQueue.Loaded, built.engine)
    }
    @Test fun playNextSelectionIsOnePatchAfterTheExistingUserAddedRun(){
        val base=FixtureTracks.all.first()
        fun song(id:String)=base.copy(id="youtube:$id",scope="guest",sourcePath=null)
        val picks=listOf(song("songBBBBBBB"),song("songDDDDDDD"),song("songCCCCCCC"),song("songBBBBBBB"),song("songAAAAAAA"))
        val existing=listOf(QueueEntry("a",song("songAAAAAAA")),QueueEntry("u",song("manual00001")),QueueEntry("rest",song("rest0000001")))
        val batch=playNextSelection(picks,existing.map{it.song});assertEquals(2,batch.skipped)
        val order=QueueOrder();order.userAdded("u")
        val additions=batch.tracks.mapIndexed{i,t->QueueEntry("pick-$i",t)}
        val changed=existing.toMutableList().apply{addAll(order.nextSlot(existing.map{it.queueId},"a"),additions)}
        assertEquals(listOf("a","u","pick-0","pick-1","pick-2","rest"),changed.map{it.queueId})
        assertEquals(listOf("songBBBBBBB","songDDDDDDD","songCCCCCCC"),additions.map{it.song.id.removePrefix("youtube:")})
        assertEquals(AudioPlan.Patch(changed.map{it.queueId},"a",additions.map{it.queueId}),planAudio(QueueView.of(existing,"a"),QueueView.of(changed,"a"),false))
    }

}
