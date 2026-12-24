package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * G21 (23 December 2026): a part of a page's list that takes the place of its loading line. It fades in when it joins a list
 * that is already on screen, and the loading line fades out; what scrolls into view or is there from the start just shows.
 */
internal fun LazyListScope.softItem(key: Any, content: @Composable LazyItemScope.() -> Unit) = item(key = key) {
    Column(softly()) { content() }
}

@Composable
internal fun LazyItemScope.softly(): Modifier {
    val motion = LocalMotionPolicy.current
    return if (motion.reduced) Modifier.fillMaxWidth()
    else Modifier.fillMaxWidth().animateItem(fadeInSpec = GlassMotion.timed(GlassMotion.screenMs, motion), placementSpec = null,
        fadeOutSpec = GlassMotion.leaving(GlassMotion.pageOutMs, motion))
}

/** A row of a list that can change while it is seen: the rows below a removed one slide up instead of jumping (problem 14). */
@Composable
internal fun LazyItemScope.sliding(): Modifier {
    val motion = LocalMotionPolicy.current
    return if (motion.reduced) Modifier
    else Modifier.animateItem(fadeInSpec = null, placementSpec = GlassMotion.timed(GlassMotion.selectionMs, motion), fadeOutSpec = GlassMotion.leaving(GlassMotion.pageOutMs, motion))
}
