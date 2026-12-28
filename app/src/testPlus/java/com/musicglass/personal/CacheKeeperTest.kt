package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How large the cache may be on which phone. */
class CacheKeeperTest {
    private val gb = 1024L * 1024 * 1024
    @Test fun `a fifth of what is spare, within its bounds`() {
        // 128 GB phone: 6.4 GB do not count. 26.4 free leaves 20 spare.
        assertEquals(4 * gb, cacheLimit(0, 26 * gb + gb * 2 / 5, 0, 128 * gb), )
        assertEquals("What the cache holds counts as spare, so filling it does not shrink it", cacheLimit(0, 30 * gb, 0, 128 * gb), cacheLimit(0, 27 * gb, 3 * gb, 128 * gb))
        assertEquals(CACHE_MOST, cacheLimit(0, 400 * gb, 0, 512 * gb)); assertEquals(CACHE_LEAST, cacheLimit(0, gb, 0, 128 * gb)); assertEquals(CACHE_LEAST, cacheLimit(0, 0, 0, 0))
        assertTrue(cacheLimit(0, 12 * gb, 0, 64 * gb) < cacheLimit(0, 20 * gb, 0, 64 * gb))
    }
    @Test fun `a chosen size stands`() { CACHE_SIZES.drop(1).forEach { assertEquals(it, cacheLimit(it, gb, 0, 64 * gb)) } }
    private fun assertEquals(want: Long, have: Long, @Suppress("UNUSED_PARAMETER") near: Unit = Unit) = assertTrue("$want $have", kotlin.math.abs(want - have) < 1024)
}
