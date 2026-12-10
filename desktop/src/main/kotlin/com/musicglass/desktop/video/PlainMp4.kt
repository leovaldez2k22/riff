package com.musicglass.desktop

import java.io.ByteArrayOutputStream

/**
 * Owner's bug round, 10 December 2026 (FP3): Media Foundation reads none of YouTube's fragmented MP4 pictures (a
 * whole download, one fragment from memory or one from a file: end of stream before the first frame), while the same
 * frames in a plain MP4 decode at once. One video fragment is therefore written as a plain MP4: the init segment's
 * track with its sample tables filled from the fragment's `trun` boxes, and the fragment's samples as one chunk.
 * Returns null for anything it does not understand, so the caller can pass the segment over.
 */
internal fun plainMp4(init: ByteArray, fragment: ByteArray): ByteArray? = runCatching { PlainMp4Writer(init, fragment).write() }.getOrNull()

private class Mp4Box(val type: String, var payload: ByteArray, val children: MutableList<Mp4Box>?) {
    fun child(name: String) = children?.firstOrNull { it.type == name }
    fun size(): Long = 8L + if (children != null) children.sumOf { it.size() } else payload.size.toLong()
    fun writeTo(out: ByteArrayOutputStream) {
        out.write(int32(size())); out.write(type.toByteArray(Charsets.ISO_8859_1))
        if (children != null) children.forEach { it.writeTo(out) } else out.write(payload)
    }
}

private val CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl", "dinf", "edts", "mvex", "moof", "traf")

private fun parseBoxes(bytes: ByteArray, start: Int, end: Int): MutableList<Mp4Box> {
    val boxes = mutableListOf<Mp4Box>()
    var at = start
    while (at + 8 <= end) {
        val length = readU32(bytes, at)
        require(length >= 8 && at + length <= end) { "box size" }
        val type = String(bytes, at + 4, 4, Charsets.ISO_8859_1)
        val body = at + 8
        val stop = (at + length).toInt()
        boxes += if (type in CONTAINERS) Mp4Box(type, ByteArray(0), parseBoxes(bytes, body, stop))
            else Mp4Box(type, bytes.copyOfRange(body, stop), null)
        at = stop
    }
    return boxes
}

private fun readU32(b: ByteArray, at: Int): Long =
    ((b[at].toLong() and 0xff) shl 24) or ((b[at + 1].toLong() and 0xff) shl 16) or ((b[at + 2].toLong() and 0xff) shl 8) or (b[at + 3].toLong() and 0xff)
private fun readU64(b: ByteArray, at: Int): Long = (readU32(b, at) shl 32) or readU32(b, at + 4)
private fun int32(v: Long) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
private fun putU32(b: ByteArray, at: Int, v: Long) { int32(v).copyInto(b, at) }
private fun putU64(b: ByteArray, at: Int, v: Long) { putU32(b, at, v ushr 32); putU32(b, at + 4, v and 0xffffffffL) }

private class Sample(val offset: Int, val size: Int, val duration: Long, val sync: Boolean, val composition: Long)

private class PlainMp4Writer(private val init: ByteArray, private val fragment: ByteArray) {
    fun write(): ByteArray {
        val head = parseBoxes(init, 0, init.size)
        val moov = checkNotNull(head.firstOrNull { it.type == "moov" })
        val trak = checkNotNull(moov.children!!.firstOrNull { it.type == "trak" })
        val trex = moov.child("mvex")?.child("trex")?.payload
        val samples = samples(trex)
        require(samples.isNotEmpty())

        val mdhd = checkNotNull(trak.child("mdia")?.child("mdhd"))
        val total = samples.sumOf { it.duration }
        val mediaScale = if (mdhd.payload[0].toInt() == 1) readU32(mdhd.payload, 20) else readU32(mdhd.payload, 12)
        setDuration(mdhd.payload, if (mdhd.payload[0].toInt() == 1) 24 else 16, total)
        val mvhd = checkNotNull(moov.child("mvhd"))
        val movieScale = if (mvhd.payload[0].toInt() == 1) readU32(mvhd.payload, 20) else readU32(mvhd.payload, 12)
        val movieTotal = if (mediaScale > 0) total * movieScale / mediaScale else total
        setDuration(mvhd.payload, if (mvhd.payload[0].toInt() == 1) 24 else 16, movieTotal)
        trak.child("tkhd")?.let { setDuration(it.payload, if (it.payload[0].toInt() == 1) 28 else 20, movieTotal) }

        // Only the first track is kept; the fragment's samples are its own, and no edit list moves them.
        moov.children!!.removeAll { it.type == "mvex" || (it.type == "trak" && it !== trak) }
        trak.children!!.removeAll { it.type == "edts" }
        val stbl = checkNotNull(trak.child("mdia")?.child("minf")?.child("stbl"))
        val stsd = checkNotNull(stbl.child("stsd"))
        val stco = Mp4Box("stco", ByteArray(12), null)
        stbl.children!!.clear()
        stbl.children += stsd
        stbl.children += table("stts", runs(samples.map { it.duration }))
        if (samples.any { it.composition != 0L }) stbl.children += table("ctts", runs(samples.map { it.composition }),
            version = if (samples.any { it.composition < 0 }) 1 else 0)
        if (!samples.all { it.sync }) stbl.children += Mp4Box("stss", fullBox(samples.indices.filter { samples[it].sync }.map { (it + 1).toLong() }), null)
        stbl.children += Mp4Box("stsc", fullBox(listOf(1L, samples.size.toLong(), 1L), count = 1), null)
        stbl.children += Mp4Box("stsz", ByteArrayOutputStream().apply {
            write(ByteArray(4)); write(int32(0)); write(int32(samples.size.toLong())); samples.forEach { write(int32(it.size.toLong())) }
        }.toByteArray(), null)
        stbl.children += stco

        val ftyp = head.firstOrNull { it.type == "ftyp" }
        val before = (ftyp?.size() ?: 0L) + moov.size() + 8L
        stco.payload = ByteArrayOutputStream().apply { write(ByteArray(4)); write(int32(1)); write(int32(before)) }.toByteArray()
        val out = ByteArrayOutputStream(fragment.size + init.size + samples.size * 16)
        ftyp?.writeTo(out)
        moov.writeTo(out)
        out.write(int32(8L + samples.sumOf { it.size.toLong() })); out.write("mdat".toByteArray(Charsets.ISO_8859_1))
        samples.forEach { out.write(fragment, it.offset, it.size) }
        return out.toByteArray()
    }

    /** Every sample of every `moof` in the fragment, in order, with its place in [fragment]. */
    private fun samples(trex: ByteArray?): List<Sample> {
        val found = mutableListOf<Sample>()
        var at = 0
        while (at + 8 <= fragment.size) {
            val length = readU32(fragment, at).toInt()
            require(length >= 8 && at + length <= fragment.size)
            if (String(fragment, at + 4, 4, Charsets.ISO_8859_1) == "moof") {
                parseBoxes(fragment, at + 8, at + length).filter { it.type == "traf" }.take(1).forEach { found += traf(it, at, trex) }
            }
            at += length
        }
        return found
    }

    private fun traf(traf: Mp4Box, moofAt: Int, trex: ByteArray?): List<Sample> {
        val tfhd = checkNotNull(traf.child("tfhd")).payload
        val flags = readU32(tfhd, 0) and 0xffffff
        var p = 8
        var base = moofAt.toLong()
        if (flags and 0x1L != 0L) { base = readU64(tfhd, p); p += 8 }
        if (flags and 0x2L != 0L) p += 4
        var defaultDuration = trex?.let { readU32(it, 12) } ?: 0L
        var defaultSize = trex?.let { readU32(it, 16) } ?: 0L
        var defaultFlags = trex?.let { readU32(it, 20) } ?: 0L
        if (flags and 0x8L != 0L) { defaultDuration = readU32(tfhd, p); p += 4 }
        if (flags and 0x10L != 0L) { defaultSize = readU32(tfhd, p); p += 4 }
        if (flags and 0x20L != 0L) { defaultFlags = readU32(tfhd, p); p += 4 }
        val out = mutableListOf<Sample>()
        var next = -1L
        for (trun in traf.children!!.filter { it.type == "trun" }) {
            val t = trun.payload
            val version = t[0].toInt()
            val f = readU32(t, 0) and 0xffffff
            val count = readU32(t, 4).toInt()
            var q = 8
            var offset = if (next >= 0) next else base
            if (f and 0x1L != 0L) { offset = base + readU32(t, q).toInt().toLong(); q += 4 }
            var firstFlags: Long? = null
            if (f and 0x4L != 0L) { firstFlags = readU32(t, q); q += 4 }
            repeat(count) { i ->
                var duration = defaultDuration; var size = defaultSize; var sampleFlags = if (i == 0 && firstFlags != null) firstFlags else defaultFlags
                var composition = 0L
                if (f and 0x100L != 0L) { duration = readU32(t, q); q += 4 }
                if (f and 0x200L != 0L) { size = readU32(t, q); q += 4 }
                if (f and 0x400L != 0L) { val own = readU32(t, q); q += 4; if (!(i == 0 && firstFlags != null)) sampleFlags = own }
                if (f and 0x800L != 0L) { val raw = readU32(t, q); composition = if (version == 1) raw.toInt().toLong() else raw; q += 4 }
                require(offset >= 0 && offset + size <= fragment.size)
                out += Sample(offset.toInt(), size.toInt(), duration, sampleFlags and 0x10000L == 0L, composition)
                offset += size
            }
            next = offset
        }
        return out
    }

    private fun setDuration(payload: ByteArray, at: Int, value: Long) {
        if (payload[0].toInt() == 1) putU64(payload, at, value) else putU32(payload, at, value.coerceAtMost(0xffffffffL))
    }

    /** Run-length pairs (count, value) for stts and ctts. */
    private fun runs(values: List<Long>): List<Pair<Long, Long>> {
        val out = mutableListOf<Pair<Long, Long>>()
        for (v in values) if (out.isNotEmpty() && out.last().second == v) out[out.size - 1] = (out.last().first + 1) to v else out += 1L to v
        return out
    }

    private fun table(type: String, entries: List<Pair<Long, Long>>, version: Int = 0) = Mp4Box(type, ByteArrayOutputStream().apply {
        write(byteArrayOf(version.toByte(), 0, 0, 0)); write(int32(entries.size.toLong()))
        entries.forEach { (count, value) -> write(int32(count)); write(int32(value and 0xffffffffL)) }
    }.toByteArray(), null)

    /** A full box of 32-bit values with an entry count; [count] when the values are not one per entry. */
    private fun fullBox(values: List<Long>, count: Int = values.size) = ByteArrayOutputStream().apply {
        write(ByteArray(4)); write(int32(count.toLong())); values.forEach { write(int32(it)) }
    }.toByteArray()
}
