package com.musicglass.personal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * While something plays over the start that is not to stumble (the intro of Riff 1.0), heavy work that can wait does:
 * the web engine and the solver would take the cores the film needs. Nothing holds it in Riff Lite.
 */
internal object QuietStart {
    private val held = MutableStateFlow(false)
    fun hold(on: Boolean) { held.value = on }
    /** Returns once nothing plays, and in any case after [MOST_MS]. */
    suspend fun over() { withTimeoutOrNull(MOST_MS) { held.first { !it } } }
    private const val MOST_MS = 30_000L
}
