package com.musicglass.personal

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Lets one request through every [GAP_MS], in the order they came. YouTube refuses an app that asks too often. */
internal class RequestLine(private val runtime: RuntimeDependencies) {
    private val line = Mutex()
    private var lastMs = Long.MIN_VALUE / 2
    suspend fun wait() = line.withLock {
        val waitMs = (lastMs + GAP_MS - runtime.clocks.monotonicMillis()).coerceAtLeast(0L)
        if (waitMs > 0L) runtime.wait(waitMs)
        lastMs = runtime.clocks.monotonicMillis()
    }
    private companion object { const val GAP_MS = 800L }
}
