package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val STORAGE_COLOR_DOWNLOADS = Color(0xFF4ADE80)
private val STORAGE_COLOR_CACHE = Color(0xFF60A5FA)
private val STORAGE_COLOR_EXTRAS = Color(0xFFC084FC)
private val STORAGE_COLOR_OTHER = Color(0xFF94A3B8)

/**
 * Streamlined Storage settings card:
 * 1) Total usage summary + segmented bar + single "Clear all cache" action (keeps Downloads)
 * 2) Clear Downloads vs Cache breakdown with inline per-row confirmation (and disabled Clear on 0 B rows)
 * 3) Distinct "Auto-remove unused cache" retention policy separated from one-time unplayed cleanup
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
    val downloadsB = s?.downloadsBytes ?: 0L
    val cacheB = s?.cacheBytes ?: 0L
    val extrasB = (s?.artworkBytes ?: 0L) + (s?.lyricsBytes ?: 0L) + (s?.singBytes ?: 0L)
    val otherB = s?.otherBytes ?: 0L
    val totalB = downloadsB + cacheB + extrasB + otherB
    val clearableCacheB = cacheB + (s?.artworkBytes ?: 0L) + (s?.lyricsBytes ?: 0L)

    fun runClear(kind: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                when (kind) {
                    "all" -> {
                        cacheStore.clearAll()
                        File(dataRoot, "lyrics").listFiles()?.forEach { it.deleteRecursively() }
                        onClearArtwork()
                    }
                    "cache" -> cacheStore.clearAll()
                    "lyrics" -> File(dataRoot, "lyrics").listFiles()?.forEach { it.deleteRecursively() }
                    "artwork" -> onClearArtwork()
                }
            }
            confirmClear = null
            refresh++
            val msg = when (kind) {
                "all" -> "All cache cleared. Downloads kept."
                "cache" -> "Playback cache cleared. Downloads kept."
                "lyrics" -> "Lyrics cache cleared."
                else -> "Artwork cache cleared."
            }
            statusNotice = msg
            onNotice(msg)
        }
    }

    RiffSectionCard("Storage", tint = RiffSettingsHome.downloads) {
        // 1. Top summary: total used + segmented usage bar + quick "Clear all cache" action.
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    RiffText(
                        s?.let { "${formatStorageSize(totalB)} used" } ?: "Measuring storage…",
                        style = RiffText.rowTitle,
                    )
                    RiffText(
                        s?.let { "Downloads kept safe · ${formatStorageSize(clearableCacheB)} clearable cache" } ?: "…",
                        style = RiffText.subtitle,
                        color = RiffColors.muted,
                    )
                }
                RiffButton(
                    text = "Clear all cache",
                    onClick = { confirmClear = if (confirmClear == "all") null else "all"; chosenUnplayedDays = null },
                    enabled = clearableCacheB > 0L,
                    emphasis = ButtonEmphasis.Secondary,
                )
            }

            StorageUsageBar(downloadsB, cacheB, extrasB, otherB)

            if (confirmClear == "all") {
                InlineConfirmBanner(
                    prompt = "Clear playback cache, artwork, and lyrics (${formatStorageSize(clearableCacheB)})? Your downloads stay untouched.",
                    confirmLabel = "Clear cache",
                    onConfirm = { runClear("all") },
                    onCancel = { confirmClear = null },
                )
            }
        }

        StorageDivider()

        // 2. Downloads + Cache breakdown with inline per-row confirmations.
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
            StorageRow(
                dot = STORAGE_COLOR_DOWNLOADS,
                label = "Downloads",
                detail = s?.let { "${counted(it.downloads, "song")} · ${formatStorageSize(it.downloadsBytes)}" } ?: "…",
                actionLabel = "Open",
                actionEnabled = true,
                onAction = onOpenDownloads,
            )

            StorageRow(
                dot = STORAGE_COLOR_CACHE,
                label = "Playback cache",
                detail = s?.let { "${counted(it.cacheSongs, "song")} · ${formatStorageSize(it.cacheBytes)}" } ?: "…",
                actionLabel = "Clear",
                actionEnabled = cacheB > 0L,
                onAction = { confirmClear = if (confirmClear == "cache") null else "cache"; chosenUnplayedDays = null },
            )
            if (confirmClear == "cache") {
                InlineConfirmBanner(
                    prompt = "Remove cached streaming audio (${formatStorageSize(cacheB)})? Downloads are kept.",
                    confirmLabel = "Confirm clear",
                    onConfirm = { runClear("cache") },
                    onCancel = { confirmClear = null },
                )
            }

            StorageRow(
                dot = STORAGE_COLOR_EXTRAS,
                label = "Artwork",
                detail = s?.let { formatStorageSize(it.artworkBytes) } ?: "…",
                actionLabel = "Clear",
                actionEnabled = (s?.artworkBytes ?: 0L) > 0L,
                onAction = { confirmClear = if (confirmClear == "artwork") null else "artwork"; chosenUnplayedDays = null },
            )
            if (confirmClear == "artwork") {
                InlineConfirmBanner(
                    prompt = "Remove cached artwork (${formatStorageSize(s?.artworkBytes ?: 0L)})?",
                    confirmLabel = "Confirm clear",
                    onConfirm = { runClear("artwork") },
                    onCancel = { confirmClear = null },
                )
            }

            StorageRow(
                dot = STORAGE_COLOR_EXTRAS,
                label = "Lyrics",
                detail = s?.let { formatStorageSize(it.lyricsBytes) } ?: "…",
                actionLabel = "Clear",
                actionEnabled = (s?.lyricsBytes ?: 0L) > 0L,
                onAction = { confirmClear = if (confirmClear == "lyrics") null else "lyrics"; chosenUnplayedDays = null },
            )
            if (confirmClear == "lyrics") {
                InlineConfirmBanner(
                    prompt = "Remove cached lyrics (${formatStorageSize(s?.lyricsBytes ?: 0L)})?",
                    confirmLabel = "Confirm clear",
                    onConfirm = { runClear("lyrics") },
                    onCancel = { confirmClear = null },
                )
            }

            StorageRow(
                dot = STORAGE_COLOR_EXTRAS,
                label = "Sing instrumentals",
                detail = s?.let { formatStorageSize(it.singBytes) } ?: "…",
                actionLabel = "Clear",
                actionEnabled = (s?.singBytes ?: 0L) > 0L,
                onAction = onClearSing,
            )

            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(STORAGE_COLOR_OTHER))
                    RiffText("Other app data", style = RiffText.body)
                }
                RiffText(s?.let { formatStorageSize(it.otherBytes) } ?: "…", color = RiffColors.muted)
            }
        }

        StorageDivider()

        // 3. Automatic retention policy clearly separated from one-time manual cleanup.
        Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RiffText("Auto-remove unused playback cache", style = RiffText.body)
                RiffText(
                    "Automatically clears cached streams not played within this window. Downloads are kept.",
                    style = RiffText.subtitle,
                    color = RiffColors.muted,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
                verticalArrangement = Arrangement.spacedBy(RiffSpace.item),
            ) {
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

        val reclaimableBuckets = MANUAL_CLEAR_DAYS.filter { (unplayedFreed[it] ?: 0L) > 0L }
        if (reclaimableBuckets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffText("Free up unplayed cache now", style = RiffText.subtitle, color = RiffColors.muted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
                    verticalArrangement = Arrangement.spacedBy(RiffSpace.item),
                ) {
                    reclaimableBuckets.forEach { days ->
                        val freed = unplayedFreed[days] ?: 0L
                        RiffButton(
                            text = "Older than $days days (${formatStorageSize(freed)})",
                            onClick = { chosenUnplayedDays = if (chosenUnplayedDays == days) null else days; confirmClear = null },
                            emphasis = ButtonEmphasis.Secondary,
                        )
                    }
                }
                chosenUnplayedDays?.let { days ->
                    val freed = unplayedFreed[days] ?: 0L
                    InlineConfirmBanner(
                        prompt = "Remove cached songs not played in $days days (${formatStorageSize(freed)})? Downloads are kept.",
                        confirmLabel = "Clear $days-day cache",
                        onConfirm = {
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
                        },
                        onCancel = { chosenUnplayedDays = null },
                    )
                }
            }
        }

        statusNotice?.let { RiffText(it, style = RiffText.subtitle, color = LocalAccent.current) }
    }
}

@Composable
private fun StorageUsageBar(downloadsB: Long, cacheB: Long, extrasB: Long, otherB: Long) {
    val total = (downloadsB + cacheB + extrasB + otherB).coerceAtLeast(1L).toFloat()
    val segments = listOf(
        STORAGE_COLOR_DOWNLOADS to downloadsB,
        STORAGE_COLOR_CACHE to cacheB,
        STORAGE_COLOR_EXTRAS to extrasB,
        STORAGE_COLOR_OTHER to otherB,
    ).filter { it.second > 0L }
    Row(
        Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50))
            .background(RiffColors.white.copy(alpha = 0.08f)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (segments.isEmpty()) {
            Spacer(Modifier.fillMaxWidth().fillMaxHeight())
        } else {
            segments.forEach { (color, bytes) ->
                val share = (bytes / total).coerceAtLeast(0.03f)
                Box(Modifier.weight(share).fillMaxHeight().background(color))
            }
        }
    }
}

@Composable
private fun StorageDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(RiffColors.white.copy(alpha = 0.08f)))
}

@Composable
private fun InlineConfirmBanner(prompt: String, confirmLabel: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(RiffRadius.card))
            .background(RiffColors.white.copy(alpha = 0.06f))
            .padding(RiffSpace.block),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.item),
    ) {
        RiffText(prompt, style = RiffText.subtitle, color = RiffColors.white, maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffButton(confirmLabel, onConfirm)
            RiffButton("Cancel", onCancel, emphasis = ButtonEmphasis.Secondary)
        }
    }
}

@Composable
private fun StorageRow(
    dot: Color,
    label: String,
    detail: String,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Column {
                RiffText(label, style = RiffText.body)
                RiffText(detail, style = RiffText.subtitle, color = RiffColors.muted)
            }
        }
        RiffButton(actionLabel, onAction, enabled = actionEnabled, emphasis = ButtonEmphasis.Secondary)
    }
}
