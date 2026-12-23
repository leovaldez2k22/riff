package com.musicglass.personal

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.SeekMap

/**
 * The time each byte of a SABR stream belongs to, from the index Media3 read at its start. YouTube is asked for a time,
 * Media3 asks for a byte: with this a jump starts its download where it lands instead of fetching everything before it.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal object SabrJumps {
    private val maps = object : LinkedHashMap<String, SeekMap>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SeekMap>) = size > MAPS
    }

    @Synchronized fun learn(key: String, map: SeekMap) { if (map.isSeekable && map.durationUs > 0) maps[key] = map }
    @Synchronized fun forget(key: String) { maps.remove(key) }
    /** Where to start for [position], in milliseconds, or null when the stream's index is not known. */
    @Synchronized fun startMs(key: String, position: Long): Long? = maps[key]?.let { timeOf(it, position) }

    /** The start of the last part of the stream that begins at or before [position]; null for its first part. */
    fun timeOf(map: SeekMap, position: Long): Long? {
        var low = 0L; var high = map.durationUs
        if (map.getSeekPoints(0).first.position > position) return null
        while (low < high) { val middle = low + (high - low + 1) / 2
            if (map.getSeekPoints(middle).first.position <= position) low = middle else high = middle - 1 }
        return ((map.getSeekPoints(low).first.timeUs + 999) / 1000).takeIf { it > 0 }
    }

    /** Media3's own source for a SABR stream, which also keeps the stream's index here. */
    fun sources(data: DataSource.Factory): DefaultMediaSourceFactory {
        val standard = DefaultExtractorsFactory()
        return DefaultMediaSourceFactory(data, object : ExtractorsFactory {
            override fun createExtractors(): Array<Extractor> = standard.createExtractors()
            override fun createExtractors(uri: Uri, headers: Map<String, List<String>>): Array<Extractor> {
                val key = "${uri.scheme}:${uri.host}"
                return standard.createExtractors(uri, headers).map { extractor ->
                    object : Extractor by extractor {
                        override fun getUnderlyingImplementation() = extractor.underlyingImplementation
                        override fun getSniffFailureDetails() = extractor.sniffFailureDetails
                        override fun init(output: ExtractorOutput) = extractor.init(object : ExtractorOutput by output {
                            override fun seekMap(map: SeekMap) { learn(key, map); output.seekMap(map) }
                        })
                    }
                }.toTypedArray()
            }
        })
    }
    private const val MAPS = 8
}
