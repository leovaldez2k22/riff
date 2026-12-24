package com.musicglass.desktop

import com.sun.jna.CallbackReference
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.Rectangle
import java.awt.Window

internal const val APPCOMMAND_BROWSER_BACKWARD = 1
internal const val APPCOMMAND_BROWSER_FORWARD = 2
private const val WM_APPCOMMAND = 0x319

/** Subclasses only this app's frame and its rendering children; restores every surviving procedure on close. */
internal class WindowsChrome(
    private val window: Window,
    private val onAppCommand: (Int)->Boolean = {false},
    private val onMaximizeClick: ()->Unit = {},
    private val onMessage: (Int,Long)->Boolean = {_,_->false},
) : AutoCloseable {
    private interface Api : StdCallLibrary {
        fun GetWindowLongPtrW(hwnd:Pointer,index:Int):Pointer?
        fun SetWindowLongPtrW(hwnd:Pointer,index:Int,value:Pointer?):Pointer?
        fun SetWindowLongPtrW(hwnd:Pointer,index:Int,value:Proc):Pointer?
        fun CallWindowProcW(proc:Pointer?,hwnd:Pointer,msg:Int,wp:Pointer?,lp:Pointer?):Pointer?
        fun DefWindowProcW(hwnd:Pointer,msg:Int,wp:Pointer?,lp:Pointer?):Pointer?
        fun GetWindowRect(hwnd:Pointer,rect:Rect):Boolean
        fun EnumChildWindows(hwnd:Pointer,proc:EnumProc,data:Pointer?):Boolean
        fun IsChild(parent:Pointer,child:Pointer):Boolean
        fun SetWindowPos(hwnd:Pointer,after:Pointer?,x:Int,y:Int,cx:Int,cy:Int,flags:Int):Boolean
        fun IsZoomed(hwnd:Pointer):Boolean
    }
    private interface Dwm : StdCallLibrary {
        fun DwmSetWindowAttribute(hwnd:Pointer,attribute:Int,value:IntByReference,size:Int):Int
    }
    interface Proc : StdCallLibrary.StdCallCallback {
        fun invoke(hwnd:Pointer,msg:Int,wp:Pointer?,lp:Pointer?):Pointer?
    }
    interface EnumProc : StdCallLibrary.StdCallCallback {
        fun invoke(hwnd:Pointer,data:Pointer?):Boolean
    }
    @Structure.FieldOrder("left","top","right","bottom")
    class Rect : Structure() {
        @JvmField var left=0; @JvmField var top=0; @JvmField var right=0; @JvmField var bottom=0
    }
    private data class ChildHook(val previous:Pointer?,val proc:Proc)
    private val api=Native.load("user32",Api::class.java)
    private val hwnd=Native.getWindowPointer(window)
    private val oldStyle=api.GetWindowLongPtrW(hwnd,-16)
    private val previous=api.GetWindowLongPtrW(hwnd,-4)
    private val children=linkedMapOf<Pointer,ChildHook>()
    private var closed=false
    @Volatile var captionBounds=Rectangle()
    @Volatile var maximizeBounds=Rectangle()
    @Volatile var controlsBounds=Rectangle()
    @Volatile var isMaximizedHint=false

    private fun region(lp:Pointer?):Int {
        val rect=Rect()
        if(!api.GetWindowRect(hwnd,rect)) return 0
        val packed=Pointer.nativeValue(lp)
        val x=(packed and 0xffff).toShort().toInt()-rect.left
        val y=((packed ushr 16) and 0xffff).toShort().toInt()-rect.top
        val edge=resizeBorderPx(window.graphicsConfiguration.defaultTransform.scaleX)
        val maximized = isMaximizedHint || api.IsZoomed(hwnd) ||
            ((window as? java.awt.Frame)?.extendedState?.and(java.awt.Frame.MAXIMIZED_BOTH) == java.awt.Frame.MAXIMIZED_BOTH)
        return chromeHitTest(x,y,rect.right-rect.left,rect.bottom-rect.top,edge,
            maximized,captionBounds,maximizeBounds,controlsBounds)
    }
    private val proc=object : Proc {
        override fun invoke(hwnd:Pointer,msg:Int,wp:Pointer?,lp:Pointer?):Pointer? {
            if(onMessage(msg,Pointer.nativeValue(wp)))return Pointer.NULL
            if(msg==WM_APPCOMMAND && onAppCommand(((Pointer.nativeValue(lp) ushr 16) and 0xfff).toInt()))return Pointer.createConstant(1)
            val hit=Pointer.nativeValue(wp).toInt()
            if(msg==0x210 && hit and 0xffff==1) javax.swing.SwingUtilities.invokeLater { refreshChildren() }
            // On a custom WM_NCCALCSIZE=0 frame, HTMAXBUTTON hover still lets Windows 11 show Snap Layouts (Windows 10 has none), while
            // button down/up must toggle maximize/restore directly instead of letting DefWindowProcW swallow clicks.
            if(hit==9) {
                if(msg==0xA0) return api.DefWindowProcW(hwnd,msg,wp,lp)
                if(msg==0xA1) return Pointer.NULL
                if(msg==0xA2) { javax.swing.SwingUtilities.invokeLater { onMaximizeClick() }; return Pointer.NULL }
            }
            // Undecorated AWT peers suppress these non-client actions; USER32 owns their native move/resize loop.
            if((msg==0xA1 && (hit==2 || hit in 10..17)) || (msg==0xA3 && hit==2) || (msg==0xA5 && hit==2))
                return api.DefWindowProcW(hwnd,msg,wp,lp)
            if(msg==0x83 && Pointer.nativeValue(wp)!=0L) return Pointer.NULL
            // Never fall through to DefWindowProcW on WM_NCHITTEST: WS_THICKFRAME would cause DefWindowProcW to
            // return resize cursors along edges even when maximized. Return HTCLIENT (1) explicitly for client hits.
            if(msg==0x84) return Pointer.createConstant(wmNchittestResult(region(lp)))
            return api.CallWindowProcW(previous,hwnd,msg,wp,lp)
        }
    }
    init {
        check(Native.POINTER_SIZE==8) { "Riff requires 64-bit Windows" }
        api.SetWindowLongPtrW(hwnd,-16,Pointer.createConstant(Pointer.nativeValue(oldStyle) or 0x00CF0000L))
        api.SetWindowLongPtrW(hwnd,-4,proc)
        setRounded(true)
        api.SetWindowPos(hwnd,null,0,0,0,0,0x0037)
        refreshChildren()
    }
    /** The main window keeps Windows' rounded corners; the mini-player turns them off so no black corner shows. */
    @Synchronized fun setRounded(rounded:Boolean) {
        runCatching { Native.load("dwmapi",Dwm::class.java)
            .DwmSetWindowAttribute(hwnd,33,IntByReference(if(rounded)2 else 1),4) }
    }
    @Synchronized fun refreshChildren() {
        if(closed) return
        api.EnumChildWindows(hwnd,object : EnumProc {
            override fun invoke(child:Pointer,data:Pointer?):Boolean {
                if(child in children) return true
                val old=api.GetWindowLongPtrW(child,-4)
                val callback=object : Proc {
                    override fun invoke(hwnd:Pointer,msg:Int,wp:Pointer?,lp:Pointer?):Pointer? {
                        // Skia's heavyweight surface covers the client area. Forward non-client hits (-1 = HTTRANSPARENT)
                        // to the frame and explicitly answer HTCLIENT (1) for client hits so DefWindowProcW never overrides them.
                        if(msg==0x84) return Pointer.createConstant(if(region(lp)!=0) -1L else 1L)
                        return api.CallWindowProcW(old,hwnd,msg,wp,lp)
                    }
                }
                api.SetWindowLongPtrW(child,-4,callback)
                children[child]=ChildHook(old,callback)
                return true
            }
        },null)
    }
    @Synchronized fun verifyInstalled():Boolean = Pointer.nativeValue(api.GetWindowLongPtrW(hwnd,-16)) and 0x40000L!=0L &&
        api.GetWindowLongPtrW(hwnd,-4)==CallbackReference.getFunctionPointer(proc) && children.all { (child,hook) ->
            !api.IsChild(hwnd,child) || api.GetWindowLongPtrW(child,-4)==CallbackReference.getFunctionPointer(hook.proc)
        }
    @Synchronized override fun close() {
        closed=true
        children.forEach { (child,hook) -> if(api.IsChild(hwnd,child)) api.SetWindowLongPtrW(child,-4,hook.previous) }
        children.clear()
        api.SetWindowLongPtrW(hwnd,-4,previous)
        api.SetWindowLongPtrW(hwnd,-16,oldStyle)
    }
}

/** Win32 WM_NCHITTEST return value: explicit HTCLIENT (1) for 0 so DefWindowProcW never invents resize edges when maximized. */
internal fun wmNchittestResult(region:Int):Long = if(region!=0) region.toLong() else 1L

/**
 * Compose Desktop's [androidx.compose.ui.awt.ComposeWindow] renders an invisible 8 dp `UndecoratedWindowResizer` border
 * over undecorated windows even when maximized, emitting resize cursors inside `HTCLIENT`. Disable it whenever Windows
 * native chrome owns resizing (all Windows placements) or whenever the window is maximized on any OS.
 */
internal fun undecoratedResizerThicknessFor(isWindows: Boolean, maximized: Boolean): androidx.compose.ui.unit.Dp =
    if (isWindows || maximized) androidx.compose.ui.unit.Dp(0f) else androidx.compose.ui.unit.Dp(8f)

/** Crisp 4–6 px outer resize rim so the resize cursor stays strictly on the window border and never invades app controls. */
internal fun resizeBorderPx(scaleX:Double):Int = (4.0 * scaleX.coerceAtLeast(1.0)).toInt().coerceIn(4, 6)

/** Edge/corner resize takes precedence over caption drag, while top-right window controls reach all the way to y = 0. */
internal fun chromeHitTest(x:Int,y:Int,width:Int,height:Int,edge:Int,maximized:Boolean,
    caption:Rectangle,maximize:Rectangle,controls:Rectangle=Rectangle()):Int {
    if(controls.contains(x,y)) return if(maximize.contains(x,y)) 9 else 0
    if(!maximized) {
        val left=x<edge; val right=x>=width-edge; val top=y<edge; val bottom=y>=height-edge
        val region=when {top&&left->13;top&&right->14;bottom&&left->16;bottom&&right->17
            left->10;right->11;top->12;bottom->15;else->0}
        if(region!=0) return region
    }
    if(maximize.contains(x,y)) return 9
    if(caption.contains(x,y)) return 2
    return 0
}

/**
 * Audit F2 (owner, 20 November): only the main window's title bar has native caption and maximize regions. The
 * mini-player has no title bar, so the rectangles it left behind are cleared rather than kept on the same window.
 */
internal fun chromeRegionsFor(mode:WindowMode,caption:Rectangle,maximize:Rectangle):Pair<Rectangle,Rectangle> =
    if(mode==WindowMode.Main) caption to maximize else Rectangle() to Rectangle()
