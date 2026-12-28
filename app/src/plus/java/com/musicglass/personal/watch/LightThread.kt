package com.musicglass.personal.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Process
import android.util.Log
import android.view.Surface
import android.view.TextureView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Draws on the graphics chip from a thread of its own, on [window], and says [ended] when it is done. */
internal abstract class LightThread(name: String, private val window: Surface, protected val width: Int, protected val height: Int) : Thread(name) {
    @Volatile var stopped = false
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY; private var context: EGLContext = EGL14.EGL_NO_CONTEXT; private var target: EGLSurface = EGL14.EGL_NO_SURFACE
    private val whole = floats(6).also { it.put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)).position(0) }

    /** Everything from the first picture to the last. */
    protected abstract fun paint()
    /** After the last picture, or when there never was one. */
    protected open fun ended() = Unit

    final override fun run() {
        // While the other side is built, many threads want to run: this one goes before all that are not seen.
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY) }
        try { begin(window); paint() } catch (error: RuntimeException) { Log.w("RiffLights", "$name not drawn: ${error.message}") }
        finally { end(); ended() }
    }
    protected fun swap(): Boolean = EGL14.eglSwapBuffers(display, target)
    /** The same for a picture that is to be seen at [nanos] and not before. */
    protected fun swapFor(nanos: Long): Boolean { EGLExt.eglPresentationTimeANDROID(display, target, nanos); return swap() }
    private val spots = HashMap<Pair<Int, String>, Int>()
    protected fun spot(program: Int, name: String): Int = spots.getOrPut(program to name) { GLES20.glGetUniformLocation(program, name) }
    protected fun floats(count: Int): FloatBuffer = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    /** [program] over all of what is drawn on. */
    protected inline fun full(program: Int, w: Int, h: Int, set: (Int) -> Unit) { GLES20.glViewport(0, 0, w, h); GLES20.glUseProgram(program); set(program); triangle() }
    protected fun triangle() { GLES20.glEnableVertexAttribArray(0); GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, whole); GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3) }
    protected fun texture(): Int { val made = IntArray(1); GLES20.glGenTextures(1, made, 0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, made[0])
        for ((what, how) in listOf(GLES20.GL_TEXTURE_MIN_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_MAG_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_WRAP_S to GLES20.GL_CLAMP_TO_EDGE, GLES20.GL_TEXTURE_WRAP_T to GLES20.GL_CLAMP_TO_EDGE)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, what, how)
        return made[0] }
    protected fun picture(of: Bitmap): Int = texture().also { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, of, 0) }
    protected fun program(vertex: String, fragment: String, vararg names: String): Int {
        val made = GLES20.glCreateProgram(); val fine = IntArray(1)
        for ((kind, text) in listOf(GLES20.GL_VERTEX_SHADER to vertex, GLES20.GL_FRAGMENT_SHADER to fragment)) { val one = GLES20.glCreateShader(kind); GLES20.glShaderSource(one, text); GLES20.glCompileShader(one)
            GLES20.glGetShaderiv(one, GLES20.GL_COMPILE_STATUS, fine, 0); check(fine[0] != 0) { "shader: ${GLES20.glGetShaderInfoLog(one)}" }; GLES20.glAttachShader(made, one) }
        names.forEachIndexed { n, called -> GLES20.glBindAttribLocation(made, n, called) }; GLES20.glLinkProgram(made)
        GLES20.glGetProgramiv(made, GLES20.GL_LINK_STATUS, fine, 0); check(fine[0] != 0) { "program: ${GLES20.glGetProgramInfoLog(made)}" }
        return made
    }

    private fun begin(window: Surface) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); val version = IntArray(2); check(EGL14.eglInitialize(display, version, 0, version, 1)) { "no display" }
        val configs = arrayOfNulls<EGLConfig>(1); val found = IntArray(1)
        EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE), 0, configs, 0, 1, found, 0)
        val config = checkNotNull(configs[0].takeIf { found[0] > 0 }) { "no config" }
        context = context(config); target = EGL14.eglCreateWindowSurface(display, config, window, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, target, target, context)) { "no context" }; EGL14.eglSwapInterval(display, 1)
    }
    /** Goes first on the graphics chip where the phone allows it: while a page is built, the app's own drawing would otherwise hold it up. */
    private fun context(config: EGLConfig): EGLContext { val plain = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        if (EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty().contains("EGL_IMG_context_priority")) {
            val first = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, PRIORITY_LEVEL, PRIORITY_HIGH, EGL14.EGL_NONE), 0)
            if (first != null && first != EGL14.EGL_NO_CONTEXT) return first; EGL14.eglGetError() }
        return EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, plain, 0) }
    private fun end() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (target != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, target); if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context); EGL14.eglReleaseThread()
    }
    /** Draws [MeteorLights] over what is there; light only ever adds. */
    protected inner class GlowPainter {
        private val light = program(MeteorShaders.LIGHT_VERTEX, MeteorShaders.LIGHT, "a", "u", "c", "d"); private val numbers = floats(MeteorLights.MOST * 6 * MeteorLights.STRIDE)
        private val comet = texture().also { val made = MeteorShow.comet(COMET_WIDE, COMET_HIGH); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, COMET_WIDE, COMET_HIGH, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(made.size).put(made).also { it.position(0) }) }
        fun draw(lights: MeteorLights) {
            if (lights.count == 0) return
            numbers.position(0); numbers.put(lights.data, 0, lights.count * 6 * MeteorLights.STRIDE)
            GLES20.glUseProgram(light); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, comet); GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE); var from = 0
            intArrayOf(2, 3, 4, 3).forEachIndexed { n, size -> numbers.position(from); GLES20.glEnableVertexAttribArray(n); GLES20.glVertexAttribPointer(n, size, GLES20.GL_FLOAT, false, MeteorLights.STRIDE * 4, numbers); from += size }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, lights.count * 6); for (n in 1..3) GLES20.glDisableVertexAttribArray(n)
        }
    }

    protected companion object { private const val PRIORITY_LEVEL = 0x3100; private const val PRIORITY_HIGH = 0x3101; const val SLOW_NS = 30_000_000L; private const val COMET_WIDE = 64; private const val COMET_HIGH = 256 }
}

/**
 * Gives every picture its own moment, always the same step after the one before: a picture that was done a little sooner or later
 * than another is then still seen in time, and what moves goes evenly also on a screen that shows 120 a second.
 */
internal class FramePace(private val step: Long = STEP_NS) {
    private var last = 0L
    /** Pictures that came too late for their moment. */
    var missed = 0; private set
    /** The moment of the next picture, which is begun at [now]. */
    fun next(now: Long): Long { if (last == 0L) { last = now + step; return last }
        val soonest = now + LEAST_NS; var at = last + step; if (at < soonest) { val behind = (soonest - at + step - 1) / step; missed++; at += behind * step }
        last = at; return at }
    /** How long the drawing for the moment after this one rests at [now], so that it is not done too far ahead. */
    fun rests(now: Long): Long = (last + step - now - AHEAD_NS).coerceAtLeast(0L)
    companion object { const val STEP_NS = 16_666_667L; private const val LEAST_NS = 4_000_000L; /** Nearly three pictures lie ready: so long the drawing can be held up without anyone seeing it. */ private const val AHEAD_NS = 46_000_000L }
}

/** Shows what [thread] draws, at most [wide] dots across: moving light needs no more. [first] says that a picture stands on the screen. */
internal class LightView(context: Context, private val wide: Int, private val first: () -> Unit = {}, private val thread: (Surface, () -> Unit, Int, Int) -> LightThread) : TextureView(context), TextureView.SurfaceTextureListener {
    private var painter: LightThread? = null
    init { isOpaque = false; surfaceTextureListener = this }
    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        val share = (wide.toFloat() / minOf(width, height)).coerceAtMost(1f); val w = (width * share).toInt().coerceAtLeast(1); val h = (height * share).toInt().coerceAtLeast(1)
        surface.setDefaultBufferSize(w, h); val window = Surface(surface); painter = thread(window, { window.release(); if (painter?.stopped == true) surface.release() }, w, h).also { it.start() }
    }
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
    /** A thread that still draws lets the surface go itself. */
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean { val now = painter?.takeIf { it.isAlive } ?: return true; now.stopped = true; return false }
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = first()
}
/** The sky is soft light and fast pieces; a smaller surface is a smoother crossing (owner, 28 December 2026: it lagged). */
internal const val LIGHTS_FULL = 600
/** On a phone with light effects. */
internal const val LIGHTS_FEW = 400
