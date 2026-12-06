package com.musicglass.desktop

import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import javax.xml.parsers.DocumentBuilderFactory
import com.sun.jna.Native
import com.sun.jna.WString

internal class WindowsTrayAdapter : TrayAdapter {
    @Volatile private var icon:TrayIcon?=null
    private var playPause:MenuItem?=null
    private var song:MenuItem?=null
    private var like:MenuItem?=null
    private var repeat:MenuItem?=null
    private var sleep:MenuItem?=null
    private var broadcasts:WindowsMessageThread?=null
    private fun edt(block:()->Unit) { if(EventQueue.isDispatchThread())block() else EventQueue.invokeAndWait(block) }
    override fun isSupported()=runCatching { !GraphicsEnvironment.isHeadless()&&SystemTray.isSupported() }.getOrDefault(false)
    override fun isReady()=icon!=null
    override fun initTray(title:String,listener:TrayListener) {
        if(!isSupported())return
        // BOOT-04: the launcher vector's JAXP parse and 32 px raster run before the EDT work, so only the tray's AWT
        // objects are created on the EDT, and a pick-up after the first frame never blocks it with XML parsing.
        val launcher=runCatching { launcherImage() }.getOrElse { error ->
            System.err.println("Riff tray icon unavailable: ${error.message}")
            return
        }
        edt {
            if(icon!=null)return@edt
            val popup=PopupMenu()
            fun item(label:String,action:()->Unit)=MenuItem(label).also { it.addActionListener { action() };popup.add(it) }
            // R4.10, owner's review: the song row, like/transport/repeat, then Open Riff, Mini-player and Sleep timer,
            // then Quit on its own. The Compose glass menu at the cursor is the G1 question; this is the native path.
            song=MenuItem("").also { it.isEnabled=false;popup.add(it) }
            like=item("Like",listener::onToggleLike)
            item("Previous track",listener::onPrevious)
            playPause=item("Play",listener::onTogglePlayPause)
            item("Next track",listener::onNext)
            repeat=item("Repeat",listener::onToggleRepeat)
            popup.addSeparator()
            item("Open Riff",listener::onRestoreWindow)
            item("Mini-player",listener::onOpenMiniPlayer)
            sleep=item("Sleep timer",listener::onSleepTimer)
            popup.addSeparator();item("Quit",listener::onQuit)
            val value=TrayIcon(launcher,title,if(listener.usesCustomMenu())null else popup).apply {
                isImageAutoSize=true
                addMouseListener(object:MouseAdapter(){
                    override fun mouseClicked(event:MouseEvent){if(event.button==MouseEvent.BUTTON1)listener.onRestoreWindow()}
                    override fun mouseReleased(event:MouseEvent){
                        if(listener.usesCustomMenu()&&(event.isPopupTrigger||event.button==MouseEvent.BUTTON3))listener.onShowMenu(event.xOnScreen,event.yOnScreen)
                    }
                })
            }
            try {SystemTray.getSystemTray().add(value);icon=value}
            catch(error:AWTException){System.err.println("Riff tray unavailable: ${error.message}");return@edt}
            if(System.getProperty("os.name").startsWith("Windows")) {
                val message=Native.load("user32",WindowsUser32::class.java).RegisterWindowMessageW(WString("TaskbarCreated"))
                check(message!=0) { "TaskbarCreated registration failed" }
                broadcasts=WindowsMessageThread("RiffTrayBroadcasts") { id,_,_ ->
                    if(id==message){EventQueue.invokeLater { restoreAfterExplorer() };true}else false
                }
            }
        }
    }
    internal fun restoreAfterExplorer() {
        check(EventQueue.isDispatchThread())
        icon?.let { value ->
            val tray=SystemTray.getSystemTray();tray.remove(value)
            try {tray.add(value)}catch(error:AWTException){System.err.println("Riff tray restore failed: ${error.message}")}
        }
    }
    override fun updateTooltip(tooltip:String) { EventQueue.invokeLater {icon?.toolTip=tooltip.take(127)} }
    override fun updateIcon(image:java.awt.Image) { EventQueue.invokeLater { icon?.image = image } }
    override fun updatePlaybackStatus(status:OSPlaybackStatus) { EventQueue.invokeLater {playPause?.label=if(status==OSPlaybackStatus.PLAYING)"Pause" else "Play"} }
    override fun updateTrayState(state:TrayState) { EventQueue.invokeLater {
        song?.label=if(state.title.isBlank())"Nothing playing" else "${state.title} \u2014 ${state.artist}".take(120)
        like?.label=if(state.liked||state.saved)"Unlike" else "Like"
        repeat?.label=if(state.repeatOne)"Repeat one" else "Repeat"
        sleep?.label=state.sleepLabel?.let{"Sleep timer \u00b7 $it"} ?: "Sleep timer"
    } }
    override fun removeTray() {edt {icon?.let {SystemTray.getSystemTray().remove(it)};icon=null;playPause=null};broadcasts?.close();broadcasts=null}
    override fun close()=removeTray()
    companion object {
        /** Rasterizes the canonical Android launcher vector copied by processResources. */
        internal fun launcherImage():BufferedImage {
            val factory=DocumentBuilderFactory.newInstance().apply {setFeature("http://apache.org/xml/features/disallow-doctype-decl",true)}
            val source=checkNotNull(WindowsTrayAdapter::class.java.getResourceAsStream("/riff-launcher.xml"))
            val document=source.use {factory.newDocumentBuilder().parse(it)}
            val image=BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB)
            val graphics=image.createGraphics()
            try {
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);graphics.scale(32.0/108,32.0/108)
                val paths=document.getElementsByTagName("path")
                for(index in 0 until paths.length) {
                    val node=paths.item(index) as org.w3c.dom.Element
                    val tokens=Regex("[MCZ]|-?\\d+(?:\\.\\d+)?").findAll(node.getAttribute("android:pathData")).map {it.value}.toList()
                    val path=Path2D.Double();var cursor=0
                    fun number()=tokens[cursor++].toDouble()
                    while(cursor<tokens.size)when(val command=tokens[cursor++]){
                        "M"->path.moveTo(number(),number())
                        "C"->path.curveTo(number(),number(),number(),number(),number(),number())
                        "Z"->path.closePath()
                        else->error("Unsupported launcher path command $command")
                    }
                    graphics.color=Color.decode(node.getAttribute("android:fillColor"));graphics.fill(path)
                }
            }finally {graphics.dispose()}
            return image
        }
    }
}
