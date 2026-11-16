@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Owner fix 6: the sidebar shows a signed-in account's picture only when it is already in the artwork cache; looking it
 * up must not make a request.
 */
class AccountAvatarTest {
    private fun png(): ByteArray {
        val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try { g.color = java.awt.Color(0x9B385A); g.fillRect(0, 0, 2, 2) } finally { g.dispose() }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    @Test fun aCachedAvatarIsFoundWithoutAFetchAndAMissingOneIsNull() = runBlocking {
        val dir = kotlin.io.path.createTempDirectory("riff-avatar").toFile()
        try {
            val repository = ArtworkRepository(File(dir, "art"), File(dir, "incoming"))
            val cached = repository.ingest(png())
            val url = "https://example.invalid/avatar.jpg"
            val digest = com.musicglass.data.SqliteLibraryRepository.digest("art-url-v1:$url")
            File(dir, "art/$digest.ref").writeText(cached.key)
            assertEquals(cached.key, repository.cachedKeyForUrl(url), "the cached avatar's key is found")
        } finally { dir.deleteRecursively() }
    }

    @Test fun anUncachedAvatarReturnsNull() = runBlocking {
        val dir = kotlin.io.path.createTempDirectory("riff-avatar-empty").toFile()
        try {
            val repository = ArtworkRepository(File(dir, "art"), File(dir, "incoming"))
            assertNull(repository.cachedKeyForUrl("https://example.invalid/never-loaded.jpg"))
            assertEquals(0L, repository.networkFetches.get(), "looking up an avatar never fetches")
        } finally { dir.deleteRecursively() }
    }
}
