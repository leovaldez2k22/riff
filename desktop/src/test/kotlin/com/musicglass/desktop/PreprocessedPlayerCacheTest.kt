package com.musicglass.desktop

import org.junit.Test
import java.io.File
import kotlin.test.*

/** Android PreprocessedPlayerCacheTest's cases, for desktop's copy (night of 23 November 2026). */
class PreprocessedPlayerCacheTest {
    private val key = "a".repeat(40)
    private fun withCache(maxChars: Int = 8 * 1024 * 1024, block: (File, PreprocessedPlayerCache, () -> Unit) -> Unit) {
        val dir = kotlin.io.path.createTempDirectory("riff-players-").toFile()
        var now = 1_000_000L
        try { block(dir, PreprocessedPlayerCache(dir, maxEntries = 3, maxChars = maxChars) { now }) { now += 1_000 } } finally { dir.deleteRecursively() }
    }

    @Test fun aWrittenScriptIsReadBackAndOnlyTheLibrarysKeyShapeNamesAFile() = withCache { dir, cache, _ ->
        cache.write(key, "var player=1;")
        assertEquals("var player=1;", cache.read(key))
        cache.write("../../evil", "x"); cache.write("A".repeat(40), "x"); cache.write("a".repeat(39), "x")
        assertEquals(listOf("$key.js"), dir.list()!!.toList())
        assertNull(cache.read("../../evil"))
    }

    @Test fun anEmptyOrOversizedValueRemovesTheCopy() = withCache(maxChars = 10) { dir, cache, _ ->
        cache.write(key, "short"); assertNotNull(cache.read(key))
        cache.write(key, "x".repeat(11)); assertNull(cache.read(key)); assertFalse(File(dir, "$key.js").exists())
        cache.write(key, "short"); cache.write(key, null); assertNull(cache.read(key))
        File(dir, "$key.js").writeText("y".repeat(41)); assertNull(cache.read(key), "a file too large to be a kept script is dropped")
        assertFalse(File(dir, "$key.js").exists())
    }

    @Test fun onlyTheThreeNewestScriptsAndNoPartialFilesAreKept() = withCache { dir, cache, tick ->
        File(dir.also { it.mkdirs() }, "${"f".repeat(40)}.js.partial").writeText("half")
        for (c in "12345") { cache.write(c.toString().repeat(40), "script $c"); tick() }
        assertEquals(setOf("3", "4", "5").map { it.repeat(40) + ".js" }.toSet(), dir.list()!!.toSet())
        tick(); assertNotNull(cache.read("3".repeat(40)), "reading a script makes it newest")
        cache.write("6".repeat(40), "script 6")
        assertEquals(setOf("3", "5", "6").map { it.repeat(40) + ".js" }.toSet(), dir.list()!!.toSet())
    }
}
