package com.musicglass.desktop

import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File
import kotlin.random.Random
import kotlin.test.assertSame

/** The renderer index (11 December 2026 profile) answers every question exactly as the depth-first search does. */
class CatalogRendererIndexTest {
    private val keys = (0 until 40).map { "key$it" }

    /** A large tree in which keys repeat at many depths, with object, array and plain values under the same key. */
    private fun tree(random: Random, depth: Int): JsonElement = when {
        depth == 0 || random.nextInt(10) == 0 -> JsonPrimitive(random.nextInt())
        random.nextInt(4) == 0 -> JsonArray(List(random.nextInt(1, 6)) { tree(random, depth - 1) })
        else -> JsonObject((0 until random.nextInt(1, 6)).associate { keys[random.nextInt(keys.size)] to tree(random, depth - 1) })
    }

    @Test fun indexedAnswersMatchTheSearchOnLargeTrees() {
        for (seed in 1..6) {
            val random = Random(seed)
            val root = JsonObject(mapOf("contents" to JsonArray(List(400) { tree(random, 7) })))
            repeat(3) { round ->
                for (key in keys + listOf("absent", "musicResponsiveHeaderRenderer")) {
                    assertSame(catalogRendererSearch(root, key), catalogRenderer(root, key), "seed $seed round $round key $key")
                    // A lookup on a small part in between must not change the next answer about the whole tree.
                    val part = (root["contents"] as JsonArray)[random.nextInt(400)]
                    assertSame(catalogRendererSearch(part, key), catalogRenderer(part, key), "part, seed $seed key $key")
                }
            }
        }
    }

    @Test fun indexedAnswersMatchOnRecordedResponses() {
        val files = File("src/test/resources").walkTopDown().filter { it.extension == "json" && it.path.contains("provider|account-library|phase6".toRegex()) }.toList()
        check(files.isNotEmpty())
        for (file in files) {
            val root = Json.parseToJsonElement(file.readText())
            val all = mutableSetOf<String>()
            fun collect(node: JsonElement) { when (node) { is JsonObject -> node.forEach { (k, v) -> all += k; collect(v) }; is JsonArray -> node.forEach(::collect); else -> {} } }
            collect(root)
            repeat(2) { for (key in all + "absent") assertSame(catalogRendererSearch(root, key), catalogRenderer(root, key), "${file.name} $key") }
        }
    }
}
