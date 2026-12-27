package com.musicglass.desktop

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.Window
import java.io.File

private const val WM_SETICON = 0x0080
private const val ICON_SMALL = 0L
private const val ICON_BIG = 1L
private const val ICON_SMALL2 = 2L
private const val IMAGE_ICON = 1
private const val LR_LOADFROMFILE = 0x0010
private const val LR_DEFAULTSIZE = 0x0040

private const val COINIT_APARTMENTTHREADED = 0x2
private const val CLSCTX_INPROC_SERVER = 0x1
private const val STGM_READ = 0x0
private const val STGM_READWRITE = 0x2
private const val RPC_E_CHANGED_MODE = 0x80010106.toInt()

private const val SHCNE_UPDATEITEM = 0x00002000
private const val SHCNE_ASSOCCHANGED = 0x08000000
private const val SHCNF_IDLIST = 0x0000
private const val SHCNF_PATHW = 0x0005

private const val MAX_WIN32_PATH = 520

private interface WinUserIconApi : StdCallLibrary {
    fun LoadImageW(hInst: Pointer?, name: WString, type: Int, cx: Int, cy: Int, fuLoad: Int): Pointer?
    fun SendMessageW(hwnd: Pointer, msg: Int, wp: Pointer?, lp: Pointer?): Pointer?
    fun DestroyIcon(hIcon: Pointer): Boolean
}

private interface WinOle32Api : StdCallLibrary {
    fun CoInitializeEx(reserved: Pointer?, coInit: Int): Int
    fun CoUninitialize()
    fun CoCreateInstance(
        rclsid: Pointer,
        pUnkOuter: Pointer?,
        dwClsContext: Int,
        riid: Pointer,
        ppv: PointerByReference,
    ): Int
}

private interface WinShell32Api : StdCallLibrary {
    fun SHChangeNotify(wEventId: Int, uFlags: Int, dwItem1: Pointer?, dwItem2: Pointer?)
    fun SHChangeNotify(wEventId: Int, uFlags: Int, dwItem1: WString?, dwItem2: Pointer?)
}

internal data class LoadedWindowIcons(val big: Pointer?, val small: Pointer?)

/**
 * Owns native Win32 `HICON` handles applied to the live AWT window via `WM_SETICON` (`ICON_BIG`, `ICON_SMALL`,
 * `ICON_SMALL2`) so the Windows taskbar button and Alt+Tab switcher reflect style/colour changes immediately.
 */
internal class WindowsWindowIconHandles : AutoCloseable {
    private var bigIcon: Pointer? = null
    private var smallIcon: Pointer? = null
    private var closed = false

    /** Loads native Win32 `HICON` handles from [icoFile] off the UI thread (safe on `Dispatchers.IO`). */
    fun loadFromDisk(icoFile: File): LoadedWindowIcons? {
        if (closed || !isWindows() || !icoFile.isFile) return null
        return runCatching {
            val api = Native.load("user32", WinUserIconApi::class.java)
            val path = WString(icoFile.absolutePath)
            val newBig = api.LoadImageW(null, path, IMAGE_ICON, 0, 0, LR_LOADFROMFILE or LR_DEFAULTSIZE)
            val newSmall = api.LoadImageW(null, path, IMAGE_ICON, 16, 16, LR_LOADFROMFILE)
            if (newBig == null && newSmall == null) null else LoadedWindowIcons(newBig, newSmall)
        }.getOrNull()
    }

    /** Sends `WM_SETICON` with pre-loaded handles on the UI thread (sub-millisecond, zero disk/decode I/O). */
    @Synchronized
    fun applyLoaded(window: Window, loaded: LoadedWindowIcons): Boolean {
        if (closed || !isWindows() || !window.isDisplayable) {
            destroyHandles(loaded.big, loaded.small)
            return false
        }
        return runCatching {
            val api = Native.load("user32", WinUserIconApi::class.java)
            val hwnd = Native.getWindowPointer(window)
            if (hwnd == null) {
                destroyHandles(loaded.big, loaded.small)
                return@runCatching false
            }
            if (loaded.big != null) {
                api.SendMessageW(hwnd, WM_SETICON, Pointer.createConstant(ICON_BIG), loaded.big)
            }
            val effectiveSmall = loaded.small ?: loaded.big
            if (effectiveSmall != null) {
                api.SendMessageW(hwnd, WM_SETICON, Pointer.createConstant(ICON_SMALL), effectiveSmall)
                api.SendMessageW(hwnd, WM_SETICON, Pointer.createConstant(ICON_SMALL2), effectiveSmall)
            }
            destroyHandles(bigIcon, smallIcon)
            bigIcon = loaded.big
            smallIcon = loaded.small
            true
        }.getOrDefault(false)
    }

    fun applyToWindow(window: Window, icoFile: File): Boolean {
        val loaded = loadFromDisk(icoFile) ?: return false
        return applyLoaded(window, loaded)
    }

    private fun destroyHandles(big: Pointer?, small: Pointer?) {
        if (big == null && small == null) return
        runCatching {
            val api = Native.load("user32", WinUserIconApi::class.java)
            big?.let { runCatching { api.DestroyIcon(it) } }
            small?.let { runCatching { api.DestroyIcon(it) } }
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        if (!isWindows()) return
        destroyHandles(bigIcon, smallIcon)
        bigIcon = null
        smallIcon = null
    }
}

/**
 * Generates the active multi-resolution `.ico` file and updates per-user Windows `.lnk` shortcuts (Desktop, Start Menu,
 * and pinned Taskbar) whose target resolves to `Riff.exe` via native Win32 COM (`IShellLinkW` + `IPersistFile`), with
 * zero subprocess or console window flash, then notifies Windows Explorer via `SHChangeNotify`.
 */
internal object WindowsShortcutIconSync {
    private fun guidMemory(d1: Int, d2: Short, d3: Short, vararg d4: Int): Memory = Memory(16).apply {
        setInt(0, d1)
        setShort(4, d2)
        setShort(6, d3)
        for (i in 0 until 8) setByte((8 + i).toLong(), d4[i].toByte())
    }

    // {00021401-0000-0000-C000-000000000046}
    private val clsidShellLink by lazy { guidMemory(0x00021401, 0, 0, 0xC0, 0, 0, 0, 0, 0, 0, 0x46) }
    // {000214F9-0000-0000-C000-000000000046}
    private val iidShellLinkW by lazy { guidMemory(0x000214F9, 0, 0, 0xC0, 0, 0, 0, 0, 0, 0, 0x46) }
    // {0000010B-0000-0000-C000-000000000046}
    private val iidPersistFile by lazy { guidMemory(0x0000010B, 0, 0, 0xC0, 0, 0, 0, 0, 0, 0, 0x46) }

    private fun comCall(obj: Pointer, slot: Int, vararg args: Any?): Int {
        val vtable = obj.getPointer(0)
        val fnPtr = vtable.getPointer(slot.toLong() * Native.POINTER_SIZE)
        val fn = Function.getFunction(fnPtr, Function.ALT_CONVENTION)
        val fullArgs = Array<Any?>(args.size + 1) { if (it == 0) obj else args[it - 1] }
        return fn.invokeInt(fullArgs)
    }

    private fun release(obj: Pointer?) {
        if (obj != null) runCatching { comCall(obj, 2) }
    }

    private fun <T> withCom(block: (WinOle32Api) -> T): T {
        val ole = Native.load("ole32", WinOle32Api::class.java)
        val hr = ole.CoInitializeEx(null, COINIT_APARTMENTTHREADED)
        val shouldUninit = hr == 0 || hr == 1
        if (hr < 0 && hr != RPC_E_CHANGED_MODE) error("CoInitializeEx failed: 0x${hr.toUInt().toString(16)}")
        return try {
            block(ole)
        } finally {
            if (shouldUninit) runCatching { ole.CoUninitialize() }
        }
    }

    /**
     * Writes `<dataRoot>/icons/riff-mark-<design>-<colour>.ico`, removes stale icon files, and updates Riff shortcuts. Up to 0.50.0
     * they were `riff-icon-…`, with a small plus: change the name when the drawing changes, or saved ones are never redrawn.
     */
    fun syncIcon(
        design: IconDesign,
        colour: AccentPreset,
        dataRoot: File = DesktopPaths.root,
        shortcutDirs: List<File> = defaultShortcutDirectories(),
        targetExecutableName: String = "Riff.exe",
    ): File {
        val iconDir = File(dataRoot, "icons")
        iconDir.mkdirs()
        val icoFile = File(iconDir, "riff-mark-${design.key}-${colour.key}.ico")
        if (!icoFile.isFile || icoFile.length() == 0L) {
            AppIcon.writeIco(design, colour, icoFile)
        }
        iconDir.listFiles { f -> f.isFile && f.name.endsWith(".ico", ignoreCase = true) && f != icoFile }
            .orEmpty()
            .forEach { runCatching { it.delete() } }

        if (!isWindows()) return icoFile
        val updatedShortcuts = mutableListOf<File>()
        for (dir in shortcutDirs) {
            if (!dir.isDirectory) continue
            dir.listFiles { f -> f.isFile && f.name.endsWith(".lnk", ignoreCase = true) }
                .orEmpty()
                .forEach { lnk ->
                    val changed = runCatching {
                        updateShortcutIcon(lnk, icoFile, targetExecutableName)
                    }.getOrDefault(false)
                    if (changed) updatedShortcuts += lnk
                }
        }
        if (updatedShortcuts.isNotEmpty()) {
            notifyShellIconChange(updatedShortcuts)
        }
        return icoFile
    }

    /** Per-user Desktop, Start Menu, and pinned Taskbar directories where Riff shortcuts live. */
    fun defaultShortcutDirectories(): List<File> {
        val dirs = linkedSetOf<String>()
        fun addIfPresent(file: File?) {
            if (file != null && file.isDirectory) dirs += file.canonicalPath
        }
        val userProfile = System.getenv("USERPROFILE")?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home")
        if (!userProfile.isNullOrBlank()) {
            addIfPresent(File(userProfile, "Desktop"))
        }
        for (env in listOf("OneDrive", "OneDriveConsumer", "OneDriveCommercial")) {
            System.getenv(env)?.takeIf { it.isNotBlank() }?.let { addIfPresent(File(it, "Desktop")) }
        }
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        if (appData != null) {
            addIfPresent(File(appData, "Microsoft/Windows/Start Menu/Programs/Riff"))
            addIfPresent(File(appData, "Microsoft/Windows/Start Menu/Programs/Riff App"))
            addIfPresent(File(appData, "Microsoft/Windows/Start Menu/Programs"))
            addIfPresent(File(appData, "Microsoft/Internet Explorer/Quick Launch/User Pinned/TaskBar"))
        }
        return dirs.map(::File)
    }

    /**
     * Updates [lnkFile]'s icon to `[icoFile],0` if and only if its target resolves to [targetExecutableName].
     * Returns true when the shortcut was modified on disk.
     */
    internal fun updateShortcutIcon(
        lnkFile: File,
        icoFile: File,
        targetExecutableName: String = "Riff.exe",
    ): Boolean {
        if (!isWindows() || !lnkFile.isFile || !icoFile.isFile) return false
        return withCom { ole ->
            var shellLink: Pointer? = null
            var persistFile: Pointer? = null
            try {
                val linkRef = PointerByReference()
                if (ole.CoCreateInstance(clsidShellLink, null, CLSCTX_INPROC_SERVER, iidShellLinkW, linkRef) < 0) {
                    return@withCom false
                }
                shellLink = linkRef.value ?: return@withCom false
                val pfRef = PointerByReference()
                if (comCall(shellLink, 0, iidPersistFile, pfRef) < 0) return@withCom false
                persistFile = pfRef.value ?: return@withCom false

                // IPersistFile::Load (slot 5)
                if (comCall(persistFile, 5, WString(lnkFile.absolutePath), STGM_READWRITE) < 0) return@withCom false

                // IShellLinkW::GetPath (slot 3)
                val targetBuf = Memory((MAX_WIN32_PATH * 2).toLong())
                if (comCall(shellLink, 3, targetBuf, MAX_WIN32_PATH, null, 0) < 0) return@withCom false
                val targetPath = targetBuf.getWideString(0).trim()
                val matchesTarget = targetPath.isNotEmpty() &&
                    File(targetPath).name.equals(targetExecutableName, ignoreCase = true)
                if (!matchesTarget) return@withCom false

                // IShellLinkW::GetIconLocation (slot 16)
                val iconBuf = Memory((MAX_WIN32_PATH * 2).toLong())
                val iconIndex = IntByReference(-1)
                comCall(shellLink, 16, iconBuf, MAX_WIN32_PATH, iconIndex)
                val currentIcon = iconBuf.getWideString(0).trim()
                val desiredIcon = icoFile.absolutePath
                if (currentIcon.equals(desiredIcon, ignoreCase = true) && iconIndex.value == 0) {
                    return@withCom false
                }

                // IShellLinkW::SetIconLocation (slot 17)
                if (comCall(shellLink, 17, WString(desiredIcon), 0) < 0) return@withCom false
                // IPersistFile::Save (slot 6)
                comCall(persistFile, 6, WString(lnkFile.absolutePath), 1) >= 0
            } finally {
                release(persistFile)
                release(shellLink)
            }
        }
    }

    /** Reads `(targetPath, iconLocation)` from a Windows `.lnk` file (for tests/diagnostics). */
    internal fun readShortcutInfo(lnkFile: File): Pair<String, String>? {
        if (!isWindows() || !lnkFile.isFile) return null
        return withCom { ole ->
            var shellLink: Pointer? = null
            var persistFile: Pointer? = null
            try {
                val linkRef = PointerByReference()
                if (ole.CoCreateInstance(clsidShellLink, null, CLSCTX_INPROC_SERVER, iidShellLinkW, linkRef) < 0) {
                    return@withCom null
                }
                shellLink = linkRef.value ?: return@withCom null
                val pfRef = PointerByReference()
                if (comCall(shellLink, 0, iidPersistFile, pfRef) < 0) return@withCom null
                persistFile = pfRef.value ?: return@withCom null
                if (comCall(persistFile, 5, WString(lnkFile.absolutePath), STGM_READ) < 0) return@withCom null

                val targetBuf = Memory((MAX_WIN32_PATH * 2).toLong())
                comCall(shellLink, 3, targetBuf, MAX_WIN32_PATH, null, 0)
                val iconBuf = Memory((MAX_WIN32_PATH * 2).toLong())
                val iconIndex = IntByReference(0)
                comCall(shellLink, 16, iconBuf, MAX_WIN32_PATH, iconIndex)
                targetBuf.getWideString(0).trim() to iconBuf.getWideString(0).trim()
            } finally {
                release(persistFile)
                release(shellLink)
            }
        }
    }

    /** Creates a `.lnk` file pointing to [targetPath] with optional [iconPath] (used by unit tests). */
    internal fun createShortcutForTest(lnkFile: File, targetPath: String, iconPath: String? = null): Boolean = createShortcut(lnkFile, targetPath, iconPath)
    internal fun createShortcut(lnkFile: File, targetPath: String, iconPath: String? = null, arguments: String? = null): Boolean {
        if (!isWindows()) return false
        return withCom { ole ->
            var shellLink: Pointer? = null
            var persistFile: Pointer? = null
            try {
                val linkRef = PointerByReference()
                if (ole.CoCreateInstance(clsidShellLink, null, CLSCTX_INPROC_SERVER, iidShellLinkW, linkRef) < 0) {
                    return@withCom false
                }
                shellLink = linkRef.value ?: return@withCom false
                // IShellLinkW::SetPath (slot 20)
                if (comCall(shellLink, 20, WString(targetPath)) < 0) return@withCom false
                if (!arguments.isNullOrBlank()) comCall(shellLink, 11, WString(arguments))
                if (!iconPath.isNullOrBlank()) {
                    comCall(shellLink, 17, WString(iconPath), 0)
                }
                val pfRef = PointerByReference()
                if (comCall(shellLink, 0, iidPersistFile, pfRef) < 0) return@withCom false
                persistFile = pfRef.value ?: return@withCom false
                lnkFile.parentFile?.mkdirs()
                comCall(persistFile, 6, WString(lnkFile.absolutePath), 1) >= 0
            } finally {
                release(persistFile)
                release(shellLink)
            }
        }
    }

    private fun notifyShellIconChange(updatedShortcuts: List<File>) {
        runCatching {
            val shell = Native.load("shell32", WinShell32Api::class.java)
            updatedShortcuts.forEach { lnk ->
                shell.SHChangeNotify(SHCNE_UPDATEITEM, SHCNF_PATHW, WString(lnk.absolutePath), null)
            }
            shell.SHChangeNotify(SHCNE_ASSOCCHANGED, SHCNF_IDLIST, null as Pointer?, null)
        }
    }
}

private fun isWindows(): Boolean = System.getProperty("os.name").startsWith("Windows")
