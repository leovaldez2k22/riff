package com.musicglass.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Task 13.6 (stage 6, picks 14 & 15): Storage breakdown, age-expiry choice (14/30/60/90 days or Never),
 * and manual clear (Clear playback cache, Clear unplayed 7/14/30 days, Lyrics, Artwork).
 * Downloads are never deleted here — their row opens the Downloads page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageSettingsCard(
    dataRoot: File = DesktopPaths.root,
    downloadCount: Int = 0,
    downloadBytes: Long = 0L,
    onOpenDownloads: () -> Unit = {},
    onClearArtwork: () -> Unit = { File(dataRoot, "cover-art").listFiles()?.forEach { if (it.isFile) it.delete() } },
    onClearSing: () -> Unit = {},
    onNotice: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val cacheStore = remember(dataRoot) { DesktopCacheStore(File(dataRoot, "audio-cache/verified-blocks")) }
    var refresh by remember { mutableIntStateOf(0) }
    var sizes by remember { mutableStateOf<DesktopStorageSizes?>(null) }
    var unplayedFreed by remember { mutableStateOf<Map<Int, Long>>(emptyMap()) }
    var maxAgeDays by remember { mutableIntStateOf(cacheStore.maxAgeDays()) }
    var confirmClear by remember { mutableStateOf<String?>(null) }
    var chosenUnplayedDays by remember { mutableStateOf<Int?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(dataRoot, downloadCount, downloadBytes, refresh) {
        val measured = withContext(Dispatchers.IO) {
            val s = measureDesktopStorage(dataRoot, downloadCount, downloadBytes)
            val freed = manualClearSizes(cacheStore.entries(), System.currentTimeMillis())
            s to freed
        }
        sizes = measured.first
        unplayedFreed = measured.second
    }

    val s = sizes
    RiffSectionCard("Storage", tint = RiffSettingsHome.downloads) {
        StorageRow(
            label = "Downloads",
            detail = s?.let { "${counted(it.downloads, "song")} · ${formatStorageSize(it.downloadsBytes)}" } ?: "…",
            actionLabel = "Open",
            onAction = onOpenDownloads,
        )
        StorageRow(
            label = "Playback cache",
            detail = s?.let { "${counted(it.cacheSongs, "song")} · ${formatStorageSize(it.cacheBytes)}" } ?: "…",
            actionLabel = "Clear",
            onAction = { confirmClear = "cache" },
        )
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("Clear songs not played in", color = RiffColors.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                MANUAL_CLEAR_DAYS.forEach { days ->
                    val freed = unplayedFreed[days] ?: 0L
                    RiffButton(
                        text = "$days days (${formatStorageSize(freed)})",
                        onClick = { chosenUnplayedDays = days },
                        emphasis = ButtonEmphasis.Secondary,
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("Remove cached songs not played in", color = RiffColors.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                CACHE_AGE_CHOICES.forEach { days ->
                    RiffChip(
                        if (days == 0) "Never" else "$days days",
                        maxAgeDays == days,
                        {
                            cacheStore.setMaxAgeDays(days)
                            maxAgeDays = days
                        },
                    )
                }
            }
        }
        StorageRow(
            label = "Sing instrumentals",
            detail = s?.let { formatStorageSize(it.singBytes) } ?: "…",
            actionLabel = "Clear",
            onAction = onClearSing,
        )
        StorageRow(
            label = "Lyrics",
            detail = s?.let { formatStorageSize(it.lyricsBytes) } ?: "…",
            actionLabel = "Clear",
            onAction = { confirmClear = "lyrics" },
        )
        StorageRow(
            label = "Artwork",
            detail = s?.let { formatStorageSize(it.artworkBytes) } ?: "…",
            actionLabel = "Clear",
            onAction = { confirmClear = "artwork" },
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RiffText("Other", style = RiffText.body)
            RiffText(s?.let { formatStorageSize(it.otherBytes) } ?: "…", color = RiffColors.muted)
        }

        confirmClear?.let { kind ->
            val prompt = when (kind) {
                "cache" -> "Remove cached streaming audio (${formatStorageSize(s?.cacheBytes ?: 0L)})? Downloads are kept."
                "lyrics" -> "Remove cached lyrics (${formatStorageSize(s?.lyricsBytes ?: 0L)})?"
                else -> "Remove cached artwork (${formatStorageSize(s?.artworkBytes ?: 0L)})?"
            }
            Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffText(prompt, color = RiffColors.muted, maxLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffButton("Confirm clear", {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                when (kind) {
                                    "cache" -> cacheStore.clearAll()
                                    "lyrics" -> File(dataRoot, "lyrics").listFiles()?.forEach { it.deleteRecursively() }
                                    else -> onClearArtwork()
                                }
                            }
                            confirmClear = null
                            refresh++
                            val msg = when (kind) {
                                "cache" -> "Playback cache cleared. Downloads kept."
                                "lyrics" -> "Lyrics cache cleared."
                                else -> "Artwork cache cleared."
                            }
                            statusNotice = msg
                            onNotice(msg)
                        }
                    })
                    RiffButton("Cancel", { confirmClear = null }, emphasis = ButtonEmphasis.Secondary)
                }
            }
        }

        chosenUnplayedDays?.let { days ->
            val freed = unplayedFreed[days] ?: 0L
            Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffText("Remove cached songs not played in $days days (${formatStorageSize(freed)})? Downloads are kept.", color = RiffColors.muted, maxLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffButton("Clear $days-day cache", {
                        scope.launch {
                            val removedBytes = withContext(Dispatchers.IO) {
                                val aged = CacheRules.aged(cacheStore.entries(), System.currentTimeMillis(), days)
                                cacheStore.remove(aged).sumOf { it.bytes }
                            }
                            chosenUnplayedDays = null
                            refresh++
                            val msg = "Freed ${formatStorageSize(removedBytes)}."
                            statusNotice = msg
                            onNotice(msg)
                        }
                    })
                    RiffButton("Cancel", { chosenUnplayedDays = null }, emphasis = ButtonEmphasis.Secondary)
                }
            }
        }

        statusNotice?.let { RiffText(it, color = RiffColors.white) }
    }
}

@Composable
private fun StorageRow(label: String, detail: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            RiffText(label, style = RiffText.body)
            RiffText(detail, color = RiffColors.muted)
        }
        RiffButton(actionLabel, onAction, emphasis = ButtonEmphasis.Secondary)
    }
}
