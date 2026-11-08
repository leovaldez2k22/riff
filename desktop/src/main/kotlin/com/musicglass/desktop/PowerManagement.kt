package com.musicglass.desktop

import com.sun.jna.*
import com.sun.jna.win32.StdCallLibrary

/** Handle-based requests may be acquired/released across threads; the display is never held awake. */
internal class WindowsPowerAdapter : PowerAdapter {
    private interface Api : StdCallLibrary {
        fun PowerCreateRequest(context: ReasonContext): Pointer?
        fun PowerSetRequest(handle: Pointer,type: Int): Boolean
        fun PowerClearRequest(handle: Pointer,type: Int): Boolean
        fun CloseHandle(handle: Pointer): Boolean
    }
    @Structure.FieldOrder("version","flags","reason","reserved")
    class ReasonContext : Structure() {
        @JvmField var version=0
        @JvmField var flags=1
        @JvmField var reason: Pointer?=null
        @JvmField var reserved=LongArray(2)
    }
    private val api: Api?=if(System.getProperty("os.name").startsWith("Windows")) Native.load("kernel32",Api::class.java) else null
    private var handle: Pointer?=null
    private var active=false
    private var closed=false
    @Synchronized override fun requestPlaybackExecution(enable: Boolean): Boolean {
        if(closed||api==null)return false
        if(enable==active)return true
        if(handle==null && enable) {
            val text="Riff is playing music"
            val memory=Memory((text.length+1L)*Native.WCHAR_SIZE);memory.setWideString(0,text)
            val reason=ReasonContext().apply { this.reason=memory }
            val created=api.PowerCreateRequest(reason)
            if(created==null || Pointer.nativeValue(created)==-1L)return false
            handle=created
        }
        val owned=handle ?: return !enable
        val success=if(enable)api.PowerSetRequest(owned,1) else api.PowerClearRequest(owned,1)
        if(success)active=enable
        return success
    }
    @Synchronized fun isPlaybackExecutionActive()=active
    @Synchronized override fun close() {
        if(closed)return
        handle?.let { if(active)api?.PowerClearRequest(it,1);api?.CloseHandle(it) }
        handle=null;active=false;closed=true
    }
}
