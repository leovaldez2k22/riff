package com.musicglass.personal

import kotlinx.serialization.json.*
import java.net.URLDecoder

private val FORMAT_ARRAYS = listOf("adaptiveFormats", "formats")
private val XTAGS_PARAM = Regex("[?&]xtags=([^&]+)")
private val DRC_TAG = Regex("(?:^|[:;&])drc=1(?:$|[:;&])")
internal val ORIGINAL_TAG = Regex("(?:^|[:;&])acont=original(?:$|[:;&])")
private val ALTERNATE_TAG = Regex("(?:^|[:;&])acont=(?:dubbed|dub|descriptive|auto_dubbed)(?:$|[:;&])")

/**
 * Phase 1.4: single-pass filter over YouTube `/player` JSON — drops DRC copies and non-original dubs in one
 * parse/serialize cycle instead of parsing and serializing twice. Returns [raw] untouched when nothing changes.
 */
internal fun originalAudioPlayerResponse(raw: String, wishes: StreamWishes? = null, onAnswer: (JsonObject) -> Unit = {}, onCompressed: (present: Int, removed: Int) -> Unit = { _, _ -> }): String {
    val mayHaveDrc = raw.contains("isDrc") || raw.contains("drc")
    val mayHaveTrack = raw.contains("audioTrack") || raw.contains("acont")
    val plain = !PlainFiles.none
    if (!mayHaveDrc && !mayHaveTrack && wishes == null && !plain && SoundTracks.none) return raw
    val root = Json.parseToJsonElement(raw) as? JsonObject ?: return raw
    onAnswer(root)
    val videoId = ((root["videoDetails"] as? JsonObject)?.get("videoId") as? JsonPrimitive)?.contentOrNull
    val originalData = root["streamingData"] as? JsonObject ?: return raw
    var data = originalData
    var changed = false
    if (mayHaveDrc) {
        val afterDrc = dropCompressedAudio(data, onCompressed)
        if (afterDrc != null) { data = afterDrc; changed = true }
    }
    // What was picked for this video goes before what the settings say.
    val pick = SoundTracks.picked(videoId)
    if (pick != null && !pick.original) keepPickedAudio(data, pick.id) { SoundTracks.misses(videoId!!) }?.let { data = it; changed = true }
    else if (mayHaveTrack) {
        val afterLang = wishes?.takeIf { pick == null }?.language?.let { keepSpokenAudio(data, it) } ?: keepSourceLanguageAudio(data)
        if (afterLang != null) { data = afterLang; changed = true }
    }
    if (plain && PlainFiles.wants(videoId)) plainFormats(data)?.let { data = it; changed = true }
    else wishes?.let { wishedPictures(data, it) }?.let { data = it; changed = true }
    return if (changed) JsonObject(root.toMutableMap().apply { put("streamingData", data) }).toString() else raw
}

/** The videos being fetched for a file that other apps are to play. Only the full Riff ever names one. */
internal object PlainFiles {
    private val ids = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    val none get() = ids.isEmpty()
    fun wants(id: String?) = id != null && id in ids
    fun begin(id: String) { ids += id }
    fun end(id: String) { ids -= id }
}

/**
 * What a gallery, a television or an older computer plays: H.264 and AAC wherever YouTube has them, which for the picture is up to
 * 1080p. A larger size keeps VP9, or AV1 when there is nothing else. Null when nothing changes.
 */
internal fun plainFormats(data: JsonObject): JsonObject? {
    // Two rounds: the first takes AV1 away wherever another kind is left, the second leaves H.264 where there is some.
    var now = data
    for (round in listOf(StreamWishes(softly = setOf("av01"), hdr = false), StreamWishes(codec = "avc1", hdr = false))) now = wishedPictures(now, round) ?: now
    val all = now["adaptiveFormats"] as? JsonArray ?: return now.takeIf { it !== data }
    fun aac(f: JsonObject) = f["mimeType"]?.textOrNull.orEmpty().let { it.startsWith("audio/mp4") && it.contains("mp4a") }
    val sounds = all.filterIsInstance<JsonObject>().filter(::audioFormat)
    if (sounds.any(::aac) && !sounds.all(::aac)) now = JsonObject(now.toMutableMap().apply { put("adaptiveFormats", JsonArray(all.filter { it !is JsonObject || !audioFormat(it) || aac(it) })) })
    return now.takeIf { it !== data }
}

/** Q18-091: how many compressed audio copies a player answer offered and how many were dropped. Counts only. */
internal fun compressedAudioEvent(present: Int, removed: Int) = "audio_drc present=$present removed=$removed"

internal fun audioFormat(f: JsonObject) =
    f["mimeType"]?.textOrNull?.startsWith("audio/") == true || f["audioQuality"] != null || f["audioTrack"] != null

internal fun formatTags(f: JsonObject): String {
    val tag = f["xtags"]?.textOrNull.orEmpty()
    val url = f["url"]?.textOrNull.orEmpty()
    val encoded = XTAGS_PARAM.find(url)?.groupValues?.get(1).orEmpty()
    return runCatching { URLDecoder.decode("$tag:$encoded", "UTF-8") }.getOrDefault(tag).lowercase()
}

/**
 * Q18-091: YouTube can offer a dynamic-range-compressed copy of a format beside the normal one (isDrc, or drc=1 in its
 * tags); the compressed copy squashes a song's loud and quiet parts. It is dropped whenever a normal copy is offered.
 */
internal fun withoutCompressedAudio(raw: String, onCompressed: (present: Int, removed: Int) -> Unit = { _, _ -> }): String {
    if (!raw.contains("isDrc") && !raw.contains("drc")) return raw
    val root = Json.parseToJsonElement(raw) as? JsonObject ?: return raw
    val data = root["streamingData"] as? JsonObject ?: return raw
    val edited = dropCompressedAudio(data, onCompressed) ?: return raw
    return JsonObject(root.toMutableMap().apply { put("streamingData", edited) }).toString()
}

private fun dropCompressedAudio(data: JsonObject, onCompressed: (present: Int, removed: Int) -> Unit): JsonObject? {
    fun compressed(f: JsonObject) =
        (f["isDrc"] as? JsonPrimitive)?.booleanOrNull == true || DRC_TAG.containsMatchIn(formatTags(f))
    val audios = FORMAT_ARRAYS.flatMap { (data[it] as? JsonArray).orEmpty() }.filterIsInstance<JsonObject>().filter(::audioFormat)
    val present = audios.count(::compressed)
    if (present == 0) return null
    if (present == audios.size) { onCompressed(present, 0); return null }
    onCompressed(present, present)
    val edited = data.toMutableMap()
    for (key in FORMAT_ARRAYS) (data[key] as? JsonArray)?.let { array ->
        edited[key] = JsonArray(array.filter { node -> (node as? JsonObject)?.let { !audioFormat(it) || !compressed(it) } ?: true })
    }
    return JsonObject(edited)
}

/**
 * Only the sound with this [id]. An answer without it is left with no sound at all, not even with one mixed into a picture:
 * the next client is asked then, instead of another language playing.
 */
private fun keepPickedAudio(data: JsonObject, id: String, onMissing: () -> Unit): JsonObject? {
    val all = (data["adaptiveFormats"] as? JsonArray).orEmpty(); val sounds = all.filterIsInstance<JsonObject>().filter(::audioFormat)
    val has = sounds.any { soundTrackId(it) == id }; if (!has) onMissing()
    if (has && sounds.all { soundTrackId(it) == id } && listOf("formats", "hlsManifestUrl", "dashManifestUrl").none { it in data }) return null
    val edited = data.toMutableMap(); edited["adaptiveFormats"] = JsonArray(all.filter { node -> (node as? JsonObject)?.let { !audioFormat(it) || soundTrackId(it) == id } ?: true })
    edited.remove("formats"); edited.remove("hlsManifestUrl"); edited.remove("dashManifestUrl"); if (!has) edited.remove("serverAbrStreamingUrl")
    return JsonObject(edited)
}

/** A dub in [language], where there is one. */
private fun keepSpokenAudio(data: JsonObject, language: String): JsonObject? {
    fun spoken(f: JsonObject) = ((f["audioTrack"] as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull?.substringBefore('.')?.substringBefore('-') == language && !formatTags(f).contains("acont=descriptive")
    val audios = (data["adaptiveFormats"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter(::audioFormat)
    if (audios.none(::spoken) || audios.all(::spoken)) return null
    val edited = data.toMutableMap(); edited["adaptiveFormats"] = JsonArray((data["adaptiveFormats"] as JsonArray).filter { node -> (node as? JsonObject)?.let { !audioFormat(it) || spoken(it) } ?: true })
    edited.remove("formats"); edited.remove("hlsManifestUrl"); edited.remove("dashManifestUrl")
    return JsonObject(edited)
}

/** The pictures [wishes] leaves, size by size, so no size is lost. Null when nothing changes. */
internal fun wishedPictures(data: JsonObject, wishes: StreamWishes): JsonObject? {
    val all = data["adaptiveFormats"] as? JsonArray ?: return null
    fun number(f: JsonObject, key: String) = (f[key] as? JsonPrimitive)?.longOrNull ?: 0L
    fun kind(f: JsonObject) = f["mimeType"]?.textOrNull.orEmpty().substringAfter("codecs=\"", "").let { codecs -> when { codecs.startsWith("vp9") || codecs.startsWith("vp09") -> "vp9"; else -> codecs.take(4) } }
    fun hdr(f: JsonObject) = f["qualityLabel"]?.textOrNull.orEmpty().contains("HDR") || (f["colorInfo"] as? JsonObject)?.get("transferCharacteristics")?.textOrNull.orEmpty().let { it.contains("SMPTEST2084") || it.contains("ARIB_STD_B67") }
    val pictures = all.filterIsInstance<JsonObject>().filter { it["mimeType"]?.textOrNull?.startsWith("video/") == true }
    val kept = pictures.groupBy { minOf(number(it, "width"), number(it, "height")) }.values.flatMapTo(HashSet<JsonObject>()) { size -> var left = size
        fun narrow(keep: (JsonObject) -> Boolean) { left.filter(keep).takeIf { it.isNotEmpty() }?.let { left = it } }
        if (!wishes.hdr) narrow { !hdr(it) }
        if (wishes.codec != null) narrow { kind(it) == wishes.codec } else if (wishes.softly.isNotEmpty()) narrow { kind(it) !in wishes.softly }
        if (wishes.small) { narrow { number(it, "fps") <= 30 }; left = listOfNotNull(left.minByOrNull { number(it, "bitrate") }) }
        left }
    // A size is its short side: 1080p of a tall video is 1080 wide and 1920 high. The library measures only the height, and gave such a video 606 lines across.
    fun tall(f: JsonObject) = number(f, "height") > number(f, "width") && number(f, "width") > 0
    if (kept.size == pictures.toSet().size && pictures.none(::tall)) return null
    return JsonObject(data.toMutableMap().apply { put("adaptiveFormats", JsonArray(all.filter { it !in pictures || it in kept }.map { one -> if (one is JsonObject && one in kept && tall(one)) JsonObject(one + mapOf("width" to one.getValue("height"), "height" to one.getValue("width"))) else one })) })
}

private fun keepSourceLanguageAudio(data: JsonObject): JsonObject? {
    val formats = FORMAT_ARRAYS.flatMap { (data[it] as? JsonArray).orEmpty() }.filterIsInstance<JsonObject>()
    fun name(f: JsonObject) = ((f["audioTrack"] as? JsonObject)?.get("displayName") as? JsonPrimitive)?.contentOrNull.orEmpty().lowercase()
    fun id(f: JsonObject) = ((f["audioTrack"] as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull
    fun original(f: JsonObject) = ORIGINAL_TAG.containsMatchIn(formatTags(f)) || name(f).contains("original")
    fun alternate(f: JsonObject) = ALTERNATE_TAG.containsMatchIn(formatTags(f)) || name(f).contains("dubbed") || name(f).contains("audio description")
    val audios = formats.filter(::audioFormat)
    val originals = audios.filter(::original)
    val originalIds = originals.mapNotNull(::id).toSet()
    val trackIds = audios.mapNotNull(::id).toSet()
    val multi = trackIds.size > 1 || audios.any(::alternate)
    if (originals.isEmpty() && !multi) return null
    val edited = data.toMutableMap()
    for (key in FORMAT_ARRAYS) (data[key] as? JsonArray)?.let { array ->
        edited[key] = JsonArray(array.filter { node ->
            val f = node as? JsonObject ?: return@filter true
            if (!audioFormat(f)) true else !alternate(f) && (original(f) || id(f)?.let { it in originalIds } == true)
        })
    }
    // A manifest default could reintroduce the removed dub; resolve one selected original format.
    edited.remove("hlsManifestUrl"); edited.remove("dashManifestUrl")
    if (originals.isEmpty()) edited.remove("serverAbrStreamingUrl")
    return JsonObject(edited)
}
