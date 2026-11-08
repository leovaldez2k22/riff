package com.musicglass.desktop

import com.sun.jna.Native
import java.util.concurrent.ConcurrentHashMap

/** Registrations and message delivery share one native thread; unsupported systems cannot report success. */
internal class WindowsGlobalShortcuts : GlobalShortcutsAdapter {
    private val actions=ConcurrentHashMap<Int,()->Unit>()
    private var owner: WindowsMessageThread?=null
    private var closed=false
    @Synchronized private fun messageOwner(): WindowsMessageThread {
        check(!closed)
        check(System.getProperty("os.name").startsWith("Windows")) { "Windows shortcuts are unavailable" }
        return owner ?: WindowsMessageThread("RiffShortcuts") { message,wp,_ ->
            if(message==0x0312)dispatch(wp.toInt()) else false
        }.also { owner=it }
    }
    override fun registerShortcut(id:Int,name:String,modifiers:Int,keyCode:Int,action:()->Unit):ShortcutResult {
        require(id in 1..0xbfff)
        if(keyCode in 0xb0..0xb3)return ShortcutResult.Conflict(id,name,87)
        return try {
            messageOwner().call { api,window ->
                if(actions.containsKey(id)){api.UnregisterHotKey(window,id);actions.remove(id)}
                if(api.RegisterHotKey(window,id,modifiers or MOD_NOREPEAT,keyCode)) {
                    actions[id]=action;ShortcutResult.Success(id,name)
                } else ShortcutResult.Conflict(id,name,Native.getLastError())
            }
        } catch(error:Exception) { ShortcutResult.Conflict(id,name,50) }
    }
    override fun unregisterShortcut(id:Int) { owner?.call { api,window ->api.UnregisterHotKey(window,id);actions.remove(id) } }
    override fun unregisterAll() { actions.keys.toList().forEach(::unregisterShortcut) }
    fun dispatch(id:Int):Boolean {val action=actions[id]?:return false;action();return true}
    fun isRegistered(id:Int)=actions.containsKey(id)
    fun postForTest(id:Int) { checkNotNull(owner).post(0x0312,id.toLong()) }
    @Synchronized override fun close() { if(closed)return;unregisterAll();closed=true;owner?.close();owner=null }
    companion object {
        const val MOD_ALT=1;const val MOD_CONTROL=2;const val MOD_SHIFT=4;const val MOD_WIN=8;const val MOD_NOREPEAT=0x4000
        const val VK_MEDIA_NEXT_TRACK=0xb0;const val VK_MEDIA_PREV_TRACK=0xb1;const val VK_MEDIA_STOP=0xb2;const val VK_MEDIA_PLAY_PAUSE=0xb3
    }
}
