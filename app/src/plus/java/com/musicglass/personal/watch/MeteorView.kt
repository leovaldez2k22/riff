package com.musicglass.personal.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLES20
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
    @Volatile var readyAt = 0L; private set
    /** The first picture stands on the screen; false when this phone could not draw it. */
    val begun = CompletableDeferred<Boolean>()
    val over = CompletableDeferred<Unit>()
    fun land(page: Bitmap?) { new = page; readyAt = System.nanoTime() }
}

internal fun meteorView(context: Context, crossing: MeteorCrossing) = LightView(context, if (crossing.light) LIGHTS_FEW else LIGHTS_FULL, { crossing.begun.complete(true) }, { crossing.begun.complete(false); crossing.over.complete(Unit) }) { surface, w, h -> MeteorPainter(surface, w, h, crossing) }

private class MeteorPainter(surface: SurfaceTexture, width: Int, height: Int, private val crossing: MeteorCrossing) : LightThread("riff-meteors", surface, width, height) {
    private val high = 360f * height / width; private val show = MeteorShow(crossing.back, high, crossing.light)
    private val old = show.pieces(); private val new = show.pieces(); private val lights = MeteorLights().also { it.high = high }
    private val planet = FloatArray(3)
    private val numbers = floats(lights.data.size)
    private val corners = floats(4 * 8)
    /** How sharp the sky's soft light is; lowered when a frame takes too long. */
    private var fine = .3f

    override fun ended() { crossing.begun.complete(false); crossing.over.complete(Unit) }

    override fun paint() {
        val soft = program(MeteorShaders.PLAIN_VERTEX, MeteorShaders.SOFT, "a"); val sharp = program(MeteorShaders.PLAIN_VERTEX, MeteorShaders.SHARP, "a"); val fade = program(MeteorShaders.PLAIN_VERTEX, MeteorShaders.FADE, "a")
        val piece = program(MeteorShaders.PIECE_VERTEX, MeteorShaders.PIECE, "a", "u", "l"); val light = program(MeteorShaders.LIGHT_VERTEX, MeteorShaders.LIGHT, "a", "u", "c", "d")
        val before = crossing.old?.let(::picture) ?: 0; var after = 0; val comet = texture(); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, COMET_WIDE, COMET_HIGH, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, ByteBuffer.wrap(MeteorShow.comet(COMET_WIDE, COMET_HIGH)).let { made -> ByteBuffer.allocateDirect(made.capacity()).put(made).also { it.position(0) } })
        val sky = texture(); val frame = IntArray(1); GLES20.glGenFramebuffers(1, frame, 0); var skyWide = 0; var skyHigh = 0
        val started = System.nanoTime(); var last = started; var slow = 0
        while (!stopped) {
            val now = System.nanoTime(); if (now - last > SLOW_NS && ++slow == 6) fine = .18f; last = now
            if (after == 0) crossing.new?.let { after = picture(it) }
            val ready = crossing.readyAt; val from = if (before == 0) (METEOR_HOLD - .05f) * crossing.lengthMs else 0f; val moment = meteorMoment((now - started) / 1e6f + from, if (ready == 0L) null else (ready - started) / 1e6f + from, crossing.lengthMs); val t = moment.t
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
            lights.clear(); show.lights(lights, moment, if (before != 0) old else emptyList(), if (after != 0) new else emptyList()); glow(light, comet)
            // At the end the page itself shows through. Where its picture never came, the sky opens sooner.
            val left = 1 - if (after != 0) MeteorShow.seg(t, .92f, 1f) else MeteorShow.seg(t, .62f, .95f)
            if (left < 1f) { GLES20.glBlendFunc(GLES20.GL_ZERO, GLES20.GL_SRC_ALPHA); full(fade, width, height) { GLES20.glUniform1f(GLES20.glGetUniformLocation(it, "o"), left) } }
            if (!swap()) break
        }
    }

    private fun sky(program: Int, w: Int, h: Int, moment: MeteorMoment) {
        fun at(name: String) = GLES20.glGetUniformLocation(program, name)
        GLES20.glUniform2f(at("R"), w.toFloat(), h.toFloat()); GLES20.glUniform1f(at("T"), (moment.t + moment.held) * 2.6f + 1.4f); GLES20.glUniform1f(at("m"), if (crossing.back) -1f else 1f)
        GLES20.glUniform1f(at("au"), MeteorShow.seg(moment.t, .02f, .3f)); GLES20.glUniform1f(at("pl"), 1f); GLES20.glUniform3f(at("C"), planet[0], planet[1], planet[2]); GLES20.glUniform1i(at("S"), 0)
    }
    private fun pieces(program: Int, page: Int, all: List<MeteorPiece>) {
        GLES20.glUseProgram(program); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, page); val spot = IntArray(4) { GLES20.glGetUniformLocation(program, "zroh"[it].toString()) }
        for (p in all) { val turned = p.round > 0f; corners.position(0)
            for (n in 0 until 4) { corners.put(p.corners, n * 4, 4); val x = n % 2; val y = n / 2; corners.put((p.left + p.width * x) / 360f); corners.put((p.top + p.height * y) / high); corners.put(x * 2f - 1); corners.put(y * 2f - 1) }
            for (n in 0..2) { corners.position(n * 4 - if (n == 2) 2 else 0); GLES20.glEnableVertexAttribArray(n); GLES20.glVertexAttribPointer(n, if (n == 0) 4 else 2, GLES20.GL_FLOAT, false, 32, corners) }
            GLES20.glUniform2f(spot[0], p.width / 2, p.height / 2); GLES20.glUniform1f(spot[1], if (turned) max(.5f, p.round) else 0f); GLES20.glUniform1f(spot[2], p.alpha); GLES20.glUniform1f(spot[3], p.sheen); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4) }
        GLES20.glDisableVertexAttribArray(1); GLES20.glDisableVertexAttribArray(2)
    }
    private fun glow(program: Int, comet: Int) {
        if (lights.count == 0) return
        numbers.position(0); numbers.put(lights.data, 0, lights.count * 6 * MeteorLights.STRIDE)
        GLES20.glUseProgram(program); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, comet); GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE); var from = 0
        intArrayOf(2, 3, 4, 3).forEachIndexed { n, size -> numbers.position(from); GLES20.glEnableVertexAttribArray(n); GLES20.glVertexAttribPointer(n, size, GLES20.GL_FLOAT, false, MeteorLights.STRIDE * 4, numbers); from += size }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, lights.count * 6); for (n in 1..3) GLES20.glDisableVertexAttribArray(n)
    }

    private companion object { const val COMET_WIDE = 64; const val COMET_HIGH = 256 }
}
