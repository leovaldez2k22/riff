package com.musicglass.desktop

/**
 * PLAN.md Task 3.8: the entry point of the test image (`-PriffAcceptanceImage=true`), launched as `RiffAcceptance.exe`.
 * The release image has neither this class nor the harnesses, so the product's `main` takes no acceptance flags.
 */
object RiffAcceptance {
    @JvmStatic
    fun main(args: Array<String>) {
        when (args.firstOrNull()) {
            "--verify-update-fixture" -> UpdateVerificationProbe.run(args)
            "--phase1-acceptance" -> try {
                PhaseOneAcceptance.run(args)
            } catch (t: Throwable) {
                val root = java.io.File(args.getOrElse(1) { "." })
                if (root.path.contains("phase1", ignoreCase = true)) {
                    root.mkdirs()
                    root.resolve("acceptance-failure.txt").writeText(t.stackTraceToString())
                }
                kotlin.system.exitProcess(1)
            }
            else -> {
                System.err.println("RiffAcceptance --phase1-acceptance <directory> <corpus> <mode> | --verify-update-fixture <key-id> <public-key> <envelope>")
                kotlin.system.exitProcess(2)
            }
        }
    }
}
