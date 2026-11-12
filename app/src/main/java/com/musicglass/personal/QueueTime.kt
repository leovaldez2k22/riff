package com.musicglass.personal

/**
 * Owner, 13 Nov: the queue header says how long is left: the rest of the song playing and every song after it.
 * Songs YouTube Music listed without a length are left out, and the time then reads "about". Autoplay keeps
 * adding songs, so the header says so instead of pretending the total is final.
 */
internal data class QueueTimeLeft(val ms: Long, val approximate: Boolean, val autoplay: Boolean)

internal fun queueTimeLeft(queue: List<QueueEntry>, index: Int, currentDurationMs: Long, positionMs: Long): QueueTimeLeft? {
    if (index !in queue.indices) return null
    var unknown = false
    val current = when {
        currentDurationMs > 0 -> (currentDurationMs - positionMs).coerceAtLeast(0)
        else -> queue[index].durationMs?.let { (it - positionMs).coerceAtLeast(0) } ?: run { unknown = true; 0L }
    }
    var rest = 0L
    for (i in index + 1 until queue.size) {
        val length = queue[i].durationMs
        if (length == null) unknown = true else rest += length
    }
    val total = current + rest
    if (total <= 0) return null
    return QueueTimeLeft(total, unknown, queue.any { it.automatic })
}

/** "1 h 12 min left", "About 40 min left", each followed by " · autoplay on" while autoplay adds songs. */
internal fun queueTimeLeftLabel(left: QueueTimeLeft): String {
    val minutes = ((left.ms + 30_000) / 60_000).toInt().coerceAtLeast(1)
    val length = if (minutes < 60) string(R.string.collection_length_minutes, minutes)
        else string(R.string.collection_length_hours, minutes / 60, minutes % 60)
    val time = string(if (left.approximate) R.string.queue_time_left_about else R.string.queue_time_left, length)
    return if (left.autoplay) string(R.string.queue_time_left_autoplay, time) else time
}
