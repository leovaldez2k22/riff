package com.musicglass.desktop

import kotlinx.serialization.json.*

internal fun youtubeInitialData(html: String): JsonElement? {
    val marker = Regex("(?:var\\s+ytInitialData|window\\[\"ytInitialData\"\\]|ytInitialData)\\s*=") .find(html) ?: return null
    val start = html.indexOf('{',marker.range.last+1)
    if(start < 0) return null
    var depth=0;var quoted=false;var escaped=false
    for(i in start until minOf(html.length,start+5_000_000)) {
        val c=html[i]
        if(quoted) { if(escaped) escaped=false else if(c=='\\') escaped=true else if(c=='"') quoted=false }
        else when(c) { '"' -> quoted=true; '{' -> depth++; '}' -> { depth--; if(depth==0) return runCatching { Json.parseToJsonElement(html.substring(start,i+1)) }.getOrNull() } }
    }
    return null
}


internal fun relatedBrowseId(root: JsonElement): String? {
    fun visit(node: JsonElement): String? = when(node) {
        is JsonObject -> {
            val endpoint=node["browseEndpoint"] as? JsonObject
            if(endpoint!=null && catalogValue(endpoint,"pageType")=="MUSIC_PAGE_TYPE_TRACK_RELATED") catalogValue(endpoint,"browseId")
            else node.values.firstNotNullOfOrNull(::visit)
        }
        is JsonArray -> node.firstNotNullOfOrNull(::visit)
        else -> null
    }
    return visit(root)
}
internal fun catalogBrowseFilter(root: JsonElement,label: String): Pair<String,String?>? {
    fun visit(node: JsonElement): Pair<String,String?>? = when(node) {
        is JsonObject -> {
            val chip=(node["chipCloudChipRenderer"] ?: node["musicNavigationButtonRenderer"]) as? JsonObject
            val name=catalogText(chip?.get("text")).ifBlank {catalogText(chip?.get("buttonText"))}
            val endpoint=chip?.get("navigationEndpoint") ?: chip?.get("clickCommand")
            val browse=catalogValue(endpoint,"browseId")
            if(chip!=null && name.equals(label,true) && browse!=null) browse to catalogValue(endpoint,"params")
            else node.values.firstNotNullOfOrNull(::visit)
        }
        is JsonArray -> node.firstNotNullOfOrNull(::visit)
        else -> null
    }
    return visit(root)
}
