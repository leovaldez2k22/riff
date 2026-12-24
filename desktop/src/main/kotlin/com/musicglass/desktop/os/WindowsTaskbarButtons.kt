package com.musicglass.desktop.os

import com.musicglass.desktop.HostSnapshot
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import javax.imageio.ImageIO

/** Feature 32: the buttons under Riff's small picture on the taskbar. */
internal enum class TaskbarButton { Previous, Play, Next, Like }
internal data class TaskbarState(val hasSong: Boolean, val playing: Boolean, val saved: Boolean)
internal fun taskbarState(value: HostSnapshot) = TaskbarState(value.currentTrack.id.isNotBlank(), value.isPlaying, value.isCurrentTrackSaved)

internal const val WM_COMMAND = 0x111
private const val THUMB_CLICKED = 0x1800L
private const val FIRST_ID = 0x5200
/** Which button a WM_COMMAND is about; null for every other message. */
internal fun taskbarPress(message: Int, wide: Long): TaskbarButton? =
    if (message != WM_COMMAND || (wide ushr 16) and 0xffff != THUMB_CLICKED) null else TaskbarButton.entries.getOrNull((wide and 0xffff).toInt() - FIRST_ID)

/** Windows' THUMBBUTTON, 64 bit: mask, id, picture index, icon, tip (260 characters), flags. */
internal const val THUMB_BUTTON_BYTES = 552L
internal fun writeThumbButton(target: Pointer, at: Long, id: Int, icon: Pointer?, tip: String, enabled: Boolean) {
    target.setInt(at, 0x2 or 0x4 or 0x8); target.setInt(at + 4, id); target.setInt(at + 8, 0)
    target.setPointer(at + 16, icon); target.setWideString(at + 24, tip.take(250)); target.setInt(at + 544, if (enabled) 0 else 1)
}

/** A plain glyph for one button, drawn at [size] pixels. */
internal fun taskbarGlyph(button: TaskbarButton, state: TaskbarState, size: Int, color: Color): BufferedImage = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB).also { image ->
    val g = image.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.scale(size / 16.0, size / 16.0); g.color = color
        fun triangle(x1: Double, x2: Double) = g.fill(Path2D.Double().apply { moveTo(x1, 3.0); lineTo(x2, 8.0); lineTo(x1, 13.0); closePath() })
        when (button) {
            TaskbarButton.Previous -> { triangle(13.0, 5.0); g.fill(Rectangle2D.Double(3.0, 3.0, 1.8, 10.0)) }
            TaskbarButton.Next -> { triangle(3.0, 11.0); g.fill(Rectangle2D.Double(11.2, 3.0, 1.8, 10.0)) }
            TaskbarButton.Play -> if (state.playing) { g.fill(Rectangle2D.Double(4.0, 3.0, 2.8, 10.0)); g.fill(Rectangle2D.Double(9.2, 3.0, 2.8, 10.0)) } else triangle(4.5, 13.0)
            TaskbarButton.Like -> {
                val heart = Path2D.Double().apply { moveTo(8.0, 13.4); curveTo(-1.2, 7.6, 3.6, .8, 8.0, 5.0); curveTo(12.4, .8, 17.2, 7.6, 8.0, 13.4); closePath() }
                if (state.saved) g.fill(heart) else { g.stroke = BasicStroke(1.4f); g.draw(heart) }
            }
        }
    } finally { g.dispose() }
}

internal class WindowsTaskbarButtons(private val window: Pointer, private val press: (TaskbarButton) -> Unit) : AutoCloseable {
    private interface User : StdCallLibrary {
        fun RegisterWindowMessageW(name: WString): Int
        fun CreateIconFromResourceEx(bytes: Pointer, size: Int, icon: Boolean, version: Int, width: Int, height: Int, flags: Int): Pointer?
        fun DestroyIcon(icon: Pointer): Boolean
        fun GetSystemMetrics(index: Int): Int
    }
    private interface Registry : StdCallLibrary {
        fun RegGetValueW(root: Pointer, key: WString, name: WString, flags: Int, type: Pointer?, data: IntByReference, size: IntByReference): Int
    }
    private val user = Native.load("user32", User::class.java)
    /** Windows says when the taskbar has made Riff's button: at the start, and again after the window was hidden or Explorer restarted. */
    private val made = user.RegisterWindowMessageW(WString("TaskbarButtonCreated"))
    private val lane = Executors.newSingleThreadExecutor { work -> Thread(work, "RiffTaskbarButtons").apply { isDaemon = true } }
    private var list: Pointer? = null
    private var added = false
    private var shown: TaskbarState? = null
    private val icons = ArrayList<Pointer>()

    init { lane.execute { safely { if (WindowsCom.begin()) list = WindowsCom.create("56fdf344-fd6d-11d0-958a-006097c9a090", "ea1afb91-9e28-4b86-90e9-5e9f8a5eefaf")?.also { WindowsCom.call(it, 3) } } } }

    /** The window's messages. True when it was one of the buttons. */
    fun handle(message: Int, wide: Long): Boolean {
        if (message == made && made != 0) runCatching { lane.execute { safely { added = false; shown?.let(::draw) } } }
        val button = taskbarPress(message, wide) ?: return false
        press(button); return true
    }
    fun show(state: TaskbarState) { runCatching { lane.execute { safely { if (state != shown || !added) { shown = state; draw(state) } } } } }

    private fun draw(state: TaskbarState) {
        val taskbar = list ?: return
        val size = user.GetSystemMetrics(49).takeIf { it in 8..256 } ?: 16
        val color = if (lightTaskbar()) Color(32, 32, 32) else Color.WHITE
        val fresh = TaskbarButton.entries.map { icon(taskbarGlyph(it, state, size, color), size) }
        Memory(THUMB_BUTTON_BYTES * fresh.size).use { rows ->
            rows.clear()
            TaskbarButton.entries.forEachIndexed { at, button ->
                val tip = when (button) { TaskbarButton.Previous -> "Previous"; TaskbarButton.Next -> "Next"; TaskbarButton.Play -> if (state.playing) "Pause" else "Play"; TaskbarButton.Like -> if (state.saved) "Unlike" else "Like" }
                writeThumbButton(rows, at * THUMB_BUTTON_BYTES, FIRST_ID + at, fresh[at], tip, state.hasSong)
            }
            // 15 adds the row, once for each taskbar button; 16 changes it.
            if (WindowsCom.call(taskbar, if (added) 16 else 15, window, fresh.size, rows) >= 0) added = true
        }
        icons.forEach(user::DestroyIcon); icons.clear(); icons += fresh.filterNotNull()
    }
    private fun icon(image: BufferedImage, size: Int): Pointer? {
        val png = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        return Memory(png.size.toLong()).use { it.write(0, png, 0, png.size); user.CreateIconFromResourceEx(it, png.size, true, 0x30000, size, size, 0) }
    }
    private fun lightTaskbar(): Boolean = runCatching {
        val value = IntByReference(); val room = IntByReference(4)
        Native.load("advapi32", Registry::class.java).RegGetValueW(Pointer.createConstant(0x80000001L), WString("Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"),
            WString("SystemUsesLightTheme"), 0x10, null, value, room) == 0 && value.value == 1
    }.getOrDefault(false)
    private fun safely(work: () -> Unit) { try { work() } catch (error: Exception) { System.err.println("Riff taskbar buttons: ${error.message}") } catch (error: LinkageError) { System.err.println("Riff taskbar buttons: ${error.message}") } }
    override fun close() {
        runCatching { lane.execute { safely { if (list != null) { WindowsCom.release(list); list = null; WindowsCom.end() }; icons.forEach(user::DestroyIcon); icons.clear() } } }
        lane.shutdown()
    }
}
