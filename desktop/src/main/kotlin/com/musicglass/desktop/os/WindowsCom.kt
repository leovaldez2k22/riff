package com.musicglass.desktop.os

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

/** The few COM calls Riff needs, through each object's table (Riff ships only JNA's core). */
internal object WindowsCom {
    private interface Ole : StdCallLibrary {
        fun CoInitializeEx(reserved: Pointer?, mode: Int): Int
        fun CoUninitialize()
        fun CoCreateInstance(clsid: Pointer, outer: Pointer?, context: Int, iid: Pointer, out: PointerByReference): Int
    }
    private val ole by lazy { Native.load("ole32", Ole::class.java) }

    fun guid(value: String, room: Long = 16) = Memory(room).apply {
        val id = java.util.UUID.fromString(value)
        setInt(0, (id.mostSignificantBits ushr 32).toInt()); setShort(4, (id.mostSignificantBits ushr 16).toShort()); setShort(6, id.mostSignificantBits.toShort())
        for (index in 0..7) setByte(8L + index, (id.leastSignificantBits ushr ((7 - index) * 8)).toByte())
    }
    /** Starts COM on this thread; [end] belongs to each start that worked. */
    fun begin(): Boolean = ole.CoInitializeEx(null, 2) >= 0
    fun end() = ole.CoUninitialize()
    fun create(clsid: String, iid: String): Pointer? {
        val out = PointerByReference()
        return if (ole.CoCreateInstance(guid(clsid), null, 1, guid(iid), out) < 0) null else out.value
    }
    fun call(target: Pointer, slot: Int, vararg arguments: Any?): Int =
        Function.getFunction(target.getPointer(0).getPointer(slot.toLong() * Native.POINTER_SIZE), Function.ALT_CONVENTION).invokeInt(arrayOf(target, *arguments))
    fun ask(target: Pointer, iid: String): Pointer? { val out = PointerByReference(); return if (call(target, 0, guid(iid), out) < 0) null else out.value }
    fun release(target: Pointer?) { if (target != null) call(target, 2) }
}
