package com.musicglass.personal.keep

import android.content.Context
import android.os.BatteryManager
import com.musicglass.personal.watch.WatchChoices
import com.musicglass.personal.watch.WatchPick
import com.musicglass.personal.watch.WatchSwitch
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap

/** When videos may be downloaded: at any time, only while the phone charges, or only between two times of the day, in minutes of it. */
internal data class KeepRules(val charging: Boolean, val hours: Pair<Int, Int>?) {
    fun open(minute: Int): Boolean = hours?.let { (from, to) -> if (from == to) true else if (from < to) minute in from until to else minute >= from || minute < to } != false
    fun allow(minute: Int, plugged: Boolean): Boolean = open(minute) && (!charging || plugged)
    /** How long until the hours begin; 0 when they are now. */
    fun waitMs(minute: Int): Long = if (open(minute)) 0L else ((hours!!.first - minute + DAY) % DAY) * 60_000L
    companion object {
        private const val DAY = 24 * 60
        /** Asked for by name, whatever the rules say. */
        private val atOnce: MutableSet<String> = ConcurrentHashMap.newKeySet()
        fun now(id: String) { atOnce.add(id) }
        fun of(context: Context): KeepRules { val choices = WatchChoices(context); return KeepRules(choices.on(WatchSwitch.KeepCharging), if (choices.on(WatchSwitch.KeepHours)) choices.pick(WatchPick.KeepFrom) to choices.pick(WatchPick.KeepTo) else null) }
        private fun minute() = LocalTime.now().let { it.hour * 60 + it.minute }
        private fun plugged(context: Context) = context.getSystemService(BatteryManager::class.java)?.isCharging == true
        /** What a video still waits for, or null when it may be fetched. */
        fun hold(context: Context, one: Kept): KeepHold? { if (!one.film || one.tape || one.id in atOnce) return null; val rules = of(context); return if (!rules.open(minute())) KeepHold.Hours else if (rules.charging && !plugged(context)) KeepHold.Charging else null }
        fun waitMs(context: Context): Long = of(context).waitMs(minute())
    }
}
internal enum class KeepHold { Hours, Charging }
