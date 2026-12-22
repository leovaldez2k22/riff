package com.musicglass.desktop

import java.io.File
import org.junit.Test
import kotlin.test.assertEquals

/**
 * Recovery R4.1: one motion family. A hand-written duration, a raw spring or a state animation without a spec is a
 * violation unless the line follows a finger or the music (`// motion: gesture`, `// motion: music-timed`,
 * `// motion: loop`). Today's offenders are listed in `scripts/quality/motion-lint-baseline.txt`; Step 23 clears them.
 */
class MotionLintTest {
    private val root = File("src/main/kotlin/com/musicglass/desktop")
    private val baselineFile = File("../scripts/quality/motion-lint-baseline.txt")

    private fun scanned(path: String) =
        !path.endsWith("Motion.kt") && !path.startsWith("ui/motion/") && !path.startsWith("ui/glass/")

    /** Each call's full text and the 1-based line it starts on. */
    private fun findCalls(source: String, pattern: Regex): List<Pair<Int, String>> {
        val found = mutableListOf<Pair<Int, String>>()
        pattern.findAll(source).forEach { match ->
            var depth = 0
            var index = match.range.last
            val start = index
            while (index < source.length) {
                when (source[index]) {
                    '(' -> depth++
                    ')' -> { depth--; if (depth == 0) { found += (source.take(start).count { it == '\n' } + 1) to source.substring(match.range.first, index + 1); return@forEach } }
                }
                index++
            }
        }
        return found
    }

    /** The call's arguments at its own paren depth. */
    private fun arguments(call: String): List<String> {
        val open = call.indexOf('(')
        val body = call.substring(open + 1, call.length - 1)
        val args = mutableListOf<String>()
        var depth = 0
        val current = StringBuilder()
        for (char in body) {
            when {
                char == '(' || char == '{' || char == '[' -> { depth++; current.append(char) }
                char == ')' || char == '}' || char == ']' -> { depth--; current.append(char) }
                char == ',' && depth == 0 -> { args += current.toString().trim(); current.clear() }
                else -> current.append(char)
            }
        }
        if (current.isNotBlank()) args += current.toString().trim()
        return args
    }

    private fun lineOf(source: String, line: Int) = source.lines().getOrNull(line - 1)?.trim().orEmpty()

    private fun exempt(line: String) =
        line.contains("// motion: gesture") || line.contains("// motion: music-timed") || line.contains("// motion: loop") || line.contains("// motion: ambient drift")

    /** `path:line-text` offenders in one file. */
    private fun offenders(path: String, source: String): List<String> {
        val out = mutableListOf<String>()
        fun add(line: Int) {
            val text = lineOf(source, line)
            if (!exempt(text)) out += "$path|$text"
        }
        findCalls(source, Regex("""\btween\s*\(""")).forEach { (line, call) ->
            if (arguments(call).firstOrNull()?.firstOrNull()?.isDigit() == true) add(line)
        }
        findCalls(source, Regex("""\bspring\s*\(""")).forEach { (line, _) -> add(line) }
        findCalls(source, Regex("""\banimate\w+AsState\s*\(""")).forEach { (line, call) ->
            // The second argument's type is the spec, so a call with one argument has none.
            if (arguments(call).size < 2) add(line)
        }
        if (source.contains("@Composable")) {
            findCalls(source, Regex("""\bdelay\s*\(""")).forEach { (line, call) ->
                if (arguments(call).firstOrNull()?.firstOrNull()?.isDigit() == true) add(line)
            }
        }
        return out
    }

    @Test fun noNewHandWrittenMotion() {
        val baseline = if (baselineFile.exists()) baselineFile.readLines().filter { it.isNotBlank() }.toSet() else emptySet()
        val current = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            if (scanned(path)) offenders(path, file.readText()).asSequence() else emptySequence()
        }.toSet()
        val added = (current - baseline).sorted()
        val stale = (baseline - current).sorted()
        assertEquals(emptyList(), added, "hand-written motion:\n" + added.joinToString("\n"))
        // A stale line means the baseline can shrink; report it so Step 23 can delete it, but don't fail the lane.
        if (stale.isNotEmpty()) println("motion lint: ${stale.size} baseline lines no longer offend")
    }

    /**
     * F1: `ModulateAlpha` applies an opacity only when the content is drawn again, so a fade made with it does nothing (A1 to
     * A4). A pop-up of our own must say how it comes and goes; [RiffGlassPopup] does it for its callers.
     */
    @Test fun nothingFadesWithTheModeThatDoesNotFade() {
        val offenders = root.walkTopDown().filter { it.extension == "kt" && it.readText().contains("ModulateAlpha") }.map { it.name }.toList()
        assertEquals(emptyList(), offenders)
    }

    @Test fun everyPopUpComesAndGoesSoftly() {
        val offenders = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val source = file.readText()
            val path = file.relativeTo(root).invariantSeparatorsPath
            if (path == "ui/glass/RiffGlassPopup.kt") emptySequence()
            else Regex("""(?<![A-Za-z])Popup\s*\(""").findAll(source).filter { match ->
                // The pop-up's own block follows its arguments; whatever it holds says so near its start.
                ".comesAndGoes(" !in source.substring(match.range.first, minOf(source.length, match.range.first + 1_400)) &&
                    !source.substring(match.range.first, minOf(source.length, match.range.first + 400)).contains("// motion: its panel")
            }.map { "$path:${source.take(it.range.first).count { c -> c == '\n' } + 1}" }
        }.toList()
        assertEquals(emptyList(), offenders)
    }
}
