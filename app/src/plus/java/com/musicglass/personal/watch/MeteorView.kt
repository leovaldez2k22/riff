package com.musicglass.personal.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.opengl.GLES20
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlinx.coroutines.CompletableDeferred

/**
 * One crossing between Listen and Watch. It is drawn on a thread of its own, so it stays smooth while the other side is
 * built under it. [old] is what the screen showed, null when the chooser has covered it already: then the shower begins with the way through the sky; [land] brings the new page, and without it the sky opens onto it.
 */
internal class MeteorCrossing(val old: Bitmap?, val back: Boolean, val lengthMs: Float, val light: Boolean) {
    @Volatile var new: Bitmap? = null; private set
    @Volatile var ready = false; private set
    /** The first picture stands on the screen; false when this phone could not draw it. */
    val begun = CompletableDeferred<Boolean>()
    val over = CompletableDeferred<Unit>()
    /** The new side stands under the sky, filled or not. */
    @Volatile var built = false
    fun land(page: Bitmap?) { new = page; ready = true }
}

/** On a surface of its own over the window: the pictures reach the screen even while the app is busy building the other side. */
internal class MeteorView(context: Context, private val crossing: MeteorCrossing) : SurfaceView(context), SurfaceHolder.Callback {
    private var painter: MeteorPainter? = null
    init { setZOrderOnTop(true); holder.setFormat(PixelFormat.TRANSLUCENT); holder.addCallback(this) }
    override fun surfaceCreated(holder: SurfaceHolder) = Unit
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (painter != null) return
        // The sky is soft and the pages are moving: fewer dots than the screen has cost nothing to see.
        val wide = if (crossing.light) LIGHTS_FEW else LIGHTS_FULL
        if (width > wide && !sized) { sized = true; holder.setFixedSize(wide, height * wide / width); return }
        val step = FramePace.stepOf(screenRate(context)); runCatching { holder.surface.setFrameRate(1e9f / step, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }
        painter = MeteorPainter(holder.surface, width, height, crossing, step).also { it.start() }
    }
    private var sized = false
    /** The surface goes with this call, so the thread must have let go of it first. */
    override fun surfaceDestroyed(holder: SurfaceHolder) { painter?.run { stopped = true; join(LETS_GO_MS) }; crossing.begun.complete(false); crossing.over.complete(Unit) }
    private companion object { const val LETS_GO_MS = 500L }
}

/** A step below this belongs to a screen faster than 60 pictures a second. */
private const val FAST_NS = 12_000_000L

/** How long the shower takes to cover the chooser. */
internal const val METEOR_COMES_MS = 380f

private class MeteorPainter(surface: Surface, width: Int, height: Int, private val crossing: MeteorCrossing, private val step: Long) : LightThread("riff-meteors", surface, width, height) {
    private val high = 360f * height / width; private val show = MeteorShow(crossing.back, high, crossing.light)
    private val old = show.pieces(); private val new = show.pieces(); private val lights = MeteorLights().also { it.high = high }
    private val planet = FloatArray(3)
    private val corners = floats(4 * 8)
    private companion object { val PIECE_SPOTS = arrayOf("z", "r", "o", "h"); /** So many pictures too late in one crossing, and the next ones are drawn with less in them. */ const val MISSES = 6; @Volatile var spares = false
        /** So many too late at the speed of a fast screen, and it goes on at half of it, also the next time. */ const val STUMBLES = 3; @Volatile var halves = false }
    /** How sharp the sky's soft light is. It never changes on the way: that was seen as a stumble of its own (owner, 29 December). */
    private val fine = if (spares) .18f else .22f

    override fun ended() { crossing.begun.complete(false); crossing.over.complete(Unit) }

    private val born = System.nanoTime()
    override fun paint() {
        val soft = program(MeteorShaders.PLAIN_VERTEX, MeteorShaders.SOFT, "a"); val sharp = program(MeteorShaders.PLAIN_VERTEX, MeteorShaders.SHARP, "a"); val fade = program(MeteorShaders.PLAIN_VERTEX, MeteorShaders.FADE, "a")
        val piece = program(MeteorShaders.PIECE_VERTEX, MeteorShaders.PIECE, "a", "u", "l"); val glow = GlowPainter()
        var released: Float? = null; val before = crossing.old?.let(::picture) ?: 0; var after = 0
        val sky = texture(); val frame = IntArray(1); GLES20.glGenFramebuffers(1, frame, 0); var skyWide = 0; var skyHigh = 0
        val pace = FramePace(if (halves && step < FAST_NS) step * 2 else step); var started = 0L; var frames = 0; var worst = 0L; show.few = show.few || spares
        while (!stopped) {
            pace.rests(System.nanoTime()).let { if (it > 0) sleep(it / 1_000_000, (it % 1_000_000).toInt()) }
            // Everything stands where it belongs at the moment it will be seen, not at the one it is drawn.
            val begun = System.nanoTime(); if (pace.step < FAST_NS && pace.missed >= STUMBLES) { halves = true; pace.slower() }; val now = pace.next(begun); if (started == 0L) started = now
            if (after == 0) crossing.new?.let { after = picture(it) }
            val from = if (before == 0) (METEOR_HOLD - .05f) * crossing.lengthMs else 0f; val passed = (now - started) / 1e6f
            if (released == null && meteorReleased(passed + from, crossing.ready, crossing.built, crossing.lengthMs)) released = passed + from
            val moment = meteorMoment(passed + from, released, crossing.lengthMs); val t = moment.t
            if (t >= 1f) break
            // The sky, its soft light small and then everything sharp over it.
            val wide = (width * fine).toInt().coerceAtLeast(1); val tall = (height * fine).toInt().coerceAtLeast(1)
            if (skyWide != wide) { skyWide = wide; skyHigh = tall; GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sky); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, wide, tall, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]); GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, sky, 0) }
            show.planet(moment, planet); GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]); full(soft, skyWide, skyHigh) { sky(it, skyWide, skyHigh, moment) }
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sky); full(sharp, width, height) { sky(it, width, height, moment) }
            GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glUseProgram(piece)
            if (after != 0 && t >= METEOR_HOLD - .06f) { val here = new.filter { show.land(it, t) }.sortedBy { it.depth }; if (before != 0 && t < .8f) pieces(piece, before, old.filter { show.leave(it, t) }.sortedBy { it.depth }); pieces(piece, after, here) }
            else if (before != 0 && t < .8f) pieces(piece, before, old.filter { show.leave(it, t) }.sortedBy { it.depth })
            lights.clear(); show.lights(lights, moment, if (before != 0) old else emptyList(), if (after != 0) new else emptyList()); glow.draw(lights)
            // At the end the page itself shows through. Where its picture never came, the sky opens sooner.
            // Over the chooser it comes in softly.
            val come = if (before == 0) MeteorShow.seg(passed, 0f, METEOR_COMES_MS) else 1f; val left = come * (1 - if (after != 0) MeteorShow.seg(t, .92f, 1f) else MeteorShow.seg(t, .62f, .95f))
            if (left < 1f) { GLES20.glBlendFunc(GLES20.GL_ZERO, GLES20.GL_SRC_ALPHA); full(fade, width, height) { GLES20.glUniform1f(GLES20.glGetUniformLocation(it, "o"), left) } }
            frames++; if (frames > 1) worst = maxOf(worst, System.nanoTime() - begun)
            if (!swapFor(now)) break; if (crossing.begun.complete(true)) Log.i("RiffLights", "meteors began after ${(System.nanoTime() - born) / 1_000_000} ms")
        }
        Log.i("RiffLights", "meteors frames=$frames missed=${pace.missed} worst=${worst / 1_000_000}ms fewer=${show.few} step=${pace.step / 100_000}"); if (pace.missed >= MISSES) spares = true
    }

    private fun sky(program: Int, w: Int, h: Int, moment: MeteorMoment) {
        fun at(name: String) = spot(program, name)
        GLES20.glUniform2f(at("R"), w.toFloat(), h.toFloat()); GLES20.glUniform1f(at("T"), (moment.t + moment.held) * 2.6f + 1.4f); GLES20.glUniform1f(at("m"), if (crossing.back) -1f else 1f)
        GLES20.glUniform1f(at("au"), MeteorShow.seg(moment.t, .02f, .3f)); GLES20.glUniform1f(at("pl"), 1f); GLES20.glUniform3f(at("C"), planet[0], planet[1], planet[2]); GLES20.glUniform1i(at("S"), 0)
    }
    private fun pieces(program: Int, page: Int, all: List<MeteorPiece>) {
        GLES20.glUseProgram(program); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, page); val spot = IntArray(4) { spot(program, PIECE_SPOTS[it]) }
        for (p in all) { val turned = p.round > 0f; corners.position(0)
            for (n in 0 until 4) { corners.put(p.corners, n * 4, 4); val x = n % 2; val y = n / 2; corners.put((p.left + p.width * x) / 360f); corners.put((p.top + p.height * y) / high); corners.put(x * 2f - 1); corners.put(y * 2f - 1) }
            for (n in 0..2) { corners.position(n * 4 - if (n == 2) 2 else 0); GLES20.glEnableVertexAttribArray(n); GLES20.glVertexAttribPointer(n, if (n == 0) 4 else 2, GLES20.GL_FLOAT, false, 32, corners) }
            GLES20.glUniform2f(spot[0], p.width / 2, p.height / 2); GLES20.glUniform1f(spot[1], if (turned) max(.5f, p.round) else 0f); GLES20.glUniform1f(spot[2], p.alpha); GLES20.glUniform1f(spot[3], p.sheen); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4) }
        GLES20.glDisableVertexAttribArray(1); GLES20.glDisableVertexAttribArray(2)
    }
}
