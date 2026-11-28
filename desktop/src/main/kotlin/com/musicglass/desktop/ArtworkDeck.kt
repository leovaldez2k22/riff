package com.musicglass.desktop

/** Decoded artwork and derived color deck model. */
internal data class ArtworkDeck(
    val key: String,
    val dominantColor: Int,
    val meshColors: IntArray,
    val width: Int,
    val height: Int
) {
    val estimatedMemoryBytes: Long get() = (width.toLong() * height.toLong() * 4L) + 256L

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ArtworkDeck) return false
        return key == other.key &&
               dominantColor == other.dominantColor &&
               meshColors.contentEquals(other.meshColors)
    }
    override fun hashCode(): Int = key.hashCode()
}
