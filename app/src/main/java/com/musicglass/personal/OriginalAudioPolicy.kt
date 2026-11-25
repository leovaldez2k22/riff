package com.musicglass.personal

import kotlinx.serialization.json.*
import java.net.URLDecoder

private val FORMAT_ARRAYS = listOf("adaptiveFormats", "formats")
private val XTAGS_PARAM = Regex("[?&]xtags=([^&]+)")
private val DRC_TAG = Regex("(?:^|[:;&])drc=1(?:$|[:;&])")
private val ORIGINAL_TAG = Regex("(?:^|[:;&])acont=original(?:$|[:;&])")
private val ALTERNATE_TAG = Regex("(?:^|[:;&])acont=(?:dubbed|dub|descriptive|auto_dubbed)(?:$|[:;&])")

/**
 * Phase 1.4: single-pass filter over YouTube `/player` JSON — drops DRC copies and non-original dubs in one
 * parse/serialize cycle instead of parsing and serializing twice. Returns [raw] untouched when nothing changes.
 */
internal fun originalAudioPlayerResponse(raw: String, onCompressed: (present: Int, removed: Int) -> Unit = { _, _ -> }): String {
    val mayHaveDrc = raw.contains("isDrc") || raw.contains("drc")
    val mayHaveTrack = raw.contains("audioTrack") || raw.contains("acont")
    if (!mayHaveDrc && !mayHaveTrack) return raw
    val root = Json.parseToJsonElement(raw) as? JsonObject ?: return raw
    val originalData = root["streamingData"] as? JsonObject ?: return raw
    var data = originalData
    var changed = false
    if (mayHaveDrc) {
        val afterDrc = dropCompressedAudio(data, onCompressed)
        if (afterDrc != null) { data = afterDrc; changed = true }
    }
    if (mayHaveTrack) {
        val afterLang = keepSourceLanguageAudio(data)
        if (afterLang != null) { data = afterLang; changed = true }
    }
    return if (changed) JsonObject(root.toMutableMap().apply { put("streamingData", data) }).toString() else raw
}

/** Q18-091: how many compressed audio copies a player answer offered and how many were dropped. Counts only. */
internal fun compressedAudioEvent(present: Int, removed: Int) = "audio_drc present=$present removed=$removed"

private fun audioFormat(f: JsonObject) =
    f["mimeType"]?.textOrNull?.startsWith("audio/") == true || f["audioQuality"] != null || f["audioTrack"] != null

private fun formatTags(f: JsonObject): String {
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
