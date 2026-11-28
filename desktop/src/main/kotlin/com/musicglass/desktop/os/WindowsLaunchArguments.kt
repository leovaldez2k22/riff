package com.musicglass.desktop

import com.sun.jna.*
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.nio.charset.Charset

/** JDK 21's Windows launcher can replace non-ANSI argument characters before main is called. */
internal object WindowsLaunchArguments {
    private interface Kernel:StdCallLibrary {fun GetCommandLineW():Pointer;fun LocalFree(pointer:Pointer):Pointer?}
    private interface Shell:StdCallLibrary {fun CommandLineToArgvW(command:Pointer,count:IntByReference):Pointer?}
    fun recover(arguments:Array<String>):Array<String> {
        if(arguments.isEmpty()||!System.getProperty("os.name").startsWith("Windows"))return arguments
        val kernel=Native.load("kernel32",Kernel::class.java)
        val count=IntByReference()
        val pointer=Native.load("shell32",Shell::class.java).CommandLineToArgvW(kernel.GetCommandLineW(),count)?:return arguments
        try {
            if(count.value<=arguments.size)return arguments
            val raw=(count.value-arguments.size until count.value).map {index->pointer.getPointer(index.toLong()*Native.POINTER_SIZE).getWideString(0)}
            val charset=Charset.forName(System.getProperty("native.encoding","windows-1252"))
            // Recover only a literal command-line tail. @file-expanded arguments are not guessed.
            if(raw.indices.all {raw[it]==arguments[it]||String(raw[it].toByteArray(charset),charset)==arguments[it]})return raw.toTypedArray()
            return arguments
        }finally {kernel.LocalFree(pointer)}
    }
}
