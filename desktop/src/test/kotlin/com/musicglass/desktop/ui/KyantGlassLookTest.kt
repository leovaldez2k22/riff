package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R3.22: the phone's `KyantProofTest` and `RiffLiquidToggleTest.theGlassFollowsTheUsersIntensityAndFrost`,
 * ported. The look's numbers stay finite, not negative and within the piece it draws in.
 */
class KyantGlassLookTest {
    @Test fun theGlassFollowsTheUsersIntensityAndFrost() {
        val defaults = kyantGlassLook(intensity = 1.5f, frosted = true, frost = .1f)
        assertEquals(24f, defaults.heightDp, 1e-4f); assertEquals(48f, defaults.amountDp, 1e-4f)
        assertEquals(2f + .1f * 24f, defaults.blurDp, 1e-4f)
        val plain = kyantGlassLook(intensity = 0f, frosted = false, frost = 1.5f)
        assertEquals(KyantGlassLook(2f, 0f, 0f), plain, "no bend at 0 %, and frost off means only the base blur")
        val bad = kyantGlassLook(Float.NaN, true, Float.POSITIVE_INFINITY)
        assertTrue(bad.heightDp == 0f && bad.blurDp == 2f)
    }

    @Test fun theLookIsClampedToThePhonesRange() {
        val over = kyantGlassLook(9f, true, 9f)
        assertEquals(1.5f * 16f, over.heightDp, 1e-4f)
        assertEquals(1.5f * 32f, over.amountDp, 1e-4f)
        assertEquals(2f + 1.5f * 24f, over.blurDp, 1e-4f)
        val negative = kyantGlassLook(-2f, true, -3f)
        assertEquals(KyantGlassLook(2f, 0f, 0f), negative)
    }

    @Test fun aLensFitsThePiece() {
        assertEquals(30f to 60f, kyantProofLens(30f, 60f, 400f, 160f))
        assertEquals(80f to 160f, kyantProofLens(500f, 500f, 400f, 160f), "height at most half the shorter side, amount at most that side")
    }

    @Test fun badNumbersDrawNoLens() {
        assertEquals(0f to 0f, kyantProofLens(-3f, Float.NaN, 400f, 160f))
        assertEquals(0f to 0f, kyantProofLens(30f, 60f, Float.POSITIVE_INFINITY, Float.NaN))
    }

    @Test fun aNarrowPieceClampsByItsWidth() {
        assertEquals(10f to 20f, kyantProofLens(30f, 60f, 20f, 400f))
    }
}
