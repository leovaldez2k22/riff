package com.musicglass.desktop

import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow

/** A synchronous projection: command callers and collectors observe the same actor-owned value. */
@OptIn(InternalCoroutinesApi::class, kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
internal class ProjectedStateFlow<T, R>(private val source: StateFlow<T>, private val project: (T) -> R) : StateFlow<R> {
    override val value: R get() = project(source.value)
    override val replayCache: List<R> get() = listOf(value)
    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        var initialized = false
        var previous: R? = null
        return source.collect(object : FlowCollector<T> {
            override suspend fun emit(value: T) {
                val projected = project(value)
                if (!initialized || projected != previous) {
                    initialized = true
                    previous = projected
                    collector.emit(projected)
                }
            }
        })
    }
}

/** Engine ownership stays on the outgoing deck until its tail ends; readers follow hardware presentation. */
internal fun HostSnapshot.asPresented(): HostSnapshot {
    val p = presentation ?: return this
    val entry = queueEntries.firstOrNull { it.queueId == p.entryId } ?: return this
    if (entry.queueId == currentEntryId && playbackPositionMs == p.positionMs) return this
    return copy(currentEntryId = entry.queueId, currentTrack = entry.song, playbackPositionMs = p.positionMs,
        secondaryEntryId = if (p.secondary) currentEntryId else secondaryEntryId,
        secondaryPositionMs = if (p.secondary) playbackPositionMs else secondaryPositionMs)
}

internal fun PlaybackClock.asPresented(): PlaybackClock {
    val p = presentation ?: return this
    return copy(entryId = p.entryId, positionMs = p.positionMs, rate = p.playbackRate,
        secondaryEntryId = if (p.secondary) entryId else secondaryEntryId,
        secondaryPositionMs = if (p.secondary) positionMs else secondaryPositionMs)
}

internal fun AudioPresentation.sameOccurrence(other: AudioPresentation?): Boolean =
    other != null && entryId == other.entryId && cycle == other.cycle && startedAtFrame == other.startedAtFrame
