package com.musicglass.personal

import android.text.format.DateUtils
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The size of the cache, how full it is and when it was cleaned last: nothing here has to be touched. */
@Composable internal fun CacheKeeperTile(onNotice: (String) -> Unit, onCleaned: () -> Unit) {
    val context = LocalContext.current; val motion = LocalMotionPolicy.current; val scope = rememberCoroutineScope()
    var looked by remember { mutableIntStateOf(0) }; var size by remember { mutableLongStateOf(CacheKeeper.chosen(context)) }; var busy by remember { mutableStateOf(false) }
    val state by produceState<CacheState?>(null, looked) { value = withContext(Dispatchers.IO) { CacheKeeper.state(context) } }
    val full by animateFloatAsState(state?.let { (it.held.toFloat() / it.limit).coerceIn(0f, 1f) } ?: 0f, GlassMotion.timed(GlassMotion.screenMs, motion), label = "cache")
    fun change(work: suspend () -> String?) { if (busy) return; busy = true; scope.launch { try { val said = withContext(Dispatchers.IO) { work() }; looked++; onCleaned(); said?.let(onNotice) }
        catch (e: CancellationException) { throw e } catch (_: Exception) { onNotice(string(R.string.storage_could_not_clear)) } finally { busy = false } } }
    BentoTile(Modifier.fillMaxWidth(), tag = "cache_keeper") {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(RiffSpace.rowGap), Alignment.CenterVertically) { SettingIcon(Icons.Rounded.AutoAwesome, size == 0L); BentoTitle(string(R.string.cache_keeper), Modifier.weight(1f)) }
        Crossfade(if (busy) string(R.string.cache_cleaning) else state?.let { cacheWords(it) }.orEmpty(), Modifier.padding(top = RiffSpace.item), GlassMotion.timed(GlassMotion.selectionMs, motion), label = "cache words") { Box(Modifier.testTag("cache_keeper_state")) { BentoHelp(it) } }
        Box(Modifier.padding(vertical = RiffSpace.item).fillMaxWidth().height(RiffSpace.tight).clip(CircleShape).background(White.copy(alpha = .1f)).drawBehind { drawRect(Pink, size = Size(this.size.width * full, this.size.height)) })
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(RiffSpace.item)) { CACHE_SIZES.forEach { one ->
            FilterChip(size == one, { uiHaptic(); size = one; change { CacheKeeper.choose(context, one); null } }, { Text(if (one == 0L) string(R.string.cache_automatic) else storageLabel(one).replace(".0", "")) }, Modifier.testTag("cache_size_$one"), enabled = !busy) } }
        SettingsDivider()
        SettingsLinkRow(string(R.string.cache_clean_now), null, Icons.Rounded.CleaningServices, "cache_clean_now") { change { cleanedWords(CacheKeeper.clean(context)) } }
    }
}
private fun cacheWords(now: CacheState): String { val used = string(R.string.cache_used_x_of_y, storageLabel(now.held), storageLabel(now.limit))
    return if (now.cleanedAt == 0L) used else if (System.currentTimeMillis() - now.cleanedAt < DateUtils.MINUTE_IN_MILLIS) used + " " + string(R.string.cache_cleaned_now) else used + " " + string(R.string.cache_cleaned_x, DateUtils.getRelativeTimeSpanString(now.cleanedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)) }
internal fun cleanedWords(gone: Long) = if (gone < 100_000) string(R.string.cache_was_clean) else string(R.string.storage_freed, storageLabel(gone))
