package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** PLAN.md Task 3.6: queue edits (add, move, remove, undo, shuffle). Moved from `DesktopHost.handle` without a behaviour change. */
internal class QueueCommands(private val host: HostContext) {
    fun handle(command: DesktopCommand.Queue) {
        with(host) {
            when (command) {
                is DesktopCommand.AddFileToQueue -> addFile(command.file)
                is DesktopCommand.ReorderQueue -> move(command.fromIndex, command.toIndex)
                is DesktopCommand.ReorderQueueByEntryId -> if (command.expectedRevision == null || command.expectedRevision == snapshot.queueRevision) {
                    val from = snapshot.queueEntries.indexOfFirst { it.queueId == command.entryId }
                    move(from, from + if (command.moveUp) -1 else 1)
                }
                is DesktopCommand.MoveQueueEntryToPosition -> if (command.expectedRevision == null || command.expectedRevision == snapshot.queueRevision) {
                    move(snapshot.queueEntries.indexOfFirst { it.queueId == command.entryId }, command.targetIndex)
                }
                is DesktopCommand.RemoveFromQueue -> remove(snapshot.queueEntries.indexOfFirst { it.song.id == command.trackId })
                is DesktopCommand.RemoveQueueEntry -> remove(snapshot.queueEntries.indexOfFirst { it.queueId == command.queueId })
                DesktopCommand.UndoQueueAction -> snapshot.lastRemovedQueueItem?.let { (at, entry) ->
                    val entries = snapshot.queueEntries.toMutableList()
                    entries.add(at.coerceIn(0, entries.size), entry)
                    commitQueue(entries)
                    mutableState.value = snapshot.copy(lastRemovedQueueItem = null)
                }
                DesktopCommand.ToggleShuffle -> {
                    val enabled = !snapshot.isShuffle
                    val seed = if (enabled) java.security.SecureRandom().nextLong() else snapshot.shuffleSeed
                    mutableState.value = snapshot.copy(isShuffle = enabled, shuffleSeed = seed, unshuffledOrder = if (enabled) snapshot.queueEntries.map { it.queueId } else snapshot.unshuffledOrder)
                    if (enabled) {
                        val current = snapshot.queueEntries.firstOrNull { it.queueId == snapshot.currentEntryId }
                        val entries = snapshot.queueEntries.filterNot { it.queueId == current?.queueId }.shuffled(kotlin.random.Random(seed))
                        commitQueue(listOfNotNull(current) + entries)
                    } else {
                        val order = snapshot.unshuffledOrder.withIndex().associate { it.value to it.index }
                        commitQueue(snapshot.queueEntries.sortedBy { order[it.queueId] ?: Int.MAX_VALUE })
                    }
                }
            }
        }
    }

    private fun HostContext.addFile(file: java.io.File) {
        check(snapshot.queueEntries.size < 5000) { "Queue limit is 5,000 tracks" }
        check(file.isFile) { "Audio file is unavailable" }
        if (enableDataLayer) checkNotNull(library) { "Library storage is unavailable; resolve the storage error before importing" }
        val path = file.canonicalPath
        val song = library?.let { runBlocking(Dispatchers.IO) { it.import(file) } } ?: run {
            val metadata = call(AudioCommand.ProbeMedia(audioBridge.nextId(), path))
            val tags = metadata.details?.let { Json.parseToJsonElement(it).jsonObject }
            SongItem(path, tags?.get("title")?.jsonPrimitive?.contentOrNull ?: file.nameWithoutExtension, tags?.get("artist")?.jsonPrimitive?.contentOrNull ?: "Unknown artist",
                tags?.get("album")?.jsonPrimitive?.contentOrNull ?: "", duration(metadata) ?: 0, Color(0xFF181A22), IntArray(36) { 0xFF181A22.toInt() }, emptyList())
        }
        val source = describeSource(path, null)
        hashedSources += path
        mutableState.value = snapshot.copy(libraryTracks = if (library == null) snapshot.libraryTracks.filterNot { it.id == song.id } + song else snapshot.libraryTracks,
            sourceDescriptors = snapshot.sourceDescriptors + (path to source))
        commitQueue(snapshot.queueEntries + QueueEntry(song = song))
        mutableState.value = snapshot.copy(notificationMessage = "Added ${file.name}")
    }

    private fun HostContext.move(from: Int, to: Int) {
        if (from !in snapshot.queueEntries.indices || to !in snapshot.queueEntries.indices || from == to) return
        val list = snapshot.queueEntries.toMutableList()
        list.add(to, list.removeAt(from))
        commitQueue(list)
    }

    private fun HostContext.remove(index: Int) {
        if (index !in snapshot.queueEntries.indices) return
        val list = snapshot.queueEntries.toMutableList()
        val entry = list.removeAt(index)
        commitQueue(list)
        mutableState.value = snapshot.copy(lastRemovedQueueItem = index to entry)
    }
}
