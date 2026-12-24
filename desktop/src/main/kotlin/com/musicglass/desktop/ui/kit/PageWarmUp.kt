package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Page switching (23 December 2026): in the running app the first visit to each main page froze for 70 to 230 ms in
 * one frame while Riff itself waited: the graphics card was meeting that page's drawing for the first time. A page
 * built ahead of its first visit is laid out but never drawn, so the click paid for it.
 *
 * Each prepared page is therefore drawn once, beneath the window's opaque black backdrop
 * ([RiffShellSurface]'s `under`), where nothing of it shows: first half faded, as a layer, which is how a page switch
 * draws it, and then directly, which is how it is drawn at rest. It is the page itself, not a stand-in, so its covers
 * reach the card too. Library, Podcasts, Radio and Search take their turn while the start-up logo still covers the window
 * ([prepareBeneathLogo]): the owner's first click comes about a second after it, too soon for idle time. The rest wait
 * until Riff is idle.
 */
@androidx.compose.runtime.Stable
internal class PageWarmUp {
    /** The page being drawn out of sight: it records itself ([recordPage]) instead of staying undrawn. */
    var route by mutableStateOf<WorkspaceRoute?>(null)
        private set
    /** How strongly the recorded page is drawn beneath the backdrop; null while there is nothing to draw. */
    var strength by mutableStateOf<Float?>(null)
        private set
    /** True while the start-up logo waits, covering the window, for the first pages to be built and drawn. */
    var beneathLogo by mutableStateOf(false)
        private set
    private val logoPages = MutableStateFlow(false)
    /**
     * The section the rail shows as chosen beneath the logo, instead of the real one. A page change also moves the rail's
     * lens and swaps its icons, and the first time cost the graphics card as much as the page did.
     */
    var rehearsedSection by mutableStateOf<RailSection?>(null)
    /** When the mouse was last pressed, moved or scrolled anywhere in the workspace ([notesInput]). */
    @Volatile var lastInputAtMs = 0L
        private set
    fun noteInput() { lastInputAtMs = System.currentTimeMillis() }
    var layer: GraphicsLayer? = null
    /** The ground each hidden page would have, which it does not set while it is hidden ([ProvidePageGround]). */
    val grounds = HashMap<WorkspaceRoute, PageGroundSpec>()

    /** Called by the logo: waits for [logoPagesDone], [LOGO_LIMIT_MS] at most. */
    suspend fun prepareBeneathLogo() {
        beneathLogo = true
        try { withTimeoutOrNull(LOGO_LIMIT_MS) { logoPages.first { it } } } finally { beneathLogo = false }
    }

    fun logoPagesDone() { logoPages.value = true }

    /** Draws [page] over a few frames, and stops between them once Riff is no longer [idle]. */
    suspend fun draw(page: WorkspaceRoute, idle: () -> Boolean = { true }) {
        if (layer == null || route != null || !idle()) return
        try {
            route = page
            drawnFrame()
            for (step in floatArrayOf(HALF_FADED, 1f)) {
                if (!idle()) return
                strength = step
                drawnFrame()
            }
            com.musicglass.desktop.StartupTrace.mark("page-drawn-${page.name}")
        } finally {
            strength = null
            route = null
            // Lets go of the page's pictures.
            layer?.record(Density(1f), LayoutDirection.Ltr, IntSize(1, 1)) {}
        }
    }

    /** The first call ends as the next frame begins, the second once that frame has been drawn. */
    private suspend fun drawnFrame() = repeat(2) { withFrameNanos {} }

    private companion object {
        const val HALF_FADED = 0.5f
        /**
         * With Home, the first three pages took 2.1 to 3 s after a real start on the owner's laptop, and Search adds a little.
         * Whatever is not done by then waits until Riff is idle. It was 3 s until Search was added.
         */
        const val LOGO_LIMIT_MS = 3_400L
    }
}

/**
 * Tells the warm-up that Riff is in use. It only watches. The pages alone are not enough: a press on the rail became known
 * once the route changed, and Search (824 ms) and Settings (1.4 s) were built between the press and the page it opened.
 */
internal fun Modifier.notesInput(warmUp: PageWarmUp?): Modifier = if (warmUp == null) this else pointerInput(warmUp) {
    awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); warmUp.noteInput() } }
}

internal val LocalPageWarmUp = staticCompositionLocalOf<PageWarmUp?> { null }

/** Where a hidden page leaves the ground it would have, for [PageWarmUp]. */
internal val LocalHiddenPageGround = staticCompositionLocalOf<((PageGroundSpec) -> Unit)?> { null }

/** Records the page into the warm-up's layer while it is [page]'s turn. A [hidden] page is only recorded, never shown. */
internal fun ContentDrawScope.recordPage(warmUp: PageWarmUp?, page: WorkspaceRoute, hidden: Boolean) {
    val layer = warmUp?.layer
    if (layer == null || warmUp.route != page) { drawContent(); return }
    layer.record { this@recordPage.drawContent() }
    if (!hidden) drawContent()
}

/** Draws the page whose turn it is. Its place is beneath an opaque backdrop. */
@Composable
internal fun PageWarmUpDraw(warmUp: PageWarmUp, modifier: Modifier = Modifier) {
    val layer = rememberGraphicsLayer()
    DisposableEffect(warmUp, layer) {
        warmUp.layer = layer
        onDispose { if (warmUp.layer === layer) warmUp.layer = null }
    }
    Box(modifier.fillMaxSize().drawBehind {
        val strength = warmUp.strength ?: return@drawBehind
        warmUp.grounds[warmUp.route]?.let { drawFading(resolvePageGround(it), strength) }
        layer.alpha = strength
        drawLayer(layer)
    })
}
