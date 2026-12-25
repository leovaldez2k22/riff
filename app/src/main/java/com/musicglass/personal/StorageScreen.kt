package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Cache reduction, stage 6 (docs/cache-reduction-plan-2026-11-13.md): one page with the size of each store and a clear
// for each, opened from Downloads and data, where it replaces the single Clear playback cache row.

/** The folders under the app's cache folder that have a row of their own. */
internal const val LYRICS_DIR = "timed-lyrics-v1"
internal const val AUDIO_CACHE_DIR = "audio-cache-v1"
private const val AUDIO_INDEX_FILE = "audio-cache-index-v1.tsv"

internal data class StorageSizes(val downloadsBytes: Long, val downloads: Int, val cacheBytes: Long, val cacheSongs: Int,
    val lyricsBytes: Long, val artworkBytes: Long, val otherBytes: Long, val animatedBytes: Long = 0L)

internal fun folderBytes(file: File): Long = if (!file.exists()) 0L else file.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

/**
 * What each store holds now. "Other" is what is left of the cache folder after the playback cache, lyrics and artwork:
 * YouTube's player script copies and temporary files. Call on I/O.
 */
internal fun measureStorage(context: Context): StorageSizes {
    val cache = context.cacheDir
    val offline = OfflineMusicStore.get(context)
    val scope = offline.currentScope
    val entries = MusicDiskCache.entries(context)
    val audio = folderBytes(File(cache, AUDIO_CACHE_DIR)) + File(cache, AUDIO_INDEX_FILE).length()
    val lyrics = folderBytes(File(cache, LYRICS_DIR))
    val artwork = folderBytes(File(cache, ARTWORK_DISK_DIR))
    val animated = AnimatedArtworkCache.usedBytes(context)
    return StorageSizes(offline.usedBytes(scope), offline.downloadCount(scope), MusicDiskCache.cachedBytes(context),
        entries.count { it.trackId != null }, lyrics, artwork,
        (folderBytes(cache) - audio - lyrics - artwork - animated).coerceAtLeast(0), animated)
}

/** "Clear songs not played in…": 7, 14 or 30 days (owner, 13 Nov), with what each would free now. */
internal val MANUAL_CLEAR_DAYS = listOf(7, 14, 30)
internal fun manualClearSizes(entries: List<CacheEntryInfo>, nowMs: Long): Map<Int, Long> =
    MANUAL_CLEAR_DAYS.associateWith { days -> CacheRules.aged(entries, nowMs, days).filterNot(CacheProtection::protects).sumOf { it.bytes } }

private enum class StoreClear { Cache, Lyrics, Artwork, AnimatedArtwork }

@Composable internal fun StorageScreen(model: ShellModel, bottom: Dp, onNotice: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sizes by remember { mutableStateOf<StorageSizes?>(null) }
    var measured by remember { mutableIntStateOf(0) }
    LaunchedEffect(measured) { sizes = withContext(Dispatchers.IO) { runCatching { measureStorage(context) }.getOrNull() } }
    var asking by remember { mutableStateOf<StoreClear?>(null) }
    var unplayed by remember { mutableStateOf<Map<Int, Long>?>(null) }
    var working by remember { mutableStateOf(false) }
    // A failure is said in the dialog that asked, and stays there until it is tried again or closed.
    var failure by remember { mutableStateOf<String?>(null) }
    var maxAge by remember { mutableIntStateOf(cacheMaxAgeDays(context)) }
    val s = sizes
    SettingsPage(model, bottom, string(R.string.storage)) {
        if (Edition.plus) item("keeper") { Edition.CacheKeeperPart(onNotice) { measured++ } }
        item {
            BentoTile(Modifier.fillMaxWidth()) {
                SettingsLinkRow(string(R.string.storage_downloads), s?.let { quantity(R.plurals.n_songs_n, it.downloads, storageLabel(it.downloadsBytes)) },
                    Icons.Rounded.DownloadDone, "storage_downloads") { model.push(Route.Downloads) }
                SettingsDivider()
                SettingsLinkRow(string(R.string.clear_playback_cache), s?.let { quantity(R.plurals.n_songs_n, it.cacheSongs, storageLabel(it.cacheBytes)) },
                    Icons.Rounded.CleaningServices, "settings_clear_cache") { failure = null; asking = StoreClear.Cache }
                SettingsDivider()
                SettingsLinkRow(string(R.string.storage_clear_unplayed), null, Icons.Rounded.History, "storage_clear_unplayed") {
                    failure = null
                    scope.launch { unplayed = withContext(Dispatchers.IO) {
                        runCatching { manualClearSizes(MusicDiskCache.entries(context), System.currentTimeMillis()) }.getOrDefault(emptyMap())
                    } }
                }
                SettingsDivider()
                Column(Modifier.fillMaxWidth().padding(vertical = RiffSpace.rowPad)) {
                    Text(string(R.string.storage_remove_unplayed), color = White, fontSize = RiffStorage.ageLabel)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        CACHE_AGE_CHOICES.forEach { days ->
                            FilterChip(maxAge == days, { uiHaptic(); setCacheMaxAgeDays(context, days); maxAge = days },
                                { Text(if (days == 0) string(R.string.storage_never) else quantity(R.plurals.n_days, days)) },
                                modifier = Modifier.testTag("storage_age_${days}"))
                        }
                    }
                }
                Edition.SingStorageRow(onNotice)
                SettingsDivider()
                SettingsLinkRow(string(R.string.storage_lyrics), s?.let { storageLabel(it.lyricsBytes) }, Icons.Rounded.Lyrics, "storage_clear_lyrics") { failure = null; asking = StoreClear.Lyrics }
                SettingsDivider()
                SettingsLinkRow(string(R.string.artwork), s?.let { storageLabel(it.artworkBytes) }, Icons.Rounded.Image, "storage_clear_artwork") { failure = null; asking = StoreClear.Artwork }
                SettingsDivider()
                SettingsLinkRow(string(R.string.storage_animated_artwork), s?.let { storageLabel(it.animatedBytes) }, Icons.Rounded.AutoAwesome, "storage_clear_animated_artwork") { failure = null; asking = StoreClear.AnimatedArtwork }
                SettingsDivider()
                // Player script copies and temporary files: kept, since a file there may be in use (a Sing copy, a lookup).
                Row(Modifier.fillMaxWidth().padding(vertical = RiffStorage.otherRowPadding).testTag("storage_other"), horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
                    androidx.compose.material3.Icon(Icons.Rounded.FolderOpen, null, tint = Muted)
                    Text(string(R.string.storage_other), color = White, style = RiffText.settingsRow, modifier = Modifier.weight(1f))
                    Text(s?.let { storageLabel(it.otherBytes) }.orEmpty(), color = White.copy(alpha = .55f), style = RiffText.settingsHelp)
                }
            }
        }
    }
    asking?.let { store ->
        val (title, body) = when (store) {
            StoreClear.Cache -> string(R.string.clear_playback_cache_2) to string(R.string.remove_cached_streaming_audio_x_downloaded_s, storageLabel(s?.cacheBytes ?: 0))
            StoreClear.Lyrics -> string(R.string.storage_clear_lyrics_title) to storageLabel(s?.lyricsBytes ?: 0)
            StoreClear.Artwork -> string(R.string.storage_clear_artwork_title) to storageLabel(s?.artworkBytes ?: 0)
            StoreClear.AnimatedArtwork -> string(R.string.storage_clear_animated_artwork_title) to storageLabel(s?.animatedBytes ?: 0)
        }
        FrostedAlertDialog(onDismissRequest = { if (!working) { asking = null; failure = null } },
            title = { Text(title) },
            // The playback cache's dialog keeps the tags it had in Downloads and data.
            text = { Text(failure ?: body, modifier = Modifier.testTag(when { failure != null -> if (store == StoreClear.Cache) "clear_cache_failure" else "storage_clear_failure"
                store == StoreClear.Cache -> "clear_cache_prompt"; else -> "storage_clear_prompt" })) },
            confirmButton = { TextButton(enabled = !working, onClick = { working = true; failure = null; scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        when (store) {
                            StoreClear.Cache -> MusicDiskCache.clear(context)
                            StoreClear.Lyrics -> File(context.cacheDir, LYRICS_DIR).listFiles()?.forEach { it.deleteRecursively() }
                            StoreClear.Artwork -> clearArtwork(context)
                            StoreClear.AnimatedArtwork -> AnimatedArtworkCache.clear(context)
                        }
                    }
                    asking = null; uiHaptic(HapticCue.Confirm); measured++
                    onNotice(when (store) { StoreClear.Cache -> string(R.string.playback_cache_cleared_downloads_kept)
                        StoreClear.Lyrics -> string(R.string.storage_lyrics_cleared); StoreClear.Artwork -> string(R.string.storage_artwork_cleared)
                        StoreClear.AnimatedArtwork -> string(R.string.storage_animated_artwork_cleared) })
                } catch (e: CancellationException) { throw e } catch (_: Exception) { failure = string(R.string.storage_could_not_clear) }
                finally { working = false }
            } }, modifier = Modifier.testTag(if (store == StoreClear.Cache) "confirm_clear_cache" else "storage_confirm_clear")) { Text(if (failure == null) string(R.string.clear_cache) else string(R.string.try_again), color = Pink) } },
            dismissButton = { TextButton(enabled = !working, onClick = { asking = null; failure = null }) { Text(if (failure == null) string(R.string.cancel) else string(R.string.close)) } })
    }
    unplayed?.let { freed ->
        var chosen by remember { mutableIntStateOf(MANUAL_CLEAR_DAYS.first()) }
        FrostedAlertDialog(onDismissRequest = { if (!working) { unplayed = null; failure = null } },
            title = { Text(string(R.string.storage_clear_unplayed_title)) },
            text = {
                Column {
                    if (failure != null) Text(failure!!, modifier = Modifier.testTag("storage_unplayed_failure"))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        MANUAL_CLEAR_DAYS.forEach { days ->
                            FilterChip(chosen == days, { uiHaptic(); chosen = days },
                                { Text(string(R.string.storage_frees, quantity(R.plurals.n_days, days), storageLabel(freed[days] ?: 0))) },
                                modifier = Modifier.testTag("storage_unplayed_$days"))
                        }
                    }
                }
            },
            confirmButton = { TextButton(enabled = !working && (freed[chosen] ?: 0) > 0, onClick = { working = true; failure = null; scope.launch {
                try {
                    withContext(Dispatchers.IO) { cleanCache(context, "manual") { CacheRules.aged(it, System.currentTimeMillis(), chosen) } }
                    unplayed = null; uiHaptic(HapticCue.Confirm); measured++
                    onNotice(string(R.string.storage_freed, storageLabel(freed[chosen] ?: 0)))
                } catch (e: CancellationException) { throw e } catch (_: Exception) { failure = string(R.string.storage_could_not_clear) }
                finally { working = false }
            } }, modifier = Modifier.testTag("storage_confirm_unplayed")) { Text(string(R.string.clear_cache), color = Pink) } },
            dismissButton = { TextButton(enabled = !working, onClick = { unplayed = null; failure = null }) { Text(string(R.string.cancel)) } })
    }
}
