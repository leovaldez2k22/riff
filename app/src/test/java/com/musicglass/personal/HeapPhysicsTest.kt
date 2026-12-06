package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/** 0.46.0, item 9: the heap comes to rest, stays inside, and is the same every time. */
class HeapPhysicsTest {
    private fun HeapWorld.inside(why: String) = bodies.forEach { b ->
        assertTrue("$why: below the floor ${b.y}", b.y + b.half * .98f <= height + 3f); assertTrue("$why: beyond a wall ${b.x}", b.x >= b.half - 3f && b.x <= width - b.half + 3f) }
    /** How deep two of them are in each other, at worst. */
    private fun HeapWorld.deepest(): Float { var worst = 0f
        for (i in bodies.indices) for (j in i + 1 until bodies.size) { val a = bodies[i]; val b = bodies[j]
            if (a.ball) worst = maxOf(worst, a.half + b.half - hypot(a.x - b.x, a.y - b.y))
            else if (hypot(a.x - b.x, a.y - b.y) < minOf(a.half, b.half)) worst = 99f }
        return worst }

    @Test fun aThousandHeapsComeToRestInsideWithinFourSeconds() {
        val random = Random(46); var slowest = 0; var deep = 0f; var high = 0; var late = 0; var speed = 0f
        repeat(1000) { n ->
            val balls = n % 3 == 0; val width = listOf(360f, 393f, 412f, 600f)[n % 4]; val height = 240f + random.nextInt(200)
            val count = 1 + random.nextInt(if (balls) HEAP_ARTISTS else HEAP_COVERS); val time = List(count) { (1000 * Math.pow(random.nextDouble(), 3.0)).toLong() * 1000 + 1 }.sortedDescending()
            val world = heapFalling(heapSizes(time, width, height, balls), width, height, balls); var steps = 0
            var last = emptyList<Pair<Float, Float>>(); while (!world.resting && steps < 1000) { last = world.bodies.map { it.x to it.y }; world.step(); steps++; if (steps % 10 == 0) world.inside("heap $n step $steps") }
            if (steps > 240) late++; slowest = maxOf(slowest, steps); world.inside("heap $n"); deep = maxOf(deep, world.deepest()); if (steps >= HeapWorld.MOST) { high++; speed = maxOf(speed, world.bodies.zip(last).maxOf { (b, l) -> hypot(b.x - l.first, b.y - l.second) } * 60) }
        }
        println("slowest $slowest steps, $late over four seconds, $high at the limit and then no faster than $speed, deepest $deep dp")
        assertTrue("$slowest steps", slowest <= HeapWorld.MOST); assertTrue("$late took longer than four seconds", late <= 20); assertTrue("$deep dp into each other", deep < 6f); assertTrue("$speed dp a second when it was stopped", speed < 90f)
    }
    @Test fun theSameCoversMakeTheSameHeap() {
        val sizes = heapSizes(List(14) { 4_000_000L / (it + 1) }, 393f, 375f, false)
        val (one, two) = List(2) { heapFalling(sizes, 393f, 375f, false).also(HeapWorld::settle) }
        one.bodies.zip(two.bodies).forEach { (a, b) -> assertEquals(a.x, b.x, 0f); assertEquals(a.y, b.y, 0f); assertEquals(a.angle, b.angle, 0f) }
    }
    @Test fun itDoesNothingAtRestUntilItIsStirred() {
        val world = heapFalling(heapSizes(List(8) { 1000L }, 393f, 375f, false), 393f, 375f, false).also(HeapWorld::settle)
        val before = world.bodies.map { it.x to it.y }; repeat(100) { world.step() }; assertTrue(world.resting); assertEquals(before, world.bodies.map { it.x to it.y })
        world.tilt(.05f); assertTrue("a hand that is not quite steady", world.resting); world.tilt(.8f); assertFalse(world.resting)
        repeat(HeapWorld.MOST) { world.step() }; assertTrue("they slid", world.bodies.map { it.x }.average() > before.map { it.first }.average() + 3); world.inside("tilted")
    }
    @Test fun oneIsPickedUpAndThrownAndStaysInside() {
        val world = heapFalling(heapSizes(List(10) { 1000L }, 393f, 375f, false), 393f, 375f, false).also(HeapWorld::settle)
        val b = world.bodies.minBy { it.y }; assertSame(b, world.at(b.x, b.y)); world.grab(b, b.x + 5, b.y)
        repeat(40) { world.drag(200f, 60f); world.step() }; assertTrue("it follows the finger: ${b.x}, ${b.y}", abs(b.x + 5 - 200) < 25 && abs(b.y - 60) < 25); assertFalse(world.resting)
        repeat(6) { world.drag(200f + it * 60, 60f); world.step() }; world.release(); repeat(HeapWorld.MOST) { world.step(); world.inside("thrown") }; assertTrue(world.resting)
    }
    @Test fun theAreaFollowsTheTime() {
        val sizes = heapSizes(listOf(4_000_000L, 1_000_000L, 1L), 393f, 900f, false); assertTrue(sizes.all { it in HEAP_LEAST..190f })
        val even = heapSizes(List(14) { 1000L }, 393f, 375f, false); assertEquals(1, even.distinct().size); assertEquals(393 * 375 * .56f, even.sumOf { (it * it).toDouble() }.toFloat(), 300f)
        val spread = heapSizes(listOf(400L, 200L, 200L, 200L, 200L, 200L, 200L, 200L, 200L), 393f, 375f, false); assertEquals(2f, spread[0] * spread[0] / (spread[1] * spread[1]), .05f)
        assertTrue(heapSizes(emptyList(), 393f, 375f, false).isEmpty())
    }
}
