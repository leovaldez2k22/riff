package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Riff Lite says once that it has a new name, in the words the plan holds, and how to get the full Riff. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiteNameTest {
    @Test fun itSaysSoWithTheWayToTheFullRiff() {
        // The version that carries the new names is not built yet: until then nothing is said.
        val cards = Edition.updateCards(LAST_BEFORE_LITE)
        if (BuildConfig.VERSION_CODE <= LAST_BEFORE_LITE) { assertTrue(cards.isEmpty()); assertEquals("Riff is now Riff Lite", string(R.string.riff_is_now_lite)); return }
        assertEquals(listOf(WhatsNewCard("Riff is now Riff Lite", "Everything you have stays.", GET_OTHER, R.string.switch_get_plus)), cards)
    }
    @Test fun aLaterUpdateSaysNothing() = assertTrue(Edition.updateCards(BuildConfig.VERSION_CODE.coerceAtLeast(LAST_BEFORE_LITE + 1)).isEmpty())
}
