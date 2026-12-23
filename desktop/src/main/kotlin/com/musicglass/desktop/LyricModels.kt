package com.musicglass.desktop

import java.io.StringReader
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToLong
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import kotlinx.serialization.json.*

internal data class LyricsTrack(val mediaId: String, val title: String, val artist: String,
    val album: String, val durationMs: Long)
internal data class LyricPart(val startMs: Long, val endMs: Long, val from: Int, val to: Int)
/** A background vocal (TTML role x-bg): its own text and timing, shown under the main line (Q16A). */
internal data class LyricBacking(val startMs: Long, val endMs: Long, val text: String,
    val parts: List<LyricPart> = emptyList())
internal data class LyricLine(val startMs: Long, val endMs: Long, val text: String,
    val parts: List<LyricPart> = emptyList(), val backing: LyricBacking? = null,
    /** Feature 32: the source said when this line's singing ends (word-timed TTML, YRC); not filled in from the next line. */
    val knownEnd: Boolean = false,
    /** Feature 32: an instrumental stretch, drawn as three dots that fill as it passes. Never shared or cached. */
    val gap: Boolean = false,
    /** Feature 25: the line in Latin letters, as the source gave it (TTML spans with role x-roman). */
    val romanized: String? = null, val romanizedAuto:Boolean=false,
    val translations: Map<String,String> = emptyMap()) {
    /** The line is current until both its main text and its background vocal have ended. */
    /**
     * When the singing of this line, its background vocal included, is over: its end, or its last word's end when a
     * held word runs on past it, so the word keeps its glow and no instrumental break starts under it (owner, 30 Oct).
     */
    val untilMs: Long get() = maxOf(endMs, backing?.endMs ?: endMs, parts.maxOfOrNull { it.endMs } ?: endMs,
        backing?.parts?.maxOfOrNull { it.endMs } ?: endMs)
}
internal data class LyricsDocument(val source: String, val sourceUrl: String,
    val lines: List<LyricLine>, val instrumental: Boolean = false) {
    val timed: Boolean get() = lines.any { it.startMs >= 0 }
    val wordTimed: Boolean get() = lines.any { it.parts.isNotEmpty() }
    val quality: Int get() = when { wordTimed -> 3; timed -> 2; instrumental -> 1; else -> 0 }
    /** Feature 1: every language some line has a translation in, in the source's order. */
    val translationLanguages: List<String> get() = lines.flatMap { it.translations.keys }.distinct()
}

/** Feature 1: how many translation languages a line keeps, and how long each text may be. */
internal const val LYRIC_TRANSLATIONS_MAX = 4
internal const val LYRIC_TRANSLATION_CHARS = 500
private val LANGUAGE_TAG = Regex("[A-Za-z]{2,3}(?:-[A-Za-z0-9]{1,8}){0,3}")
internal fun lyricLanguageTag(raw: String?): String? = raw?.trim()?.takeIf { it.matches(LANGUAGE_TAG) }
private fun translationText(raw: String): String? = raw.replace(Regex("\\s+"), " ").trim().take(LYRIC_TRANSLATION_CHARS).takeIf { it.isNotBlank() }

/**
 * Feature 1: the languages in the order they are offered: the first that matches the app's or phone's languages
 * (by language, so "en" matches "en-US"), then the rest as the source listed them (owner, Q1).
 */
internal fun lyricsTranslationOrder(available: List<String>, preferred: List<Locale>): List<String> = available.sortedBy { tag ->
    val language = Locale.forLanguageTag(tag).language
    preferred.indexOfFirst { it.language == language }.let { if (it < 0) Int.MAX_VALUE else it }
}

/**
 * Feature 1: a translation given as timed lines (NetEase's tlyric) joins the line that starts within [toleranceMs]
 * of it. When two lines start that close, or two translations reach one line, the match is ambiguous and the line
 * keeps none.
 */
internal fun withTimedTranslations(doc: LyricsDocument, rows: List<LyricLine>, language: String, toleranceMs: Long = 250): LyricsDocument {
    val hits = mutableMapOf<Int, String?>()
    for (row in rows) {
        val text = translationText(row.text) ?: continue
        val near = doc.lines.indices.filter { doc.lines[it].text.isNotBlank() && kotlin.math.abs(doc.lines[it].startMs - row.startMs) <= toleranceMs }
        val index = near.singleOrNull() ?: continue
        hits[index] = if (index in hits) null else text
    }
    if (hits.values.all { it == null }) return doc
    return doc.copy(lines = doc.lines.mapIndexed { index, line ->
        val text = hits[index]?.takeIf { lyricsNormalize(it) != lyricsNormalize(line.text) } ?: return@mapIndexed line
        line.copy(translations = (line.translations + (language to text)).entries.take(LYRIC_TRANSLATIONS_MAX).associate { it.key to it.value })
    })
}

/**
 * Feature 1: the texts the TTML head keeps for each line key, by language: Apple-style and lrc.red documents list
 * `translations/translation[xml:lang]/text[for]` (and the same under `transliterations`); the line names its key in
 * an `itunes:key` or `lrc:key` attribute.
 */
private fun ttmlKeyedTexts(doc: org.w3c.dom.Document, kind: String): Map<String, Map<String, String>> {
    val out = linkedMapOf<String, Map<String, String>>()
    val groups = doc.getElementsByTagNameNS("*", kind)
    for (i in 0 until groups.length) {
        if (out.size >= LYRIC_TRANSLATIONS_MAX) break
        val group = groups.item(i) as Element
        val language = lyricLanguageTag(group.getAttributeNS(XML_NAMESPACE, "lang")) ?: continue
        val texts = group.getElementsByTagNameNS("*", "text")
        val byKey = linkedMapOf<String, String>()
        for (j in 0 until texts.length.coerceAtMost(2000)) {
            val text = texts.item(j) as Element
            val key = text.getAttribute("for").takeIf { it.isNotBlank() } ?: continue
            translationText(text.textContent)?.let { byKey[key] = it }
        }
        if (byKey.isNotEmpty() && language !in out) out[language] = byKey
    }
    return out
}
private const val XML_NAMESPACE = "http://www.w3.org/XML/1998/namespace"
private fun ttmlLineKey(p: Element): String? {
    val attributes = p.attributes
    for (i in 0 until attributes.length) {
        val attribute = attributes.item(i)
        if ((attribute.localName ?: attribute.nodeName.substringAfter(':')) == "key") return attribute.nodeValue.takeIf { it.isNotBlank() }
    }
    return null
}


internal fun lyricsTimeMs(raw: String?): Long? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val seconds = when {
        value.endsWith("ms") -> value.dropLast(2).toDoubleOrNull()?.div(1000)
        value.endsWith("s") -> value.dropLast(1).toDoubleOrNull()
        value.endsWith("m") -> value.dropLast(1).toDoubleOrNull()?.times(60)
        value.endsWith("h") -> value.dropLast(1).toDoubleOrNull()?.times(3600)
        else -> {
            val chunks = value.split(':')
            if (chunks.size > 3) return null
            var total = 0.0
            for (chunk in chunks) total = total * 60 + (chunk.toDoubleOrNull() ?: return null)
            total
        }
    } ?: return null
    return if (seconds.isFinite() && seconds >= 0 && seconds <= 86400) (seconds * 1000).roundToLong() else null
}

private fun xml(raw: String): org.w3c.dom.Document? = runCatching {
    if (raw.length > 1_000_000 || raw.contains("<!DOCTYPE", true) || raw.contains("<!ENTITY", true)) return null
    val streamFactory=javax.xml.stream.XMLInputFactory.newFactory().apply{
        setProperty(javax.xml.stream.XMLInputFactory.SUPPORT_DTD,false)
        setProperty("javax.xml.stream.isSupportingExternalEntities",false)
        xmlResolver=javax.xml.stream.XMLResolver{_,_,_,_->throw javax.xml.stream.XMLStreamException("External XML is prohibited")}
    }
    val reader=streamFactory.createXMLStreamReader(StringReader(raw))
    try{var depth=0;var nodes=0;while(reader.hasNext())when(reader.next()){
        javax.xml.stream.XMLStreamConstants.START_ELEMENT->{require(++depth<=32&&++nodes<=10000)}
        javax.xml.stream.XMLStreamConstants.END_ELEMENT->depth--
    }}finally{reader.close()}
    val factory = DocumentBuilderFactory.newInstance().apply {
        setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING,true)
        setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD,"")
        setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA,"")
        isNamespaceAware = true
        isExpandEntityReferences = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }
    factory.newDocumentBuilder().apply { setEntityResolver { _, _ -> InputSource(StringReader("")) } }
        .parse(InputSource(StringReader(raw)))
}.getOrNull()

/**
 * A credit, not a sung line (Q18-062): "作曲 : ...", "Lyrics by: ...". Every source's lines pass through here, so a
 * provider that sends them (NetEase does, in its timed and its plain lyrics) never shows them as lyrics.
 */
private val LYRIC_CREDIT = Regex("^(?:(?:lyrics?|composed|written|arranged|produced|mixed|mastered|recorded)(?: by)?|producer|" +
    "作词|作曲|编曲|制作人|监制|混音|母带|录音|和声|词|曲)\\s*[:：]", RegexOption.IGNORE_CASE)
internal fun lyricCredit(text: String) = LYRIC_CREDIT.containsMatchIn(text.trim())

/**
 * Characters a source gave no time of their own (Q18-061: NetEase sends an apostrophe or a comma as a 0 ms word,
 * which is dropped) light with the word they touch: the one before them, else the one after. A run apart from any word
 * (spaces on both sides) stays unlit, as untimed text always has.
 */
internal fun attachUntimed(text: String, parts: List<LyricPart>): List<LyricPart> {
    if (parts.isEmpty()) return parts
    val out = parts.sortedBy { it.from }.toMutableList()
    val owner = IntArray(text.length) { -1 }
    out.forEachIndexed { index, part -> for (i in part.from until part.to) if (owner[i] == -1) owner[i] = index }
    var i = 0
    while (i < text.length) {
        if (owner[i] != -1 || text[i].isWhitespace()) { i++; continue }
        var end = i
        while (end < text.length && owner[end] == -1 && !text[end].isWhitespace()) end++
        val before = if (i > 0) owner[i - 1] else -1
        val after = if (end < text.length) owner[end] else -1
        when {
            before != -1 && out[before].to == i -> out[before] = out[before].copy(to = end)
            after != -1 && out[after].from == end -> out[after] = out[after].copy(from = i)
        }
        i = end
    }
    return out
}

internal fun finishLyricLines(input: List<LyricLine>, durationMs: Long): List<LyricLine> {
    val sorted = input.filter { it.startMs >= 0 && it.startMs <= durationMs + 2000 && !lyricCredit(it.text) }
        .sortedBy { it.startMs }.distinctBy { it.startMs to it.text }.take(2000)
    return sorted.mapIndexed { index, line ->
        val next = sorted.getOrNull(index + 1)?.startMs ?: durationMs
        val end = if (line.endMs > line.startMs) line.endMs.coerceAtMost(durationMs + 2000)
            else next.coerceAtLeast(line.startMs + 1)
        line.copy(endMs = end, knownEnd = line.endMs > line.startMs, parts = attachUntimed(line.text, line.parts.filter {
            it.from >= 0 && it.to > it.from && it.to <= line.text.length &&
                it.startMs >= line.startMs && it.endMs > it.startMs && it.endMs <= end + 500
        }), backing = line.backing?.let { finishBacking(it, line.startMs, end, durationMs) })
    }
}

/** A background vocal keeps its own timing, which may run past the main line's end; only its own window bounds it. */
private fun finishBacking(backing: LyricBacking, lineStart: Long, lineEnd: Long, durationMs: Long): LyricBacking? {
    if (backing.text.isBlank()) return null
    val limit = durationMs + 2000
    val start = backing.startMs.takeIf { it >= 0 } ?: lineStart
    val end = (if (backing.endMs > start) backing.endMs else lineEnd).coerceAtMost(limit)
    if (end <= start) return null
    return LyricBacking(start, end, backing.text, attachUntimed(backing.text, backing.parts.filter {
        it.from >= 0 && it.to > it.from && it.to <= backing.text.length &&
            it.startMs >= start && it.endMs > it.startMs && it.endMs <= end
    }))
}

internal fun parseTtml(raw: String, durationMs: Long, source: String = "Better Lyrics"): LyricsDocument? {
    val doc = xml(raw) ?: return null
    val paragraphs = doc.getElementsByTagNameNS("*", "p")
    val lines = mutableListOf<LyricLine>()
    // Feature 1: the head's translations and transliterations, tied to a line only by a key no other line shares.
    val translated = ttmlKeyedTexts(doc, "translation")
    val transliterated = ttmlKeyedTexts(doc, "transliteration")
    val keyCount = (0 until paragraphs.length.coerceAtMost(2000)).mapNotNull { ttmlLineKey(paragraphs.item(it) as Element) }
        .groupingBy { it }.eachCount()
    for (index in 0 until paragraphs.length.coerceAtMost(2000)) {
        val p = paragraphs.item(index) as Element
        val start = lyricsTimeMs(p.getAttribute("begin")) ?: continue
        val end = lyricsTimeMs(p.getAttribute("end")) ?: 0
        val text = StringBuilder()
        val parts = mutableListOf<LyricPart>()
        // Background vocals (role x-bg) are collected apart, with offsets into their own text (Q16A).
        val backText = StringBuilder()
        val backParts = mutableListOf<LyricPart>()
        // Feature 25: a romanization is kept beside the line, never mixed into the sung text.
        val romanText = StringBuilder()
        val romanParts = mutableListOf<LyricPart>()
        var backStart = Long.MAX_VALUE
        var backEnd = -1L
        val inline = linkedMapOf<String, String>()
        fun spanTime(node: Element): Pair<Long, Long>? {
            val wordStart = lyricsTimeMs(node.getAttribute("begin")) ?: return null
            val wordEnd = lyricsTimeMs(node.getAttribute("end"))
                ?: lyricsTimeMs(node.getAttribute("dur"))?.plus(wordStart) ?: return null
            return (wordStart to wordEnd).takeIf { wordEnd > wordStart }
        }
        fun walk(node: Node, out: StringBuilder, words: MutableList<LyricPart>, depth: Int = 0) {
            if (depth > 24) return
            if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) {
                val value = node.nodeValue
                if (!(value.isBlank() && (value.contains('\n') || value.contains('\r')))) out.append(value)
                return
            }
            if (node is Element) {
                val role = node.getAttributeNS("http://www.w3.org/ns/ttml#metadata", "role")
                // Translation and romanization are not the sung text; a romanization is kept beside it (Feature 25).
                if (role == "x-translation") {
                    // Feature 1: an inline translation counts only when it says its language.
                    lyricLanguageTag(node.getAttributeNS(XML_NAMESPACE, "lang"))?.let { inline[it] = (inline[it].orEmpty() + " " + node.textContent) }
                    return
                }
                if (role in setOf("x-roman", "x-romanization")) {
                    if (romanText.isNotEmpty() && !romanText.last().isWhitespace()) romanText.append(' ')
                    for (child in 0 until node.childNodes.length) walk(node.childNodes.item(child), romanText, romanParts, depth + 1)
                    return
                }
                if (role == "x-bg" && out !== backText) {
                    if (backText.isNotEmpty() && !backText.last().isWhitespace()) backText.append(' ')
                    spanTime(node)?.let { (a, b) -> backStart = minOf(backStart, a); backEnd = maxOf(backEnd, b) }
                    val count = backParts.size
                    walk(node, backText, backParts, depth + 1)
                    backParts.drop(count).forEach { backStart = minOf(backStart, it.startMs); backEnd = maxOf(backEnd, it.endMs) }
                    return
                }
                if (node.localName == "br") { out.append('\n'); return }
            }
            val from = out.length
            val count = words.size
            for (child in 0 until node.childNodes.length) walk(node.childNodes.item(child), out, words, depth + 1)
            if (node is Element && node.localName == "span" && words.size == count && out.length > from)
                spanTime(node)?.let { (a, b) -> words += LyricPart(a, b, from, out.length) }
        }
        walk(p, text, parts)
        fun List<LyricPart>.trimTo(length: Int) = mapNotNull { part -> val to = minOf(part.to, length); if (part.from < to) part.copy(to = to) else null }
        val backing = backText.toString().takeIf { it.isNotBlank() }?.let { raw ->
            // Trailing spaces are trimmed from the text only; word offsets clamp to the trimmed end (M3 H13).
            val trimmed = raw.trimEnd()
            LyricBacking(if (backStart == Long.MAX_VALUE) -1 else backStart, backEnd, trimmed,
                backParts.trimTo(trimmed.length))
        }
        val key = ttmlLineKey(p)?.takeIf { keyCount[it] == 1 }
        val romanized = romanText.toString().trim().replace(Regex("\\s+"), " ").takeIf { it.isNotBlank() }
            ?: key?.takeIf { lyricNeedsRomanizing(text.toString()) }?.let { k -> transliterated.values.firstNotNullOfOrNull { it[k] } }
        val translations = linkedMapOf<String, String>()
        inline.forEach { (language, value) -> translationText(value)?.let { translations[language] = it } }
        if (key != null) translated.forEach { (language, byKey) -> byKey[key]?.let { translations.putIfAbsent(language, it) } }
        val sung = lyricsNormalize(text.toString())
        val lineText = if (backing == null) text.toString() else text.toString().trimEnd()
        if (text.isNotBlank() || backing != null) lines += LyricLine(start, end, lineText, parts.trimTo(lineText.length), backing,
            romanized = romanized, translations = translations.filterValues { lyricsNormalize(it) != sung }.entries
                .take(LYRIC_TRANSLATIONS_MAX).associate { it.key to it.value })
    }
    val result = finishLyricLines(lines, durationMs)
    return result.takeIf { it.isNotEmpty() }?.let { LyricsDocument(source, "https://betterlyrics.org", it) }
}

internal fun parseLrc(raw: String, durationMs: Long, source: String,
    sourceUrl: String): LyricsDocument? {
    val tag = Regex("\\[(\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?)\\]")
    // The [offset:] tag: a positive number brings every line forward (sooner), a negative one holds it back.
    val offset = -(Regex("\\[offset:([+-]?\\d+)\\]", RegexOption.IGNORE_CASE)
        .find(raw)?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(-60_000, 60_000) ?: 0)
    val wordTag = Regex("<(\\d{1,3}:\\d{2}(?:\\.\\d{1,3})?)>")
    val lines = mutableListOf<LyricLine>()
    for (row in raw.lineSequence().take(2000)) {
        val stamps = tag.findAll(row).toList()
        if (stamps.isEmpty()) continue
        val body = row.substring(stamps.last().range.last + 1)
        val wordStamps = wordTag.findAll(body).toList()
        val text = StringBuilder()
        val parts = mutableListOf<LyricPart>()
        if (wordStamps.isEmpty()) text.append(body.trim()) else {
            text.append(body.substring(0, wordStamps.first().range.first))
            for ((i, stamp) in wordStamps.withIndex()) {
                val next = wordStamps.getOrNull(i + 1)
                val from = text.length
                text.append(body.substring(stamp.range.last + 1, next?.range?.first ?: body.length))
                val start = lyricsTimeMs(stamp.groupValues[1])?.plus(offset) ?: continue
                val end = next?.let { lyricsTimeMs(it.groupValues[1]) }?.plus(offset)
                // A final unbounded word stays unhighlighted rather than receiving invented timing.
                if (end != null && end > start && text.length > from)
                    parts += LyricPart(start.coerceAtLeast(0), end, from, text.length)
            }
        }
        fun timeOf(value: String): Long? = lyricsTimeMs(if (value.count { it == ':' } == 2)
            value.substringBeforeLast(':') + "." + value.substringAfterLast(':') else value)
        val first = timeOf(stamps.first().groupValues[1]) ?: continue
        for (stamp in stamps) {
            val time = timeOf(stamp.groupValues[1]) ?: continue
            val shift = time - first
            lines += LyricLine((time + offset).coerceAtLeast(0), 0, text.toString(),
                parts.map { it.copy(startMs = it.startMs + shift, endMs = it.endMs + shift) })
        }
    }
    val result = finishLyricLines(lines, durationMs)
    return result.takeIf { rows -> rows.any { it.text.isNotBlank() } }
        ?.let { LyricsDocument(source, sourceUrl, it) }
}

internal fun parseQrc(raw: String, durationMs: Long, title: String = "", artist: String = ""): LyricsDocument? {
    // Preserve newlines in XML attributes: DOM would normalize literal line breaks to spaces.
    val attribute = Regex("LyricContent=\"([\\s\\S]*?)\"", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)
    val body = if (attribute != null) {
        val safe = attribute.replace("\r", "&#13;").replace("\n", "&#10;")
        xml("<lyrics value=\"$safe\"/>")?.documentElement?.getAttribute("value") ?: return null
    } else raw
    val lineTag = Regex("^\\[(\\d+),(\\d+)\\]")
    val wordTag = Regex("\\((\\d+),(\\d+)\\)")
    // The [offset:] tag: a positive number brings every line forward (sooner), a negative one holds it back.
    val offset = -(Regex("\\[offset:([+-]?\\d+)\\]", RegexOption.IGNORE_CASE)
        .find(body)?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(-60_000,60_000) ?: 0)
    val lines = mutableListOf<LyricLine>()
    for (row in body.lineSequence().take(2000)) {
        val header = lineTag.find(row.trimStart()) ?: continue
        val rest = row.trimStart().substring(header.range.last + 1)
        val start = header.groupValues[1].toLongOrNull() ?: continue
        val length = header.groupValues[2].toLongOrNull() ?: continue
        val text = StringBuilder()
        val parts = mutableListOf<LyricPart>()
        var previous = 0
        for (token in wordTag.findAll(rest)) {
            val from = text.length
            text.append(rest.substring(previous, token.range.first))
            val a = token.groupValues[1].toLongOrNull() ?: continue
            val d = token.groupValues[2].toLongOrNull() ?: continue
            if (d > 0 && text.length > from) parts += LyricPart((a + offset).coerceAtLeast(0), a + offset + d, from, text.length)
            previous = token.range.last + 1
        }
        text.append(rest.substring(previous))
        val value = text.toString()
        if (start < 15_000 && (lyricsNormalize(value) == lyricsNormalize(title) ||
            lyricsNormalize(value) == lyricsNormalize("$title $artist"))) continue
        if (value.isNotBlank()) lines += LyricLine((start + offset).coerceAtLeast(0),
            if (length > 0) start + offset + length else 0, value, parts)
    }
    return finishLyricLines(lines,durationMs).takeIf { it.isNotEmpty() }
        ?.let { LyricsDocument("Better Lyrics \u00B7 QQ", "https://betterlyrics.org", it).withoutTitleLine(LyricsTrack("",title,artist,"",durationMs)) }
}

internal fun lyricsNormalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
internal fun lyricsQueryTitle(value: String): String = value
    .replace(Regex("\\s*[\\[(](?:official (?:music )?(?:video|audio)|lyrics?|lyric video|audio|visuali[sz]er)[\\])]", RegexOption.IGNORE_CASE), "")
    .trim()
internal fun lyricsMatchScore(track: LyricsTrack, title: String, artist: String, durationMs: Long): Double {
    val t = lyricsNormalize(lyricsQueryTitle(track.title))
    val a = lyricsNormalize(playerArtistLabel(track.artist).removeSuffix(" - Topic"))
    val rt = lyricsNormalize(lyricsQueryTitle(title))
    val ra = lyricsNormalize(artist)
    if (t.isEmpty() || a.isEmpty() || t != rt || a != ra) return 0.0
    if (track.durationMs > 0 && kotlin.math.abs(track.durationMs - durationMs) > 3000) return 0.0
    return 1.0 - (kotlin.math.abs(track.durationMs - durationMs).toDouble() / 100_000).coerceAtMost(.03)
}

internal fun startedLyricLine(lines: List<LyricLine>, positionMs: Long): Int {
    var low = 0; var high = lines.size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (lines[mid].startMs <= positionMs) low = mid + 1 else high = mid
    }
    val index = low - 1
    return index.takeIf { it >= 0 && lines[it].startMs >= 0 } ?: -1
}
/** How far back the active set looks for a line that started earlier and is still sung. */
internal const val LYRIC_OVERLAP_SCAN = 24

/**
 * Every line being sung at [positionMs], in order (Q16A). Two voices can overlap; a line stays lit until its
 * own end and its background vocal's end, whichever is later, even when a later line has started and ended.
 */
internal fun activeLyricLines(lines: List<LyricLine>, positionMs: Long): List<Int> {
    val started = startedLyricLine(lines, positionMs)
    if (started < 0) return emptyList()
    val active = ArrayList<Int>(2)
    for (index in started downTo maxOf(0, started - LYRIC_OVERLAP_SCAN + 1)) {
        val line = lines[index]
        if (line.startMs >= 0 && positionMs < line.untilMs && (line.text.isNotBlank() || line.backing != null)) active += index
    }
    active.reverse()
    return active
}

/** [activeLyricLines] plus the instrumental stretch ([withInstrumentalGaps]) being played, if any, so its dots show. */
internal fun activeLyricLinesWithGap(lines: List<LyricLine>, positionMs: Long): List<Int> {
    val gap = lines.indexOfFirst { it.gap && positionMs >= it.startMs && positionMs < it.endMs }
    val sung = activeLyricLines(lines, positionMs)
    return if (gap < 0 || gap in sung) sung else (sung + gap).sorted()
}

/** The most recently started line that is still being sung, or -1. */
internal fun activeLyricLine(lines: List<LyricLine>, positionMs: Long): Int =
    activeLyricLines(lines, positionMs).lastOrNull() ?: -1

/** A sung word: its syllable parts joined, from the first one's start to the last one's end. */
internal data class LyricWord(val from: Int, val to: Int, val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = endMs - startMs
}

/** Syllables with nothing between them (TTML often times syllables) are one word; a space or a gap ends it. */
internal fun lyricWords(text: String, parts: List<LyricPart>): List<LyricWord> {
    val words = mutableListOf<LyricWord>()
    for (part in parts.sortedBy { it.from }) {
        // A provider or fixture can carry offsets past the line's text (R3.8's player test found one); clamp them so
        // the karaoke slice and the held-word scan cannot throw.
        val from = part.from.coerceIn(0, text.length)
        val to = part.to.coerceIn(from, text.length)
        val last = words.lastOrNull()
        val joined = last != null && from == last.to && last.to > 0 && from < text.length &&
            !text[last.to - 1].isWhitespace() && !text[from].isWhitespace()
        if (joined) words[words.lastIndex] = last!!.copy(to = to, startMs = minOf(last.startMs, part.startMs),
            endMs = maxOf(last.endMs, part.endMs))
        else words += LyricWord(from, to, part.startMs, part.endMs)
    }
    return words
}

internal const val HELD_WORD_MS = 900L
internal const val LONG_HELD_WORD_MS = 1600L
internal const val HELD_WORD_RATIO = 1.5

/**
 * Words held out by the singer (Q16A): at least [LONG_HELD_WORD_MS], or at least [HELD_WORD_MS] with a time per
 * letter at least [HELD_WORD_RATIO] times the line's median, so a line sung slowly throughout does not pop
 * every word. Only word-timed lines have any.
 */
internal fun heldLyricWords(text: String, parts: List<LyricPart>): List<LyricWord> {
    val words = lyricWords(text, parts)
    if (words.isEmpty()) return emptyList()
    fun letters(word: LyricWord) = text.substring(word.from, word.to).count { !it.isWhitespace() }.coerceAtLeast(1)
    val perLetter = words.map { it.durationMs.toDouble() / letters(it) }
    return words.filterIndexed { index, word ->
        // Against the rest of the line: a median that holds the word itself is that word in a two-word line,
        // and "queen" in "Dancing queen" could never stand out (Q18-004). A word alone has only the long rule.
        val others = perLetter.filterIndexed { other, _ -> other != index }.sorted()
        word.durationMs >= LONG_HELD_WORD_MS || (others.isNotEmpty() && word.durationMs >= HELD_WORD_MS &&
            perLetter[index] >= others[others.size / 2] * HELD_WORD_RATIO)
    }.mapNotNull { word ->
        // Q18-084: parts often carry the space after a word; at a soft wrap that space measures at the start of
        // the next row, so a held word ending a row was drawn there, over that row's first word. Letters only.
        var from = word.from
        var to = word.to
        while (from < to && text[from].isWhitespace()) from++
        while (to > from && text[to - 1].isWhitespace()) to--
        if (from == to) null else word.copy(from = from, to = to)
    }
}

/** Mobile browse returns raw timedLyricsData rows; older clients wrap lyricLineRenderer. */
internal fun parseYoutubeLyrics(root: JsonElement, durationMs: Long): LyricsDocument? {
    val lines = mutableListOf<LyricLine>()
    var plain = ""
    fun line(row: JsonObject): LyricLine? {
        val range = row["cueRange"] as? JsonObject ?: return null
        val start = (range["startTimeMilliseconds"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
            ?.takeIf { it >= 0 && it <= durationMs + 2000 } ?: return null
        val end = (range["endTimeMilliseconds"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0
        return LyricLine(start, end, catalogText(row["lyricLine"]))
    }
    fun walk(node: JsonElement, depth: Int = 0) {
        if (depth > 32) return
        when (node) {
            is JsonObject -> {
                val data = node["timedLyricsData"] as? JsonArray
                if (data != null) {
                    val rows = data.take(2000).mapNotNull { it as? JsonObject }
                    val parsed = rows.map(::line)
                    // Never silently hide a non-timed verse from a mixed or malformed response.
                    if (rows.isNotEmpty() && parsed.all { it != null }) lines += parsed.filterNotNull()
                    else if (plain.isBlank()) plain = rows.joinToString("\n") { catalogText(it["lyricLine"]) }
                }
                (node["lyricLineRenderer"] as? JsonObject)?.let { line(it)?.let(lines::add) }
                (node["musicDescriptionShelfRenderer"] as? JsonObject)?.let {
                    val description = catalogText(it["description"])
                    if (description.isNotBlank()) plain = description
                }
                node.values.forEach { walk(it, depth + 1) }
            }
            is JsonArray -> node.forEach { walk(it, depth + 1) }
            else -> Unit
        }
    }
    walk(root)
    val timed = finishLyricLines(lines, durationMs)
    if (timed.any { it.text.isNotBlank() }) return LyricsDocument("YouTube Music", "https://music.youtube.com", timed)
    return plain.takeIf { it.isNotBlank() }?.let { LyricsDocument("YouTube Music", "https://music.youtube.com",
        it.lineSequence().take(2000).map { text -> LyricLine(-1, -1, text) }.toList()) }
}

/** Feature 32: a stretch without singing shorter than this isn't worth interrupting the lines for. */
internal const val MIN_LYRIC_GAP_MS = 4_000L

/**
 * Feature 32: the lines with instrumental stretches marked, for display only: an intro before a first line that
 * starts 4 s or later, and a break after any line whose end the source gave ([LyricLine.knownEnd]) when the next
 * line starts 4 s or more after it. A line whose end was filled in from the next line says nothing about silence,
 * so it never gets one; an empty LRC line (a bare timestamp, LRC's own break mark) followed by 4 s becomes one.
 */
internal fun withInstrumentalGaps(lines: List<LyricLine>): List<LyricLine> {
    val timed = lines.filter { it.startMs >= 0 }
    if (timed.isEmpty() || timed.size != lines.size) return lines
    val out = ArrayList<LyricLine>(lines.size + 4)
    if (lines.first().startMs >= MIN_LYRIC_GAP_MS) out += LyricLine(0, lines.first().startMs, "", gap = true)
    lines.forEachIndexed { index, line ->
        val next = lines.getOrNull(index + 1)
        if (line.text.isBlank() && line.backing == null) {
            // LRC's bare timestamp: a break when it lasts, otherwise nothing worth showing. It waits for the line
            // before it to be sung out, a held last word included.
            val start = maxOf(line.startMs, lines.getOrNull(index - 1)?.takeIf { !it.gap }?.untilMs ?: line.startMs)
            if (next != null && next.startMs - start >= MIN_LYRIC_GAP_MS) out += line.copy(startMs = start, endMs = next.startMs, gap = true)
            return@forEachIndexed
        }
        out += line
        if (next == null || !line.knownEnd) return@forEachIndexed
        val end = line.untilMs
        if (next.startMs - end >= MIN_LYRIC_GAP_MS && end > line.startMs) out += LyricLine(end, next.startMs, "", gap = true)
    }
    return out
}

/** Feature 32: how lit each of the three dots is, 0 to 1, at [progress] through the stretch: each owns a third. */
internal fun lyricGapDotFill(progress: Float, dot: Int): Float = (progress * LYRIC_GAP_DOTS - dot).coerceIn(0f, 1f)

internal const val LYRIC_GAP_DOTS = 3
