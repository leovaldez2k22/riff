package com.musicglass.desktop

import kotlinx.serialization.json.Json
import org.junit.Assume
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Measurement, not a check (11 December 2026): how long the catalog parser takes over saved YouTube Music pages, and a
 * digest of what it returns, so a change to the parser can show it is faster and returns exactly the same.
 *
 * The real-window start-up recording of 11 December (run 2) showed catalog parsing as the largest share of Riff's
 * background work while the start-up wave played on a saturated machine, much of it turning JSON back into text.
 *
 * `:desktop:test -PriffDesktop=true -PriffBench=parser -PriffBenchProfile=<folder of page .json files> --tests "...CatalogParseMeasurement"`
 * (the files are `catalog_page.payload` values). Report: `build/parser-bench.txt`. Skipped unless `-PriffBench=parser`.
 */
class CatalogParseMeasurement {
    @Test fun measureCatalogParsing() {
        Assume.assumeTrue("Run with -PriffBench=parser", System.getProperty("riff.bench") == "parser")
        val dir = System.getProperty("riff.bench.profile")?.let(::File)?.takeIf { it.isDirectory }
        Assume.assumeTrue("Give -PriffBenchProfile=<folder of page .json files>", dir != null)
        val roots = dir!!.listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }.map { Json.parseToJsonElement(it.readText()) }
        fun once(): String {
            val digest = MessageDigest.getInstance("SHA-256")
            roots.forEach { root ->
                val page = runCatching { parseDesktopCatalogPage(root) }
                digest.update(page.fold({ it.copy(raw = it.raw?.length?.toString()).toString() }, { "failed ${it.javaClass.simpleName}" }).toByteArray())
                digest.update(parseCatalogCards(root).toString().toByteArray())
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
        val first = once()
        repeat(4) { check(once() == first) { "the parser is not deterministic" } }
        val builds = rendererIndexBuilds.get(); once(); val buildsPerPass = rendererIndexBuilds.get() - builds
        val times = (1..10).map { val t = System.nanoTime(); once(); (System.nanoTime() - t) / 1_000_000.0 }.sorted()
        val bytes = dir.listFiles { f -> f.extension == "json" }!!.sumOf { it.length() }
        val report = "pages=${roots.size} kib=${bytes / 1024} median-ms=${"%.1f".format(times[times.size / 2])} min-ms=${"%.1f".format(times.first())} index-builds-per-pass=$buildsPerPass digest=$first"
        println("RIFF_PARSER_BENCH $report")
        File("build/parser-bench.txt").writeText(report + "\n")
    }
}
