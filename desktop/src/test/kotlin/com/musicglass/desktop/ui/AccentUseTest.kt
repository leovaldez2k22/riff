package com.musicglass.desktop.ui

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * PLAN.md Task 15.1: verifies that every UI colour uses `LocalAccent.current` rather than hardcoding
 * `RiffColors.pink`, except in explicitly documented contrast-floor or Rose-preset definitions.
 */
class AccentUseTest {
    private val allowedFiles = setOf(
        "desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/LivingGlow.kt",
        "desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/RiffTypography.kt",
        "desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/ShellBackdrop.kt",
    )

    @Test
    fun noDisallowedHardcodedPinkAccentRemainsUnderDesktopMain() {
        val root = locateRepoRoot()
        val mainDir = root.resolve("desktop/src/main/kotlin")
        assertTrue(Files.isDirectory(mainDir), "Expected desktop source root at $mainDir")
        val offenders = mutableListOf<String>()
        Files.walk(mainDir).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.extension == "kt" }.forEach { file ->
                val rel = root.relativize(file).invariantSeparatorsPathString
                if (rel in allowedFiles) return@forEach
                file.readText().lines().forEachIndexed { index, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    if ("RiffColors.pink" in line) {
                        offenders += "$rel:${index + 1}: $trimmed"
                    }
                }
            }
        }
        assertTrue(
            offenders.isEmpty(),
            "Disallowed RiffColors.pink usages found (use LocalAccent.current instead):\n${offenders.joinToString("\n")}",
        )
    }

    private fun locateRepoRoot(): Path {
        var cur = Paths.get("").toAbsolutePath()
        repeat(6) {
            if (Files.isDirectory(cur.resolve("desktop/src/main/kotlin"))) return cur
            cur = cur.parent ?: return cur
        }
        return Paths.get("").toAbsolutePath()
    }
}
