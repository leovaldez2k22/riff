package com.musicglass.desktop

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.io.File

/** Windows' `IFileOpenDialog` in its folder mode, called through its COM table (Riff ships only JNA's core). */
internal object WindowsFolderPicker {
    sealed interface Answer {
        data class Folder(val file: File) : Answer
        data object Cancelled : Answer
        data object Unavailable : Answer
    }

    private interface Ole : StdCallLibrary {
        fun CoInitializeEx(reserved: Pointer?, mode: Int): Int
        fun CoUninitialize()
        fun CoCreateInstance(clsid: Pointer, outer: Pointer?, context: Int, iid: Pointer, out: PointerByReference): Int
        fun CoTaskMemFree(memory: Pointer?)
    }
    private interface Shell : StdCallLibrary {
        fun SHCreateItemFromParsingName(path: WString, context: Pointer?, iid: Pointer, out: PointerByReference): Int
    }

    private const val DIALOG_CLASS = "dc1c5a9c-e88a-4dde-a5a1-60f82a20aef7"
    private const val DIALOG = "d57c7288-d4ad-4768-be02-9d969532d960"
    private const val SHELL_ITEM = "43826d1e-e718-42ee-bc55-a1e261c37bfe"
    private const val RELEASE = 2
    private const val SHOW = 3
    private const val SET_OPTIONS = 9
    private const val GET_OPTIONS = 10
    private const val SET_FOLDER = 12
    private const val SET_TITLE = 17
    private const val GET_RESULT = 20
    private const val ITEM_DISPLAY_NAME = 5
    /** Pick folders, and only ones with a path on a drive. */
    private const val OPTIONS = 0x20 or 0x40 or 0x800
    private const val FILE_PATH = 0x80058000.toInt()
    private const val CANCELLED = 0x800704C7.toInt()
    private const val APARTMENT = 2

    private fun guid(value: String) = Memory(16).apply {
        val id = java.util.UUID.fromString(value)
        setInt(0, (id.mostSignificantBits ushr 32).toInt())
        setShort(4, (id.mostSignificantBits ushr 16).toShort())
        setShort(6, id.mostSignificantBits.toShort())
        for (index in 0..7) setByte(8L + index, (id.leastSignificantBits ushr ((7 - index) * 8)).toByte())
    }

    private fun Pointer.call(slot: Int, vararg arguments: Any?): Int =
        Function.getFunction(getPointer(0).getPointer(slot.toLong() * Native.POINTER_SIZE), Function.ALT_CONVENTION)
            .invokeInt(arrayOf(this, *arguments))

    /** Shows the window and waits for the answer. With [show] false it only prepares it (tests). */
    fun pick(owner: Pointer?, title: String, start: File?, show: Boolean = true): Answer {
        if (!System.getProperty("os.name").startsWith("Windows")) return Answer.Unavailable
        return try {
            val ole = Native.load("ole32", Ole::class.java)
            val ready = ole.CoInitializeEx(null, APARTMENT)
            if (ready < 0) return Answer.Unavailable
            try {
                val out = PointerByReference()
                if (ole.CoCreateInstance(guid(DIALOG_CLASS), null, 1, guid(DIALOG), out) < 0) return Answer.Unavailable
                val dialog = out.value ?: return Answer.Unavailable
                try {
                    val options = IntByReference()
                    if (dialog.call(GET_OPTIONS, options) < 0 || dialog.call(SET_OPTIONS, options.value or OPTIONS) < 0) return Answer.Unavailable
                    dialog.call(SET_TITLE, WString(title))
                    start?.takeIf(File::isDirectory)?.let { folder ->
                        val shell = Native.load("shell32", Shell::class.java)
                        val item = PointerByReference()
                        if (shell.SHCreateItemFromParsingName(WString(folder.absolutePath), null, guid(SHELL_ITEM), item) >= 0) item.value?.let {
                            dialog.call(SET_FOLDER, it)
                            it.call(RELEASE)
                        }
                    }
                    if (!show) return Answer.Cancelled
                    val shown = dialog.call(SHOW, owner)
                    if (shown == CANCELLED) return Answer.Cancelled
                    if (shown < 0) return Answer.Unavailable
                    val result = PointerByReference()
                    if (dialog.call(GET_RESULT, result) < 0) return Answer.Cancelled
                    val item = result.value ?: return Answer.Cancelled
                    try {
                        val name = PointerByReference()
                        if (item.call(ITEM_DISPLAY_NAME, FILE_PATH, name) < 0) return Answer.Cancelled
                        try { Answer.Folder(File(name.value.getWideString(0))) } finally { ole.CoTaskMemFree(name.value) }
                    } finally { item.call(RELEASE) }
                } finally { dialog.call(RELEASE) }
            } finally { ole.CoUninitialize() }
        } catch (_: Exception) { Answer.Unavailable } catch (_: LinkageError) { Answer.Unavailable }
    }
}
