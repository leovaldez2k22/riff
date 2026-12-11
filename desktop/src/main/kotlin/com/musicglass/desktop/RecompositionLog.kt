@file:OptIn(androidx.compose.runtime.InternalComposeTracingApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * State split (11 December 2026): a development switch, off unless the JVM is started with `-Driff.recomposeLog=true`
 * (`:desktop:run -PriffRecomposeLog`). It counts every composable function Compose runs and prints, every five seconds,
 * how many ran and which of Riff's ran most, so the window's fan-out can be measured in the running app.
 */
internal object RecompositionLog {
    private val ANONYMOUS_CHAIN = Regex("(\\.<anonymous>)+")
    /** Which of the snapshot's fields changed since the last emission the window took, printed with the counts (RIFF_FIELDS). */
    val fieldChanges = ConcurrentHashMap<String, Long>()
    private var lastSnapshot: Any? = null
    fun noteSnapshot(s: Any) {
        if (System.getProperty("riff.recomposeLog") != "true") return
        val last = lastSnapshot; lastSnapshot = s
        if (last == null) return
        for (f in s.javaClass.declaredFields) { if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue; f.isAccessible = true
            if (f.get(s) != f.get(last)) fieldChanges.merge(f.name, 1L, Long::plus) }
    }
    fun installIfRequested() {
        if (System.getProperty("riff.recomposeLog") != "true") return
        val total = AtomicLong()
        val calls = ConcurrentHashMap<String, Long>()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                total.incrementAndGet()
                if (info.startsWith("com.musicglass")) calls.merge(info.substringBefore(" (").removePrefix("com.musicglass.desktop.").replace(ANONYMOUS_CHAIN, "…") + "@" + info.substringAfterLast(":").substringBefore(")"), 1L, Long::plus)
            }
            override fun traceEventEnd() {}
        })
        Thread({
            val started = System.nanoTime()
            while (true) {
                Thread.sleep(5_000)
                val ran = total.getAndSet(0)
                val top = calls.entries.sortedByDescending { it.value }.take(Integer.getInteger("riff.recomposeTop", 8)).joinToString { "${it.key}=${it.value}" }
                calls.clear()
                System.err.println("RIFF_FIELDS " + fieldChanges.entries.sortedByDescending { it.value }.take(12).joinToString { "${it.key}=${it.value}" }); fieldChanges.clear()
                System.err.println("RIFF_RECOMPOSE t=${(System.nanoTime() - started) / 1_000_000_000}s ran=$ran top: $top")
            }
        }, "RiffRecompositionLog").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }
}
