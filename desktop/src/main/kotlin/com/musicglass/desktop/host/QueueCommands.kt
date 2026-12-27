package com.musicglass.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** PLAN.md Task 3.6: queue edits (add, move, remove, undo, shuffle). Moved from `DesktopHost.handle` without a behaviour change. */
internal class QueueCommands(private val host: HostContext) {
    fun handle(command: DesktopCommand.Queue) {
        with(host) {
            when (command) {
                is DesktopCommand.Dj -> dj.handle(command.action)
                is DesktopCommand.QueueSelection -> {
                    if(!accounts.isCurrent(command.expected)){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Selection cleared: account changed");return}
                    require(command.tracks.size in 1..5000)
                    if(!keptApart(command.tracks))playNext(command.tracks.filter{it.scope in setOf("local","guest",command.expected.scope)},command.tracks.size)
                }
                // 23 December 2026: one song that cannot play, or a long list, refused the whole album with an error.
                is DesktopCommand.AddTracksToQueue -> if(!keptApart(command.tracks))playNext(command.tracks,command.tracks.size)
                is DesktopCommand.AddTrackToQueue -> {
                    require(command.track.available)
                    if(keptApart(listOf(command.track)))return
                    val entries=snapshot.queueEntries
                    val current=entries.indexOfFirst{it.queueId==snapshot.asPresented().currentEntryId}
                    when(enqueueOutcome(entries,current,command.track)) {
                        EnqueueOutcome.Added -> {
                            addUserEntry(QueueEntry(song=command.track))
                            mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=enqueueNotice(EnqueueOutcome.Added))
                        }
                        EnqueueOutcome.Playing -> mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=enqueueNotice(EnqueueOutcome.Playing))
                        EnqueueOutcome.MovedNext -> {
                            val existing=entries.indexOfFirst{sameRecording(it,command.track)}
                            val target=checkNotNull(playNextIndex(existing,current))
                            val list=entries.toMutableList()
                            // Kept identity: the user's own pick now, not a recommendation passed over when it can't play.
                            val moved=list.removeAt(existing).copy(automatic=false)
                            list.add(target,moved)
                            commitQueue(list)
                            queueOrder.userAdded(moved.queueId)
                            mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=enqueueNotice(EnqueueOutcome.MovedNext))
                        }
                    }
                }
                DesktopCommand.RefreshSuggestions -> radioContinuation.refresh()
                DesktopCommand.ExtendRadio -> radioContinuation.extendOnDemand()
                is DesktopCommand.AddFileToQueue -> addFile(command.file, FilePlace.End)
                is DesktopCommand.PlayFile -> {
                    // Windows starts Riff once per selected file: files that arrive together play in that order.
                    val now = System.nanoTime();val together = lastFileAt != 0L && now - lastFileAt < FILES_TOGETHER_NS;lastFileAt = now
                    addFile(command.file, if (together) FilePlace.AfterOpened else FilePlace.Now)
                }
                is DesktopCommand.ReorderQueue -> move(command.fromIndex, command.toIndex)
                is DesktopCommand.ReorderQueueByEntryId -> if (command.expectedRevision == null || command.expectedRevision == snapshot.queueRevision) {
                    val from = snapshot.queueEntries.indexOfFirst { it.queueId == command.entryId }
                    move(from, from + if (command.moveUp) -1 else 1)
                }
                // A drop made while the queue changed under it (radio appending, say) is still refused, as an index
                // from an older queue can name the wrong place; but it now says so instead of silently doing nothing.
                is DesktopCommand.MoveQueueEntryToPosition -> if (command.expectedRevision == null || command.expectedRevision == snapshot.queueRevision) {
                    move(snapshot.queueEntries.indexOfFirst { it.queueId == command.entryId }, command.targetIndex)
                } else mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = QUEUE_MOVE_STALE)
                is DesktopCommand.RemoveFromQueue -> remove(snapshot.queueEntries.indexOfFirst { it.song.id == command.trackId })
                is DesktopCommand.RemoveQueueEntry -> remove(snapshot.queueEntries.indexOfFirst { it.queueId == command.queueId })
                DesktopCommand.RestoreReplacedQueue -> restoreReplacedQueue()
                DesktopCommand.UndoQueueAction -> snapshot.lastRemovedQueueItem?.let { (at, entry) ->
                    val entries = snapshot.queueEntries.toMutableList()
                    entries.add(at.coerceIn(0, entries.size), entry)
                    commitQueue(entries)
                    mutableState.value = snapshot.copy(lastRemovedQueueItem = null, undoMessage = null,
                        notificationMessage = snapshot.notificationMessage?.takeUnless { it == REMOVED_FROM_QUEUE })
                }
                DesktopCommand.ToggleShuffle -> reorderShuffle(!snapshot.isShuffle,false)
                DesktopCommand.ReshuffleQueue -> reorderShuffle(true,true)
            }
        }
    }

    private fun HostContext.playNext(picks:List<SongItem>,asked:Int) {
        val plan=playNextPlan(snapshot.queueEntries,snapshot.asPresented().currentEntryId,picks).let{it.copy(skipped=asked-it.placed.size)}
        if(plan.entries.map{it.queueId}!=snapshot.queueEntries.map{it.queueId})commitQueue(plan.entries)
        plan.placed.forEach{queueOrder.userAdded(it.queueId)}
        mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=playNextNotice(plan))
    }

    private fun HostContext.addUserEntry(entry:QueueEntry) {
        val entries=snapshot.queueEntries.toMutableList()
        entries.add(queueOrder.nextSlot(entries.map{it.queueId},snapshot.asPresented().currentEntryId),entry)
        commitQueue(entries)
        queueOrder.userAdded(entry.queueId)
    }

    private fun HostContext.reorderShuffle(enabled:Boolean,again:Boolean) {
        val ids=snapshot.queueEntries.map{it.queueId}
        val fresh=entryFreshness(snapshot.queueEntries)
        val order=if(again)queueOrder.reshuffle(ids,snapshot.asPresented().currentEntryId,fresh) else queueOrder.shuffleChanged(ids,snapshot.asPresented().currentEntryId,enabled,fresh)
        val byId=snapshot.queueEntries.associateBy{it.queueId}
        mutableState.value=snapshot.copy(isShuffle=enabled,unshuffledOrder=queueOrder.originalOrder?:order)
        commitQueue(order.map(byId::getValue))
    }

    private enum class FilePlace { End, Now, AfterOpened }
    private var lastFileAt = 0L
    /** The entry of the last opened file, so the next of the same batch follows it. */
    private var lastOpened: String? = null

    private fun HostContext.addFile(file: java.io.File, place: FilePlace) {
        check(snapshot.queueEntries.size < 5000) { "Queue limit is 5,000 tracks" }
        check(file.isFile) { "Audio file is unavailable" }
        if (enableDataLayer) checkNotNull(library) { "Library storage is unavailable; resolve the storage error before importing" }
        val path = file.canonicalPath
        // PLAN.md Task 3.7: the import, the probe and the file hash run off the actor; the queue changes when they return.
        val data = library
        if (data != null) {
            val previous = importChain
            importChain = tracked { scope.launch(Dispatchers.IO) {
                previous?.join()
                val imported = try {
                    data.import(file) to describeSource(path, null)
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    enqueue { throw error }
                    return@launch
                }
                enqueue { if (snapshot.running) added(file, path, imported.first, imported.second, place) }
            } }
            return
        }
        onLane {
            val metadata = audioBridge.sendCommand(AudioCommand.ProbeMedia(audioBridge.nextId(), path))
            val source = if (metadata.success) runCatching { describeSource(path, null) } else null
            enqueue {
                if (!snapshot.running) return@enqueue
                check(metadata.success) { metadata.error ?: "Audio command failed" }
                lastEpoch = maxOf(lastEpoch, metadata.appliedStateRevision)
                val tags = metadata.details?.let { Json.parseToJsonElement(it).jsonObject }
                val song = SongItem(path, tags?.get("title")?.jsonPrimitive?.contentOrNull ?: file.nameWithoutExtension, tags?.get("artist")?.jsonPrimitive?.contentOrNull ?: "Unknown artist",
                    tags?.get("album")?.jsonPrimitive?.contentOrNull ?: "", duration(metadata) ?: 0, RiffColors.raised, IntArray(36) { 0xFF181A22.toInt() }, emptyList())
                added(file, path, song, checkNotNull(source).getOrThrow(), place)
            }
        }
    }

    /** Actor: the imported or probed [song] joins the queue. */
    private fun HostContext.added(file: java.io.File, path: String, song: SongItem, source: DurableAudioSource, place: FilePlace) {
        hashedSources += path
        mutableState.value = snapshot.copy(libraryTracks = if (library == null) snapshot.libraryTracks.filterNot { it.id == song.id } + song else snapshot.libraryTracks,
            sourceDescriptors = snapshot.sourceDescriptors + (path to source))
        val entry = QueueEntry(song=song)
        if (place != FilePlace.End) {
            val entries = snapshot.queueEntries
            val follows = lastOpened.takeIf { place == FilePlace.AfterOpened }?.let { id -> entries.indexOfFirst { it.queueId == id } } ?: -1
            val at = if (follows >= 0) follows else entries.indexOfFirst { it.queueId == snapshot.asPresented().currentEntryId }
            queueOrder.edited()
            lastOpened = entry.queueId
            val placed = entries.toMutableList().apply { add(at + 1, entry) }
            if (follows >= 0) commitQueue(placed) else commitQueue(placed, entry.queueId, 0, true)
            return
        }
        addUserEntry(entry)
        mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Added ${file.name}")
    }

    private fun HostContext.move(from: Int, to: Int) {
        if (from !in snapshot.queueEntries.indices || to !in snapshot.queueEntries.indices || from == to) return
        queueOrder.edited()
        val list = snapshot.queueEntries.toMutableList()
        list.add(to, list.removeAt(from))
        commitQueue(list)
    }

    /**
     * Android PlaybackGateway.dropTrack: every occurrence of a song marked Not interested leaves the queue. When the one
     * playing goes, the next survivor after it takes its place (the last one when none follows); an emptied queue stops.
     */
    fun dropTrack(videoId: String) { with(host) {
        val entries = snapshot.queueEntries
        val gone = entries.filter { it.song.accountVideoId() == videoId }.mapTo(HashSet()) { it.queueId }
        if (gone.isEmpty()) return
        gone.forEach(queueOrder::removed)
        val list = entries.filterNot { it.queueId in gone }
        val shown = snapshot.asPresented().currentEntryId
        if (shown in gone || snapshot.currentEntryId in gone) {
            val at = entries.indexOfFirst { it.queueId == shown }.coerceAtLeast(0)
            val next = entries.drop(at + 1).firstOrNull { it.queueId !in gone } ?: list.lastOrNull()
            commitQueue(list, next?.queueId, 0)
        } else commitQueue(list)
    } }

    private fun HostContext.remove(index: Int) {
        if (index !in snapshot.queueEntries.indices) return
        val list = snapshot.queueEntries.toMutableList()
        val entry = list.removeAt(index)
        queueOrder.removed(entry.queueId)
        val shown=snapshot.asPresented()
        if(entry.queueId==shown.currentEntryId && shown.currentEntryId!=snapshot.currentEntryId) {
            val next=list.getOrNull(index)?:list.lastOrNull()
            commitQueue(list,next?.queueId,0)
        } else commitQueue(list)
        // Feature 26: the shared notice offers Undo too, so the queue need not be open to take it back.
        mutableState.value = snapshot.copy(lastRemovedQueueItem = index to entry, notificationMessage = REMOVED_FROM_QUEUE, undoMessage = REMOVED_FROM_QUEUE, clearedSearches = null)
    }
}

internal const val QUEUE_MOVE_STALE = "The queue changed while you dragged; drag the song again"

private const val FILES_TOGETHER_NS = 3_000_000_000L
