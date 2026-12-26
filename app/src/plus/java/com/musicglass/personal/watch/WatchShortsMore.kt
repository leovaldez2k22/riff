package com.musicglass.personal.watch

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import com.musicglass.personal.ownServer
import com.musicglass.personal.R
import com.musicglass.personal.quantity
import com.musicglass.personal.string

/** In the menu of a Short: as an ordinary video with its line, speed and quality; those that were seen; and how long Shorts may take of a day. */
@Composable internal fun ColumnScope.ShortRows(video: WatchVideo, model: WatchModel, nav: WatchNav, close: () -> Unit) { val now = model.choices.pick(WatchPick.ShortsDay)
    if (!ownServer(video.id) && (video.short || nav.onShorts)) WatchMenuRow(WatchSigns.Wide, string(R.string.watch_short_as_video), "watch_menu_as_video") { close(); model.play(video.copy(short = false)) }
    if (nav.onShorts && !model.open) { WatchMenuRow(WatchSigns.Before, string(R.string.watch_shorts_seen), "watch_menu_shorts_seen") { close(); nav.open(WatchRoute.More(WatchPageKind.PastShorts)) }
        WatchMenuRow(WatchSigns.Clock, string(R.string.watch_set_shorts_day), "watch_menu_shorts_day", if (now == 0) string(R.string.watch_off) else quantity(R.plurals.watch_focus_minutes, now)) { close(); model.shortsDay = true } } }
@Composable internal fun ShortsDaySheet(model: WatchModel, onGone: () -> Unit) = WatchPanel(onGone, full = true) { SheetHeading(string(R.string.watch_set_shorts_day), "watch_shorts_day", androidx.compose.ui.Modifier, onGone)
    WatchPick.ShortsDay.answers.forEach { long -> WatchChoiceRow(if (long == 0) string(R.string.watch_off) else quantity(R.plurals.watch_focus_minutes, long), model.choices.pick(WatchPick.ShortsDay) == long, "watch_shorts_day:$long") { onGone(); model.choices.set(WatchPick.ShortsDay, long) } } }
