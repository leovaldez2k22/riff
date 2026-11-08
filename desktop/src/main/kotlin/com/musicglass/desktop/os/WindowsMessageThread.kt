package com.musicglass.desktop

import com.sun.jna.*
import com.sun.jna.win32.StdCallLibrary
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean

internal interface WindowsUser32 : StdCallLibrary {
    fun CreateWindowExW(ex: Int, type: WString, title: WString, style: Int, x: Int, y: Int, width: Int, height: Int, parent: Pointer?, menu: Pointer?, instance: Pointer?, parameter: Pointer?): Pointer?
    fun DestroyWindow(window: Pointer): Boolean
    fun SetWindowLongPtrW(window: Pointer, index: Int, procedure: WindowProcedure): Pointer?
    fun CallWindowProcW(previous: Pointer?, window: Pointer, message: Int, wp: Pointer?, lp: Pointer?): Pointer?
    fun PostMessageW(window: Pointer, message: Int, wp: Pointer?, lp: Pointer?): Boolean
    fun GetMessageW(message: WindowsMessage, window: Pointer?, first: Int, last: Int): Int
    fun DispatchMessageW(message: WindowsMessage): Pointer?
    fun RegisterHotKey(window: Pointer, id: Int, modifiers: Int, key: Int): Boolean
    fun UnregisterHotKey(window: Pointer, id: Int): Boolean
    fun RegisterWindowMessageW(name: WString): Int
}
internal interface WindowProcedure : StdCallLibrary.StdCallCallback {
    fun invoke(window: Pointer, message: Int, wp: Pointer?, lp: Pointer?): Pointer?
}
@Structure.FieldOrder("x", "y")
internal class WindowsPoint : Structure() { @JvmField var x=0; @JvmField var y=0 }
@Structure.FieldOrder("window", "message", "wp", "lp", "time", "point", "privateValue")
internal class WindowsMessage : Structure() {
    @JvmField var window: Pointer?=null
    @JvmField var message=0
    @JvmField var wp: Pointer?=null
    @JvmField var lp: Pointer?=null
    @JvmField var time=0
    @JvmField var point=WindowsPoint()
    @JvmField var privateValue=0
}

/** A hidden top-level window receives shell broadcasts; a message-only window cannot receive them. */
internal class WindowsMessageThread(name: String, private val onMessage: (Int, Long, Long) -> Boolean) : AutoCloseable {
    private val operations=ConcurrentLinkedQueue<() -> Unit>()
    private val ready=CompletableFuture<Pointer>()
    private val closed=AtomicBoolean()
    private val api=Native.load("user32", WindowsUser32::class.java)
    private var previous: Pointer?=null
    private val procedure=object : WindowProcedure {
        override fun invoke(window: Pointer, message: Int, wp: Pointer?, lp: Pointer?): Pointer? {
            if(message==WORK) {
                while(true) (operations.poll() ?: break).invoke()
                return Pointer.NULL
            }
            if(runCatching { onMessage(message, Pointer.nativeValue(wp), Pointer.nativeValue(lp)) }.getOrDefault(false)) return Pointer.NULL
            return api.CallWindowProcW(previous,window,message,wp,lp)
        }
    }
    private val thread=Thread({
        var window: Pointer?=null
        try {
            window=checkNotNull(api.CreateWindowExW(0,WString("STATIC"),WString(name),0,0,0,0,0,null,null,null,null)) { "Hidden message window creation failed" }
            previous=api.SetWindowLongPtrW(window,-4,procedure)
            ready.complete(window)
            val message=WindowsMessage()
            while(!closed.get()) {
                val result=api.GetMessageW(message,null,0,0)
                check(result>=0) { "Windows message queue failed" }
                if(result==0) break
                api.DispatchMessageW(message)
            }
        } catch(error: Throwable) { ready.completeExceptionally(error) }
        finally { window?.let { api.DestroyWindow(it) } }
    },name).apply { isDaemon=true; start() }
    val hwnd: Pointer get()=ready.get(10,TimeUnit.SECONDS)
    fun <T> call(block: (WindowsUser32, Pointer) -> T): T {
        check(!closed.get()) { "Windows message owner is closed" }
        if(Thread.currentThread()===thread) return block(api,hwnd)
        val answer=CompletableFuture<T>()
        operations.add { try { answer.complete(block(api,hwnd)) } catch(error:Throwable) { answer.completeExceptionally(error) } }
        check(api.PostMessageW(hwnd,WORK,null,null)) { "Windows message post failed" }
        return answer.get(10,TimeUnit.SECONDS)
    }
    fun post(message: Int, value: Long=0) { check(api.PostMessageW(hwnd,message,Pointer.createConstant(value),null)) }
    override fun close() {
        if(closed.compareAndSet(false,true)) {
            if(ready.isDone && !ready.isCompletedExceptionally) api.PostMessageW(checkNotNull(ready.getNow(null)),WORK,null,null)
            if(Thread.currentThread()!==thread) thread.join(5000)
        }
    }
    companion object { private const val WORK=0x8001 }
}
