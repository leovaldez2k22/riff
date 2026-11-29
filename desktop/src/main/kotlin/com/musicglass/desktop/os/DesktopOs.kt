package com.musicglass.desktop

internal object DesktopOs {
    val name: String = System.getProperty("os.name").orEmpty()
    val isWindows: Boolean = name.startsWith("Windows", ignoreCase = true)
    val isLinux: Boolean = name.startsWith("Linux", ignoreCase = true)
    val executableSuffix: String = if (isWindows) ".exe" else ""
}
