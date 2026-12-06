package com.musicglass.personal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** The orders of an artist's records. [Colour] is Riff's own; the others are YouTube's. */
internal enum class RecordOrder { Popular, Newest, Title, Colour }

/** One side of YouTube's "Albums / Singles & EPs" switch. [token] loads it in its first order. */
internal data class RecordKind(val title: String, val token: String, val selected: Boolean)

/** What a discography page offers besides its records: the switch and the orders, each one request. */
internal data class RecordChoices(val kinds: List<RecordKind> = emptyList(), val orders: Map<RecordOrder, String> = emptyMap())

/** The renderers called [key] anywhere under [node], in order. */
internal fun catalogRenderers(node: JsonElement?, key: String): List<JsonObject> = when (node) {
    is JsonObject -> node.flatMap { (name, value) -> if (name == key && value is JsonObject) listOf(value) else catalogRenderers(value, key) }
    is JsonArray -> node.flatMap { catalogRenderers(it, key) }
    else -> emptyList()
}

/** Read from the keys behind the menu's words, so it works in every language. */
@OptIn(ExperimentalEncodingApi::class)
internal fun recordChoices(root: JsonElement): RecordChoices? {
    val bar = catalogRenderer(root, "musicSideAlignedItemRenderer") ?: return null
    fun token(node: JsonElement?) = catalogRenderer(node, "reloadContinuationData")?.get("continuation")?.textOrNull
    val kinds = catalogRenderers(bar["startItems"], "chipCloudChipRenderer").mapNotNull { chip ->
        token(chip["navigationEndpoint"])?.let { RecordKind(catalogText(chip["text"]), it, (chip["isSelected"] as? JsonPrimitive)?.booleanOrNull == true) }
    }
    val orders = catalogRenderers(bar["endItems"], "musicMultiSelectMenuItemRenderer").mapNotNull { item ->
        val key = item["formItemEntityKey"]?.textOrNull?.replace("%3D", "=") ?: return@mapNotNull null
        val words = runCatching { Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL).decode(key.replace('+', '-').replace('/', '_')).decodeToString() }.getOrNull() ?: return@mapNotNull null
        val order = when {
            "VIEWS" in words -> RecordOrder.Popular
            "RELEASE_DATE" in words -> RecordOrder.Newest
            "RELEASE_TITLE" in words -> RecordOrder.Title
            else -> return@mapNotNull null
        }
        token(item["selectedCommand"])?.let { order to it }
    }.toMap()
    return RecordChoices(kinds, orders).takeIf { it != RecordChoices() }
}

/** Where a cover's colour stands in a row from red through the rainbow, with greys at the end from light to dark. */
internal fun colourPlace(colour: Color): Float {
    val argb = colour.toArgb()
    val r = (argb shr 16 and 255) / 255f; val g = (argb shr 8 and 255) / 255f; val b = (argb and 255) / 255f
    val most = maxOf(r, g, b); val span = most - minOf(r, g, b)
    if (most == 0f || span / most < .3f) return 10f - most
    val hue = when (most) { r -> (g - b) / span; g -> 2 + (b - r) / span; else -> 4 + (r - g) / span }
    return (hue + 6.4f) % 6f
}
