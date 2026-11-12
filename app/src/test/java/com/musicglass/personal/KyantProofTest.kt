package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Test

/** Kyant Phase 6.3: the diagnostic lens's numbers stay finite, not negative and within the button. */
class KyantProofTest {
    @Test fun aLensFitsTheButton() {
        assertEquals(30f to 60f, kyantProofLens(30f, 60f, 400f, 160f))
        assertEquals("height at most half the shorter side, amount at most that side", 80f to 160f, kyantProofLens(500f, 500f, 400f, 160f))
    }
    @Test fun badNumbersDrawNoLens() {
        assertEquals(0f to 0f, kyantProofLens(-3f, Float.NaN, 400f, 160f))
        assertEquals(0f to 0f, kyantProofLens(30f, 60f, Float.POSITIVE_INFINITY, Float.NaN))
    }
}
