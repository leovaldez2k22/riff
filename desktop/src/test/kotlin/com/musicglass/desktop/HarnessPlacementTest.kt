package com.musicglass.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PLAN.md Task 3.8: harnesses live in src/acceptance, never in the shipped source set. */
class HarnessPlacementTest {
    private val module = listOf(File("."), File("desktop")).first { File(it, "src/main/kotlin").isDirectory }

    @Test
    fun noHarnessIsInMain() {
        val harness = Regex("(Acceptance|Soak|CatalogProbe|VerificationProbe|ValidationMain)\\.kt$")
        val found = File(module, "src/main/kotlin").walkTopDown().filter { it.isFile && harness.containsMatchIn(it.name) }.map { it.name }.toList()
        assertEquals(emptyList(), found, "harness files in src/main")
    }

    @Test
    fun theProductEntryPointTakesNoAcceptanceFlag() {
        val main = File(module, "src/main/kotlin/com/musicglass/desktop/Main.kt").readText()
        for (flag in listOf("--phase1-acceptance", "--verify-update-fixture")) assertTrue(flag !in main, "$flag in Main.kt")
    }

    @Test
    fun theAcceptanceLauncherHasTheHarnesses() {
        val acceptance = File(module, "src/acceptance/kotlin/com/musicglass/desktop")
        for (name in listOf("RiffAcceptance.kt", "PhaseOneAcceptance.kt", "UpdateVerificationProbe.kt", "PhaseThreeSoak.kt")) {
            assertTrue(File(acceptance, name).isFile, "$name in src/acceptance")
        }
    }
}
