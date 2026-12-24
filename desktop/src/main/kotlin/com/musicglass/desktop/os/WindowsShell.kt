package com.musicglass.desktop.os

import com.musicglass.desktop.DesktopCommand
import com.musicglass.desktop.WindowsShortcutIconSync
import com.musicglass.desktop.WorkspaceRoute
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.io.File

/** Riff.exe when this is the installed app; null for a run from the project, which has no program of its own to point at. */
internal fun installedRiff(): File? = ProcessHandle.current().info().command().orElse(null)?.let(::File)?.takeIf { it.name.equals("Riff.exe", true) && it.isFile }

/** One line of the menu under a right click on Riff in the taskbar or Start. [word] is what Riff is started with. */
internal enum class JumpTask(val word: String, val title: String, val command: DesktopCommand, val opensWindow: Boolean) {
    Play("riff:play", "Play or pause", DesktopCommand.TogglePlayPause, false),
    Next("riff:next", "Next song", DesktopCommand.NextTrack, false),
    Search("riff:search", "Search", DesktopCommand.SetRoute(WorkspaceRoute.Search), true),
    Library("riff:library", "Library", DesktopCommand.SetRoute(WorkspaceRoute.Library), true),
    Downloads("riff:downloads", "Downloads", DesktopCommand.SetRoute(WorkspaceRoute.Downloads), true);
    companion object { fun of(word: String) = entries.firstOrNull { it.word == word } }
}

/** Feature 45: the jump list. Windows keeps it; [show] writes it again at each start, so it follows a moved program. */
internal object WindowsJumpList {
    private const val OBJECTS = "92ca9dcd-5622-4bba-a805-5e9f541bd8c9"
    /** With [commit] false everything is made and then thrown away (tests). */
    fun show(exe: File, commit: Boolean = true): Boolean = try {
        if (!System.getProperty("os.name").startsWith("Windows") || !WindowsCom.begin()) false
        else try { write(exe, commit) } finally { WindowsCom.end() }
    } catch (_: Exception) { false } catch (_: LinkageError) { false }

    private fun write(exe: File, commit: Boolean): Boolean {
        val held = ArrayList<Pointer>()
        fun <T : Pointer?> T.held(): T { if (this != null) held += this; return this }
        try {
            val list = WindowsCom.create("77f10cf0-3db5-4966-b520-b7c54fd35ed6", "6332debf-87b5-4670-90c0-5e57b408a49e").held() ?: return false
            val removed = PointerByReference()
            if (WindowsCom.call(list, 4, IntByReference(), WindowsCom.guid(OBJECTS), removed) < 0) return false
            removed.value.held()
            val tasks = WindowsCom.create("2d3468c1-36a7-43b6-ac24-d3f02fd9607a", "5632b1a4-e38a-400a-928a-d4cd63230295").held() ?: return false
            for (task in JumpTask.entries) {
                val link = WindowsCom.create("00021401-0000-0000-c000-000000000046", "000214f9-0000-0000-c000-000000000046").held() ?: return false
                WindowsCom.call(link, 20, WString(exe.absolutePath)); WindowsCom.call(link, 11, WString(task.word)); WindowsCom.call(link, 17, WString(exe.absolutePath), 0)
                val facts = WindowsCom.ask(link, "886d8eeb-8cf2-4446-8d02-cdba1dbdcf99").held() ?: return false
                val key = WindowsCom.guid("f29f85e0-4ff9-1068-ab91-08002b27b3d9", 20).apply { setInt(16, 2) }
                val words = Memory((task.title.length + 1) * 2L).apply { setWideString(0, task.title) }
                val value = Memory(24).apply { clear(); setShort(0, 31); setPointer(8, words) }
                if (WindowsCom.call(facts, 6, key, value) < 0 || WindowsCom.call(facts, 7) < 0 || WindowsCom.call(tasks, 5, link) < 0) return false
            }
            if (WindowsCom.call(list, 7, tasks) < 0) return false
            return WindowsCom.call(list, if (commit) 8 else 11) >= 0
        } finally { held.asReversed().forEach(WindowsCom::release) }
    }
}

/**
 * Feature 45: a shortcut in Windows' own Startup folder, where Task Manager and Settings show it. The installer removes
 * it together with Riff ("RiffStartupShortcut" in main.wxs).
 */
internal object WindowsStartup {
    const val ARGUMENT = "--with-windows"
    private fun shortcut(): File? = System.getenv("APPDATA")?.let { File(it, "Microsoft/Windows/Start Menu/Programs/Startup/Riff.lnk") }
    fun set(on: Boolean, exe: File, link: File? = shortcut()): Boolean {
        if (link == null) return false
        if (!on) return !link.exists() || link.delete()
        return WindowsShortcutIconSync.createShortcut(link, exe.absolutePath, null, ARGUMENT)
    }
    /** An update takes the shortcut away with the old version; what was chosen in Settings brings it back. */
    fun keep(exe: File, link: File? = shortcut()) { if (link != null && WindowsShortcutIconSync.readShortcutInfo(link)?.first?.equals(exe.absolutePath, true) != true) set(true, exe, link) }
}
