package com.musicglass.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats an 8-digit pairing code as `1234 5678` for display only; never logged. */
internal fun formatPairingCode(code: String): String =
    if (code.length == 8) "${code.substring(0, 4)} ${code.substring(4)}" else code

/** Formats remaining milliseconds of a pairing window as `m:ss`. */
internal fun formatCountdown(remainingMs: Long): String {
    val totalSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:%02d".format(Locale.ROOT, seconds)
}

internal const val SYNC_NEVER = "not yet"

internal fun formatSyncTimestamp(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs <= 0L) return SYNC_NEVER
    val deltaSec = ((nowMs - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        deltaSec < 60L -> "just now"
        deltaSec < 3600L -> "${deltaSec / 60L} min ago"
        deltaSec < 86400L -> "${deltaSec / 3600L} h ago"
        else -> DateTimeFormatter.ofPattern("d MMM", Locale.ROOT)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMs))
    }
}
