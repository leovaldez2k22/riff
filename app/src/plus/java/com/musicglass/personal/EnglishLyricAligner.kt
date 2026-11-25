package com.musicglass.personal

import android.content.Context
import java.io.File
import kotlin.math.ln

/**
 * Phase 4 (Riff+, feature 1): Timing plain English lyrics on the phone via CTC forced alignment.
 *
 * Components:
 * - [isEnglishPlainLyrics]: fast text check so alignment only runs on plain (unsynced) English lyrics.
 * - [viterbiAlignCtc]: log-space CTC Viterbi forced aligner producing line and word timings from CTC frame posteriors.
 * - [formatEnhancedLrc] / [parseEnhancedLrc] & [TimedLyricsCache]: saves aligned lyrics as LRC beside the lyrics
 *   cache, marked "Timed on this phone".
 * - [LyricTimingModel]: ONNX Runtime seam for `assets/wav2vec2_en_int8.onnx` (~90 MiB, Apache 2.0). Remains gated
 *   (`present(context) == false`) until the owner's 20-song PC trial passes and the quantized asset is bundled.
 */
internal const val LYRIC_TIMED_ON_PHONE = "Timed on this phone"
internal const val WAV2VEC_ASSET_NAME = "wav2vec2_en_int8.onnx"

private val ENGLISH_COMMON_WORDS = setOf(
    "the", "and", "you", "that", "was", "for", "are", "with", "his", "they", "this", "have", "from", "one",
    "had", "but", "not", "what", "all", "were", "when", "your", "can", "said", "there", "will", "into",
    "like", "time", "just", "know", "take", "out", "about", "love", "night", "heart", "don't", "can't",
    "i'm", "you're", "we", "me", "my", "in", "to", "of", "on", "is", "it",
)

/**
 * The vocabulary of facebook/wav2vec2-base-960h (its `vocab.json`): `<pad>`=0 is the CTC blank, `<s>` `</s>` `<unk>` are 1 to 3,
 * the word delimiter `|` is 4, and letters follow in the model's own order from 5. `EnglishLyricAlignerTest` checks it.
 */
internal val WAV2VEC_CTC_VOCAB: Map<Char, Int> = buildMap {
    put('|', 4)
    val letters = "ETAONIHSRDLUMWCFGYPBVK'XJQZ"
    letters.forEachIndexed { idx, c -> put(c, 5 + idx) }
}

/**
 * Returns true only when [doc] has plain (unsynced) non-instrumental lyrics that look like English text
 * (mostly Latin letters and common English words).
 */
internal fun isEnglishPlainLyrics(doc: LyricsDocument): Boolean {
    if (doc.timed || doc.instrumental) return false
    val nonEmpty = doc.lines.map { it.text.trim() }.filter { it.isNotEmpty() }
    if (nonEmpty.size < 4) return false
    val joined = nonEmpty.joinToString(" ")
    val letters = joined.filter { it.isLetter() }
    if (letters.length < 30) return false
    val asciiLetters = letters.count { it in 'a'..'z' || it in 'A'..'Z' }
    if (asciiLetters.toFloat() / letters.length < 0.88f) return false
    val words = joined.lowercase().split(Regex("[^a-z']+")).filter { it.isNotEmpty() }
    if (words.size < 10) return false
    val hits = words.count { it in ENGLISH_COMMON_WORDS }
    return hits.toFloat() / words.size >= 0.14f
}

internal data class WordTokenSpan(val lineIndex: Int, val fromChar: Int, val toChar: Int, val tokenStart: Int, val tokenEnd: Int)

/**
 * CTC Viterbi forced alignment in Kotlin.
 * [logProbs] is `[numFrames][vocabSize]` log-probabilities (frame index `t` at `t * frameStepMs`), blank index = [blankId].
 * Returns a word-timed [LyricsDocument] marked [LYRIC_TIMED_ON_PHONE], or null if alignment is impossible.
 */
internal fun viterbiAlignCtc(
    logProbs: Array<FloatArray>,
    frameStepMs: Double,
    plainLines: List<String>,
    vocab: Map<Char, Int> = WAV2VEC_CTC_VOCAB,
    blankId: Int = 0,
): LyricsDocument? {
    val cleanLines = plainLines.map { it.trim() }.filter { it.isNotEmpty() }
    if (logProbs.isEmpty() || cleanLines.isEmpty() || frameStepMs <= 0.0) return null

    // Build flat CTC target token sequence (characters separated by word delimiter `|`) and remember word spans.
    val tokens = mutableListOf<Int>()
    val wordSpans = mutableListOf<WordTokenSpan>()
    val delimId = vocab['|'] ?: 4
    val wordRegex = Regex("[A-Za-z0-9']+")
    cleanLines.forEachIndexed { lineIdx, line ->
        for (match in wordRegex.findAll(line)) {
            val word = match.value.uppercase()
            val mapped = word.mapNotNull { vocab[it] }
            if (mapped.isEmpty()) continue
            if (tokens.isNotEmpty()) tokens.add(delimId)
            val startTok = tokens.size
            tokens.addAll(mapped)
            wordSpans.add(WordTokenSpan(lineIdx, match.range.first, match.range.last + 1, startTok, tokens.size - 1))
        }
    }
    if (tokens.isEmpty() || wordSpans.isEmpty()) return null

    // Expanded CTC state sequence: [blank, tok_0, blank, tok_1, ..., tok_{K-1}, blank] -> length S = 2*K + 1.
    val k = tokens.size
    val sCount = 2 * k + 1
    val tCount = logProbs.size
    if (tCount < k) return null
    val states = IntArray(sCount) { idx -> if (idx % 2 == 0) blankId else tokens[idx / 2] }

    val negInf = -1e30f
    var prev = FloatArray(sCount) { negInf }
    // Backpointers as the step taken (0, 1 or 2 states back; -1 none): a byte each keeps a four-minute song near 40 MB.
    val back = Array(tCount) { ByteArray(sCount) { -1 } }
    prev[0] = logProbs[0].getOrElse(states[0]) { -20f }
    if (sCount > 1) prev[1] = logProbs[0].getOrElse(states[1]) { -20f }

    for (t in 1 until tCount) {
        val cur = FloatArray(sCount) { negInf }
        val frame = logProbs[t]
        for (s in 0 until sCount) {
            val emit = frame.getOrElse(states[s]) { -20f }
            var bestScore = prev[s]
            var bestPrev = s
            if (s > 0 && prev[s - 1] > bestScore) {
                bestScore = prev[s - 1]
                bestPrev = s - 1
            }
            if (s > 1 && states[s] != blankId && states[s] != states[s - 2] && prev[s - 2] > bestScore) {
                bestScore = prev[s - 2]
                bestPrev = s - 2
            }
            if (bestScore > negInf / 2f) {
                cur[s] = bestScore + emit
                back[t][s] = (s - bestPrev).toByte()
            }
        }
        prev = cur
    }

    var state = if (sCount > 1 && prev[sCount - 2] > prev[sCount - 1]) sCount - 2 else sCount - 1
    if (prev[state] <= negInf / 2f) return null

    val path = IntArray(tCount)
    for (t in tCount - 1 downTo 0) {
        path[t] = state
        val step = back[t][state]
        if (t > 0 && step >= 0) state -= step
    }

    // Extract start/end frame for every token index 0 until k (expanded state index = 2*tok + 1).
    val tokFirstFrame = IntArray(k) { Int.MAX_VALUE }
    val tokLastFrame = IntArray(k) { -1 }
    for (t in 0 until tCount) {
        val st = path[t]
        if (st % 2 == 1) {
            val tokIdx = st / 2
            if (t < tokFirstFrame[tokIdx]) tokFirstFrame[tokIdx] = t
            if (t > tokLastFrame[tokIdx]) tokLastFrame[tokIdx] = t
        }
    }

    val spansByLine = wordSpans.groupBy { it.lineIndex }
    val lyricLines = cleanLines.mapIndexedNotNull { lineIdx, text ->
        val words = spansByLine[lineIdx].orEmpty()
        val parts = words.mapNotNull { w ->
            val fStart = (w.tokenStart..w.tokenEnd).minOfOrNull { tokFirstFrame[it] }?.takeIf { it < Int.MAX_VALUE } ?: return@mapNotNull null
            val fEnd = (w.tokenStart..w.tokenEnd).maxOfOrNull { tokLastFrame[it] }?.takeIf { it >= fStart } ?: fStart
            val startMs = (fStart * frameStepMs).toLong()
            val endMs = ((fEnd + 1) * frameStepMs).toLong().coerceAtLeast(startMs + 40L)
            LyricPart(startMs, endMs, w.fromChar, w.toChar)
        }
        if (parts.isEmpty()) null
        else LyricLine(
            startMs = parts.first().startMs,
            endMs = parts.last().endMs,
            text = text,
            parts = parts,
            knownEnd = true,
        )
    }
    if (lyricLines.isEmpty()) return null
    return LyricsDocument(source = LYRIC_TIMED_ON_PHONE, sourceUrl = "", lines = lyricLines)
}

/** Formats a word-timed [LyricsDocument] as Enhanced LRC (`[mm:ss.xx]<mm:ss.xx>word ...`) for local caching. */
internal fun formatEnhancedLrc(doc: LyricsDocument): String = buildString {
    appendLine("[by:$LYRIC_TIMED_ON_PHONE]")
    for (line in doc.lines) {
        append(lrcTag(line.startMs, '[', ']'))
        if (line.parts.isEmpty()) {
            appendLine(line.text)
        } else {
            var cursor = 0
            for (part in line.parts) {
                val from = part.from.coerceIn(cursor, line.text.length)
                val to = part.to.coerceIn(from, line.text.length)
                if (from > cursor) append(line.text.substring(cursor, from))
                append(lrcTag(part.startMs, '<', '>'))
                append(line.text.substring(from, to))
                cursor = to
            }
            if (cursor < line.text.length) append(line.text.substring(cursor))
            appendLine()
        }
    }
}

/** Parses an Enhanced LRC written by [formatEnhancedLrc] back into a [LyricsDocument]. */
internal fun parseEnhancedLrc(lrc: String): LyricsDocument? {
    val lineRegex = Regex("^\\[(\\d{2}):(\\d{2})\\.(\\d{2})](.*)$")
    val wordTagRegex = Regex("<(\\d{2}):(\\d{2})\\.(\\d{2})>")
    val parsed = mutableListOf<LyricLine>()
    for (raw in lrc.lineSequence()) {
        val m = lineRegex.matchEntire(raw.trim()) ?: continue
        val lineStart = parseLrcMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
        val body = m.groupValues[4]
        val matches = wordTagRegex.findAll(body).toList()
        if (matches.isEmpty()) {
            if (body.isNotBlank()) parsed.add(LyricLine(lineStart, lineStart + 2_500L, body.trim()))
        } else {
            val clean = StringBuilder()
            val starts = mutableListOf<Triple<Long, Int, Int>>()
            var bodyPos = 0
            for (idx in matches.indices) {
                val tag = matches[idx]
                if (tag.range.first > bodyPos) clean.append(body.substring(bodyPos, tag.range.first))
                val tMs = parseLrcMs(tag.groupValues[1], tag.groupValues[2], tag.groupValues[3])
                val nextTagStart = matches.getOrNull(idx + 1)?.range?.first ?: body.length
                val seg = body.substring(tag.range.last + 1, nextTagStart)
                val from = clean.length
                clean.append(seg)
                val trimmedEnd = from + seg.trimEnd().length
                if (trimmedEnd > from) starts.add(Triple(tMs, from, trimmedEnd))
                bodyPos = nextTagStart
            }
            val parts = starts.mapIndexed { i, (tMs, from, to) ->
                val endMs = starts.getOrNull(i + 1)?.first?.coerceAtLeast(tMs + 40L) ?: (tMs + 350L)
                LyricPart(tMs, endMs, from, to)
            }
            val lineEnd = parts.lastOrNull()?.endMs ?: (lineStart + 2_500L)
            parsed.add(LyricLine(lineStart, lineEnd, clean.toString(), parts = parts, knownEnd = true))
        }
    }
    if (parsed.isEmpty()) return null
    return LyricsDocument(source = LYRIC_TIMED_ON_PHONE, sourceUrl = "", lines = parsed)
}

private fun lrcTag(ms: Long, open: Char, close: Char): String {
    val safe = ms.coerceAtLeast(0L)
    val min = safe / 60_000L
    val sec = (safe % 60_000L) / 1_000L
    val cs = (safe % 1_000L) / 10L
    return "$open${min.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}.${cs.toString().padStart(2, '0')}$close"
}

private fun parseLrcMs(m: String, s: String, cs: String): Long =
    m.toLong() * 60_000L + s.toLong() * 1_000L + cs.toLong() * 10L

/** Cache of on-device timed LRC files beside the lyrics cache (`filesDir/timed_lyrics`). */
internal class TimedLyricsCache(private val dir: File) {
    private fun fileFor(mediaId: String) = File(dir, "${mediaId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)}.lrc")

    fun write(mediaId: String, doc: LyricsDocument) {
        dir.mkdirs()
        fileFor(mediaId).writeText(formatEnhancedLrc(doc))
    }

    fun read(mediaId: String): LyricsDocument? =
        fileFor(mediaId).takeIf { it.isFile }?.let { runCatching { parseEnhancedLrc(it.readText()) }.getOrNull() }

    companion object {
        @Volatile private var instance: TimedLyricsCache? = null
        fun get(context: Context): TimedLyricsCache = instance ?: synchronized(this) {
            instance ?: TimedLyricsCache(File(context.applicationContext.filesDir, "timed_lyrics")).also { instance = it }
        }
    }
}

/**
 * ONNX Runtime seam for `wav2vec 2.0 base` English CTC (`assets/wav2vec2_en_int8.onnx`).
 * Intentionally unbundled until the owner's 20-song PC trial passes (Phase 4 gate).
 */
internal object LyricTimingModel {
    fun present(context: Context): Boolean = runCatching {
        context.assets.openFd(WAV2VEC_ASSET_NAME).close(); true
    }.getOrDefault(false)
}
