package com.musicglass.personal.watch

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import com.musicglass.personal.MainActivity
import com.musicglass.personal.R
import com.musicglass.personal.string

/*
 * Ways into one place of Watch from outside of it: the app icon's menu, the widgets and the tile. All of them are ordinary
 * YouTube addresses, opened as a notification of Watch is, so nothing else in what is sent counts.
 */
internal fun watchIntent(context: Context, address: String): Intent = Intent(WatchNews.OPEN, Uri.parse(address)).setClass(context, MainActivity::class.java)
internal fun videoAddress(id: String) = "https://www.youtube.com/watch?v=$id"
internal fun watchTap(context: Context, address: String): PendingIntent = PendingIntent.getActivity(context, address.hashCode(), watchIntent(context, address), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/** Watch's places in the menu of an icon. */
internal enum class WatchWay(val key: String, val address: String, val words: Int, val sign: Int) {
    Search("watch_search", "https://www.youtube.com/results", R.string.watch_way_search, R.drawable.watch_way_search),
    Subs("watch_subs", "https://www.youtube.com/feed/subscriptions", R.string.watch_subscriptions, R.drawable.watch_way_subs),
    Later("watch_later", "https://www.youtube.com/playlist?list=WL", R.string.watch_later, R.drawable.watch_way_later),
    Shorts("watch_shorts", "https://www.youtube.com/shorts", R.string.watch_shorts, R.drawable.watch_way_shorts),
}

/** [on]: the icon they belong to; Android keeps each name once, so those of the second icon have names of their own. */
private fun ways(context: Context, on: ComponentName?): List<ShortcutInfo> = WatchWay.entries.mapIndexed { at, way -> val name = string(way.words)
    ShortcutInfo.Builder(context, way.key + if (on == null) "" else "_icon").setShortLabel(name).setLongLabel(name).setRank(at).setIcon(Icon.createWithResource(context, way.sign)).setIntent(watchIntent(context, way.address))
        .apply { if (on != null) setActivity(on) }.build() }

/** Watch's own icon has Watch's places for good, whichever side was open last. */
internal fun iconShortcuts(context: Context): List<ShortcutInfo> = if (WatchChoices(context).on(WatchSwitch.SecondIcon)) runCatching { ways(context, ComponentName(context, WATCH_ICON)) }.getOrDefault(emptyList()) else emptyList()

/** While Watch is open Riff's icon leads to places of Watch, as it leads to Listen's while that side is open. */
internal fun publishWatchShortcuts(context: Context) { val manager = context.getSystemService(ShortcutManager::class.java) ?: return
    runCatching { manager.dynamicShortcuts = (ways(context, null) + iconShortcuts(context)).take(manager.maxShortcutCountPerActivity * 2) } }
