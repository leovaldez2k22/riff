package com.musicglass.personal.watch

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.MeteredNetwork
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.string
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Bytes that came to the phone on one day. */
internal data class DataDay(val day: Long, val wifi: Long, val mobile: Long) { val all get() = wifi + mobile }
internal fun WatchStore.dataDays(scope: String, from: Long): List<DataDay> = things(scope, ThingKind.Data).mapNotNull { DataDay(it.id.toLongOrNull()?.takeIf { day -> day >= from } ?: return@mapNotNull null, it.body["wifi"].long ?: 0L, it.body["mobile"].long ?: 0L) }.sortedBy { it.day }
/** Adds to the day and says what it has now; what is over a year old goes. */
internal fun WatchStore.addData(scope: String, one: DataDay): DataDay { val had = thing(scope, ThingKind.Data, "${one.day}")?.body; val now = DataDay(one.day, (had?.get("wifi").long ?: 0L) + one.wifi, (had?.get("mobile").long ?: 0L) + one.mobile)
    keep(scope, Thing(ThingKind.Data, "${one.day}", buildJsonObject { put("wifi", now.wifi); put("mobile", now.mobile) }, System.currentTimeMillis())); if (had == null) things(scope, ThingKind.Data).filter { it.id.toLongOrNull()?.let { day -> day < one.day - DATA_DAYS } == true }.forEach { drop(scope, ThingKind.Data, it.id) }
    return now }
private const val DATA_DAYS = 400L; private const val METER_LOOKS_MS = 15_000L
/** The data belongs to the phone and not to an account. */
internal const val DATA_SCOPE = "phone"
/** What passed between two readings; a counter that began anew counts from nothing. */
internal fun passedSince(before: Long, now: Long): Long = if (before < 0 || now < 0) 0L else if (now >= before) now - before else now

/** Counts what Riff loads while Watch is open, also with the screen off. Android keeps one number for all of Riff, so what Listen loads meanwhile is in it. */
@Composable internal fun WatchDataMeter(store: WatchStore, provider: YouTubeMusicProvider, playback: PlaybackGateway) { val context = LocalContext.current
    LaunchedEffect(store) { val choices = WatchChoices(context); var before = TrafficStats.getUidRxBytes(Process.myUid())
        while (true) { val mobile = MeteredNetwork.metered(context); delay(METER_LOOKS_MS); val now = TrafficStats.getUidRxBytes(Process.myUid()); val came = passedSince(before, now); before = now; if (came <= 0) continue; val day = LocalDate.now().toEpochDay()
            val sum = withContext(Dispatchers.IO) { store.addData(DATA_SCOPE, DataDay(day, if (mobile) 0L else came, if (mobile) came else 0L)) }
            val most = choices.pick(WatchPick.DataMost); if (overData(sum, most) && choices.dataOver != day) choices.dataOver = day } } }
internal fun overData(day: DataDay, mostMb: Int) = mostMb > 0 && day.mobile >= mostMb * 1_000_000L
internal fun dataWords(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)
/** Every day of the span, also those without any. */
internal fun everyDay(days: List<DataDay>, today: Long, long: Int): List<DataDay> { val by = days.associateBy { it.day }; return (long - 1 downTo 0).map { by[today - it] ?: DataDay(today - it, 0, 0) } }

@Composable internal fun WatchDataScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val context = LocalContext.current; val list = rememberLazyListState(); val today = remember { LocalDate.now().toEpochDay() }; var span by rememberSaveable { mutableIntStateOf(7) }
    val all = model.kept(null as List<DataDay>?) { dataDays(DATA_SCOPE, today - 29) }; val days = remember(all, span) { all?.let { everyDay(it, today, span) } }; val watched = remember { WatchTime(context).week().sum() }
    UnderBars(list, padding, stays = true, bars = { WatchTop(string(R.string.watch_data), "watch_data_top", nav::back) }) { under -> LazyColumn(Modifier.fillMaxSize().testTag("watch_data"), list, under) {
        item("spans") { Row(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap), Arrangement.spacedBy(WatchLook.gap)) { WatchChip(string(R.string.watch_stats_week), span == 7, "watch_data_week") { span = 7 }; WatchChip(string(R.string.watch_stats_month), span == 30, "watch_data_month") { span = 30 } } }
        val shown = days ?: return@LazyColumn; val now = shown.last()
        item("bars") { DataBars(shown, Modifier.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap)) }
        item("inks") { Row(Modifier.padding(horizontal = WatchLook.inset, vertical = WatchLook.gap), Arrangement.spacedBy(WatchLook.inset)) { Ink(WatchLook.accent, R.string.watch_data_wifi); Ink(MOBILE, R.string.watch_data_mobile) } }
        item("numbers") { Column { DataLine(string(R.string.watch_time_today), dataWords(context, now.all), "watch_data_today"); DataLine(string(R.string.watch_data_today_mobile), dataWords(context, now.mobile), "watch_data_today_mobile"); DataLine(string(R.string.watch_data_all), dataWords(context, shown.sumOf { it.all }), "watch_data_all"); DataLine(string(R.string.watch_data_all_mobile), dataWords(context, shown.sumOf { it.mobile }), "watch_data_all_mobile")
            if (span == 7 && watched >= 600_000L) DataLine(string(R.string.watch_data_hour), dataWords(context, shown.sumOf { it.all } * 3_600_000L / watched), "watch_data_hour") } }
        item("from") { Text(string(R.string.watch_data_from), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(WatchLook.inset)) } } } }
private val MOBILE = Color(0xFFFFB36B)
@Composable private fun Ink(color: Color, words: Int) = Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(WatchLook.badgeEdge).clip(CircleShape).background(color)); Text(string(words), color = White, style = WatchLook.body) }
@Composable private fun DataLine(words: String, value: String, tag: String) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.inset).semantics(mergeDescendants = true) {}.testTag(tag), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Text(words, color = White, style = WatchLook.body, modifier = Modifier.weight(1f)); Text(value, color = White, style = WatchLook.button) }
@Composable private fun DataBars(days: List<DataDay>, modifier: Modifier) { val context = LocalContext.current; val most = days.maxOf { it.all }.coerceAtLeast(1L); val said = days.takeLast(7).joinToString { "${LocalDate.ofEpochDay(it.day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}: ${dataWords(context, it.all)}" }; val wifi = WatchLook.accent
    Canvas(modifier.fillMaxWidth().height(WatchLook.kidFace * 2).semantics { contentDescription = said }) { val slot = size.width / days.size; val wide = slot * .68f; days.forEachIndexed { at, day -> val x = slot * at + (slot - wide) / 2; val tall = size.height * day.all / most; val low = size.height * day.mobile / most; val round = CornerRadius(minOf(wide / 2, WatchLook.dot.toPx() * 1.5f))
        if (day.all == 0L) drawRoundRect(WatchLook.slot, Offset(x, size.height - WatchLook.line.toPx()), Size(wide, WatchLook.line.toPx()), round) else { drawRoundRect(wifi, Offset(x, size.height - tall), Size(wide, tall), round); if (low > 0) drawRoundRect(MOBILE, Offset(x, size.height - low), Size(wide, low), round) } } } }
