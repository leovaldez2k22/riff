package com.musicglass.desktop

import org.junit.Test

/** Existing PLAN 2.8 budget, measured independently of the full lane's concurrent stores/hosts/GC. */
class PreparedNextTimingTest {
    @Test fun preparedNextMeetsThe100MsBudget() {
        val samples=(1..3).flatMap { AudioEngineContractTest().verifyPreparedNext(assertTiming=true) }
        println("Prepared Next standalone: ${samples.size} selections, max ${samples.max()} ms; unchanged bound 100 ms")
    }
}
