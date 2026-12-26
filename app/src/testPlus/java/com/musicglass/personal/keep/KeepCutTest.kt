package com.musicglass.personal.keep

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.musicglass.personal.VideoZoom
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A part of a video as a file of its own, the moving picture it can be, and how far a picture can be drawn up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeepCutTest {
    @get:Rule val files = TemporaryFolder()
    private val here = Executor { it.run() }
    private val store by lazy { KeepStore(files.root, here) }
    private val video = Kept("yt:a", film = true, "A walk", "Someone", seconds = 60, high = 720, source = "UC1")

    @Test fun aPartIsAFileOfItsOwn() {
        val part = video.outside(cut = KeptCut(5_000, 9_000)); val moving = video.outside(cut = KeptCut(5_000, 9_000, moving = true)); assertEquals(3, setOf(video.outside().id, part.id, moving.id).size); assertEquals("yt:a", part.media); assertEquals(4_000L, part.cut!!.lengthMs)
        store.add(listOf(part, moving)); assertEquals(listOf(part.cut, moving.cut), listOf(part.id, moving.id).map { KeepStore(files.root, here).of(it)!!.cut }); assertNull(video.cut)
    }
    @Test fun aPartIsCutWithoutLoadingTheRest() { val loaded = mutableListOf<String>(); val cut = mutableListOf<KeptCut?>()
        val run = KeepRun(store, OkHttpClient(), { KeepPlan(listOf(KeepFile(KeepStore.MEDIA, "", length = 3) { loaded += it.toString(); kotlinx.coroutines.flow.flowOf("abc".toByteArray()) })) }, { Long.MAX_VALUE }, { true }, retryMs = 1, make = { _, _, _, _ -> error("the whole video was made") }, drop = {},
            cuts = { true }, cut = { one, _, begun, progress -> cut += one.cut; begun("content://half"); progress(1f); "content://part" to 7L })
        val part = video.outside(cut = KeptCut(5_000, 9_000)); store.add(listOf(part)); assertTrue(runBlocking { run.run() }); assertEquals(listOf<KeptCut?>(part.cut), cut); assertTrue(loaded.isEmpty()); val now = store.of(part.id)!!; assertEquals(KeepState.Done, now.state); assertEquals("content://part", now.out); assertEquals(7L, now.size)
    }

    @Test fun fewColoursStayAsTheyAre() { val counts = IntArray(1 shl 15); counts[31 shl 10] = 5; counts[31 shl 5] = 9; counts[31] = 1; assertEquals(setOf(0xFF0000, 0x00FF00, 0x0000FF), gifColours(counts).toSet()); assertEquals(1, gifColours(IntArray(1 shl 15)).size) }
    @Test fun manyColoursBecomeAPalette() { val counts = IntArray(1 shl 15) { 1 }; val colours = gifColours(counts); assertTrue("${colours.size}", colours.size in 200..255); assertTrue(colours.all { it in 0..0xFFFFFF }) }

    /** Read back by the reader below, which knows nothing of the writer. */
    @Test fun aMovingPictureCanBeReadAgain() { val w = 64; val h = 48
        val first = IntArray(w * h) { at -> val x = at % w; val y = at / w; (0xFF shl 24) or (x * 4 shl 16) or (y * 5 shl 8) or ((x * y) and 255) }
        val second = first.copyOf().also { for (y in 10 until 20) for (x in 10 until 20) it[y * w + x] = 0xFFFFFFFF.toInt() }; val out = ByteArrayOutputStream(); GifWriter(out, w, h, 10).apply { frame(first); frame(second); end() }
        val gif = GifReader(ByteArrayInputStream(out.toByteArray())); assertEquals(w to h, gif.width to gif.height); assertEquals(2, gif.frames.size); assertEquals(listOf(10, 10), gif.waits)
        fun far(a: Int, b: Int) = maxOf(abs((a shr 16 and 255) - (b shr 16 and 255)), abs((a shr 8 and 255) - (b shr 8 and 255)), abs((a and 255) - (b and 255)))
        listOf(first, second).forEachIndexed { at, wanted -> val worst = wanted.indices.maxOf { far(wanted[it], gif.frames[at][it]) }; val mean = wanted.indices.sumOf { far(wanted[it], gif.frames[at][it]) } / wanted.size; assertTrue("picture $at: worst $worst, mean $mean", worst < 90 && mean < 20) }
        assertEquals(0xFFFFFF, gif.frames[1][15 * w + 15] and 0xF8F8F8 or 0x070707)
    }

    @Test fun aRoundPictureCanBeDrawnUpFurther() { fun drawn(most: Float?) = (if (most == null) VideoZoom() else VideoZoom(most)).apply { screen = Size(1000f, 500f); picture = Size(1000f, 500f); repeat(40) { zoomBy(1.5f, Offset(500f, 250f)) } }.scale
        val usual = drawn(null); val far = drawn(30f); assertTrue("$usual, $far", far > usual * 1.5f); assertFalse(far > 30.01f) }
}

/** The least that can read a GIF: whole pictures laid over each other, each with colours of its own. */
private class GifReader(private val from: InputStream) { val width: Int; val height: Int; val frames = mutableListOf<IntArray>(); val waits = mutableListOf<Int>()
    private fun one() = from.read().also { check(it >= 0) { "It ends too soon" } }
    private fun two() = one() or (one() shl 8)
    private fun blocks(): ByteArray { val all = ByteArrayOutputStream(); while (true) { val n = one(); if (n == 0) return all.toByteArray(); repeat(n) { all.write(one()) } } }
    init { check(String(ByteArray(6) { one().toByte() }) == "GIF89a"); width = two(); height = two(); check(one() and 0x80 == 0); one(); one(); var clear = -1; val paper = IntArray(width * height)
        while (true) when (val what = one()) { 0x3B -> break
            0x21 -> { val kind = one(); if (kind == 0xF9) { check(one() == 4); val bits = one(); waits += two(); val none = one(); clear = if (bits and 1 == 1) none else -1; check(one() == 0) } else blocks() }
            0x2C -> { check(two() == 0 && two() == 0 && two() == width && two() == height); val bits = one(); check(bits and 0x80 != 0); val colours = IntArray(2 shl (bits and 7)) { (one() shl 16) or (one() shl 8) or one() }; val least = one(); val dots = unpack(blocks(), least)
                check(dots.size == paper.size) { "${dots.size} dots" }; dots.forEachIndexed { at, dot -> if (dot != clear) paper[at] = colours[dot] }; frames += paper.copyOf() }
            else -> error("Block $what") } }
    private fun unpack(data: ByteArray, least: Int): List<Int> { val out = ArrayList<Int>(); val clear = 1 shl least; var size = least + 1; val table = ArrayList<List<Int>>(); var last: List<Int>? = null; var bit = 0
        fun begin() { table.clear(); repeat(clear + 2) { table += if (it < clear) listOf(it) else emptyList() }; size = least + 1; last = null }
        begin(); while (true) { var code = 0; repeat(size) { code = code or ((data[bit shr 3].toInt() shr (bit and 7) and 1) shl it); bit++ }
            if (code == clear) { begin(); continue }; if (code == clear + 1) return out; val before = last; val now = if (code < table.size) table[code] else before!! + before.first(); out += now
            if (before != null && table.size < 4096) table += before + now.first(); if (table.size == 1 shl size && size < 12) size++; last = now } }
}
