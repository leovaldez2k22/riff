package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect

/**
 * PLAN.md Task 3.4: counts recompositions of the shell's regions for ShellRecompositionTest. [listener] is null in the
 * app, so a probe costs one read after each recomposition of its region.
 */
internal object RecompositionProbes {
    @Volatile var listener: ((String) -> Unit)? = null
}

/**
 * Reports [region] after each composition of the scope that calls it. It is inline so that it runs in that scope: a
 * probe of its own would be skipped when the region recomposes with the same arguments.
 */
@Suppress("NOTHING_TO_INLINE")
@Composable
internal inline fun recompositionProbe(region: String) {
    SideEffect { RecompositionProbes.listener?.invoke(region) }
}
