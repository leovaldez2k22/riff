package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals

/** Owner, 27 December 2026: pictures' memory is not trimmed on Intel graphics, whose driver then shows stray blocks. */
class SkiaGpuCacheTest {
    @Test fun intelKeepsItsPicturesAndOtherCardsAreTrimmedAsBefore() {
        val intel = "DirectX12\nVideo card: Intel(R) Iris(R) Xe Graphics"; val nvidia = "DirectX12\nVideo card: NVIDIA GeForce MX450"
        for (active in listOf(true, false)) assertEquals(INTEL_SKIA_GPU_CACHE_BYTES, skiaGpuCacheBytes(active, intel))
        for (info in listOf(nvidia, "")) {
            assertEquals(ACTIVE_SKIA_GPU_CACHE_BYTES, skiaGpuCacheBytes(true, info))
            assertEquals(MINIMIZED_SKIA_GPU_CACHE_BYTES, skiaGpuCacheBytes(false, info))
        }
    }
}
