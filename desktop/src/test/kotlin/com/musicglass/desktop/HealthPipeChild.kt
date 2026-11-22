package com.musicglass.desktop

/**
 * A disposable stand-in for a candidate build, started by [HealthPipeTest] as its own JVM with no window. Its only
 * input besides the mode is the pipe name; it never prints the nonce.
 */
object HealthPipeChild {
    @JvmStatic fun main(args: Array<String>) {
        val mode = args.first()
        val pipe = args.last().removePrefix("--riff-health-pipe=")
        when (mode) {
            "exit" -> return
            "wait" -> { Thread.sleep(60_000); return }
        }
        reportCandidateHealth(pipe) { nonce ->
            println("challenge received")
            if (mode == "silent") Thread.sleep(60_000)
            HealthReceipt(if (mode == "badnonce") "0".repeat(64) else nonce, "0.40.1", 3, "g000002",
                controllerReady = true, uiResponsive = true, storageIntact = mode != "badstorage")
        }
        println("reported")
    }
}
