package com.musicglass.desktop

import java.time.LocalDate
import kotlin.math.ln
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The day each song was last heard, from the listening history. Empty until it is read, and for a history that is not kept. */
internal object HeardSongs { @Volatile var lastDay: Map<String, Long> = emptyMap() }

/** After this many days a song is as good as unheard for a shuffle. */
private const val FRESH_AFTER_DAYS = 30L
/** How likely a song is to come early: 1 for one not heard for a month, a small share for one heard today. */
internal fun freshness(lastDay: Long?, today: Long): Double =
    if (lastDay == null) 1.0 else ((today - lastDay).coerceIn(0, FRESH_AFTER_DAYS) / FRESH_AFTER_DAYS.toDouble()).coerceAtLeast(.04)

/** A random order in which heavier items tend to come first; a plain shuffle where all weigh the same. */
internal fun <T> fairOrder(items: List<T>, random: Random = Random.Default, weight: (T) -> Double): List<T> {
    val weights = items.map(weight)
    if (weights.distinct().size < 2) return items.shuffled(random)
    return items.indices.map { it to ln(random.nextDouble().coerceAtLeast(1e-12)) / weights[it] }.sortedByDescending { it.second }.map { items[it.first] }
}

/** Feature 13: songs not heard lately tend to come first. */
internal fun List<SongItem>.fairlyShuffled(random: Random = Random.Default, heard: Map<String, Long> = HeardSongs.lastDay, today: Long = LocalDate.now().toEpochDay()): List<SongItem> =
    fairOrder(this, random) { freshness(heard[it.id], today) }

/** Keeps [HeardSongs] up to date: read at the start, and again a little after each new song. */
internal fun HostContext.observeHeardSongs() {
    if (library == null) return
    scope.launch(Dispatchers.IO) {
        state.map { it.currentEntryId to it.historyPrivacy.saveHistory }.distinctUntilChanged().collectLatest {
            delay(HEARD_READ_DELAY_MS) // motion: music-timed
            songUse()?.let { use -> HeardSongs.lastDay = use.mapValues { it.value.lastDay.toEpochDay() } }
        }
    }
}
private const val HEARD_READ_DELAY_MS = 4_000L
