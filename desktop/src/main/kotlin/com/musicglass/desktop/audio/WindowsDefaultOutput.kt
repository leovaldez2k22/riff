package com.musicglass.desktop

import com.sun.jna.Function
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Owner, 27 November 2026 ("Switch Windows too"): a device picked in Riff becomes Windows' default output, so Windows'
 * volume keys, its sound menu and Riff agree. Riff used to play on the pick alone, and the keys kept changing the old
 * default (the Google speaker while the music came from the laptop).
 *
 * Windows has no documented call for this. Like the sound control panel and other players, it uses the PolicyConfig
 * COM object's SetDefaultEndpoint; when Windows refuses (a later Windows changes it, or the device is gone) the caller
 * keeps the old behaviour of playing on the pick alone. It never touches the audio path.
 */
internal object WindowsDefaultOutput {
    private const val CLSID_POLICY_CONFIG = "870af99c-171d-4f9e-af0d-e63df40c2bc9"
    private const val IID_POLICY_CONFIG = "f8679f50-850a-41cf-9c72-430f290290c8"
    /** IUnknown's three methods, then ten before SetDefaultEndpoint. */
    private const val SET_DEFAULT_ENDPOINT = 13
    private const val RELEASE = 2
    /** eConsole and eMultimedia, as Windows' own sound menu sets; the communications device is left alone. */
    private val ROLES = intArrayOf(0, 1)

    @Suppress("FunctionName")
    private interface Ole32 : Library {
        fun CoInitializeEx(reserved: Pointer?, mode: Int): Int
        fun CoUninitialize()
        fun CoCreateInstance(clsid: Guid, outer: Pointer?, context: Int, iid: Guid, out: PointerByReference): Int
    }

    @Structure.FieldOrder("data1", "data2", "data3", "data4")
    class Guid() : Structure() {
        @JvmField var data1 = 0
        @JvmField var data2: Short = 0
        @JvmField var data3: Short = 0
        @JvmField var data4 = ByteArray(8)
        constructor(text: String) : this() {
            val hex = text.replace("-", "")
            data1 = hex.substring(0, 8).toLong(16).toInt()
            data2 = hex.substring(8, 12).toInt(16).toShort()
            data3 = hex.substring(12, 16).toInt(16).toShort()
            for (i in 0 until 8) data4[i] = hex.substring(16 + i * 2, 18 + i * 2).toInt(16).toByte()
            write()
        }
    }

    /** COM wants one apartment for the object's life; a small thread of its own keeps the caller's apartment out of it. */
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "RiffWindowsDefaultOutput").apply { isDaemon = true } }

    /** True when the OS now plays its default output on [endpointId] (MMDevice id on Windows, PulseAudio sink name on Linux). */
    fun set(endpointId: String): Boolean {
        if (!DesktopOs.isWindows) return LinuxDefaultOutput.set(endpointId)
        return runCatching {
            require(endpointId.matches(Regex("""\{[0-9.]+\}\.\{[0-9A-Fa-f-]{36}\}"""))) { "Not an audio endpoint id" }
            thread.submit<Boolean> { setOnComThread(endpointId) }.get(3, TimeUnit.SECONDS)
        }.getOrDefault(false)
    }

    private fun setOnComThread(endpointId: String): Boolean {
        val ole = Native.load("ole32", Ole32::class.java)
        val init = ole.CoInitializeEx(null, 0)
        // S_OK and S_FALSE pair with CoUninitialize; RPC_E_CHANGED_MODE (another apartment already) does not.
        val owned = init == 0 || init == 1
        if (!owned && init != 0x80010106.toInt()) return false
        try {
            val out = PointerByReference()
            if (ole.CoCreateInstance(Guid(CLSID_POLICY_CONFIG), null, 0x17, Guid(IID_POLICY_CONFIG), out) != 0) return false
            val instance = out.value ?: return false
            val table = instance.getPointer(0)
            try {
                val setDefault = Function.getFunction(table.getPointer(SET_DEFAULT_ENDPOINT.toLong() * Native.POINTER_SIZE), Function.ALT_CONVENTION)
                return ROLES.all { role -> setDefault.invokeInt(arrayOf(instance, WString(endpointId), role)) == 0 }
            } finally {
                Function.getFunction(table.getPointer(RELEASE.toLong() * Native.POINTER_SIZE), Function.ALT_CONVENTION).invokeInt(arrayOf(instance))
            }
        } finally {
            if (owned) ole.CoUninitialize()
        }
    }
}
