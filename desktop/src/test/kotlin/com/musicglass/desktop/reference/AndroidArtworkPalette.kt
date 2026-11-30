// Unmodified pure Android reference except package; source equality is checked by PaletteParityTest.
package com.musicglass.desktop.reference

/** Small deterministic k-means palette; combines nearby shades of a dominant gradient. */
internal fun dominantArtworkRgb(pixels:IntArray):Int {
    var filteredCount = 0
    for (p in pixels) {
        val m = maxOf((p shr 16) and 255, (p shr 8) and 255, p and 255)
        if (m in 24..240) filteredCount++
    }
    val colors = if (filteredCount > 0) {
        IntArray(filteredCount).also { out ->
            var idx = 0
            for (p in pixels) {
                val m = maxOf((p shr 16) and 255, (p shr 8) and 255, p and 255)
                if (m in 24..240) out[idx++] = p
            }
        }
    } else pixels
    if (colors.isEmpty()) return 0x283444
    fun distSq(p: Int, cr: Float, cg: Float, cb: Float): Float {
        val dr = ((p shr 16) and 255) - cr
        val dg = ((p shr 8) and 255) - cg
        val db = (p and 255) - cb
        return dr * dr + dg * dg + db * db
    }
    val cR = FloatArray(5); val cG = FloatArray(5); val cB = FloatArray(5)
    cR[0] = ((colors[0] shr 16) and 255).toFloat()
    cG[0] = ((colors[0] shr 8) and 255).toFloat()
    cB[0] = (colors[0] and 255).toFloat()
    for (ci in 1 until 5) {
        var bestP = colors[0]; var bestD = -1f
        for (p in colors) {
            var minD = Float.MAX_VALUE
            for (j in 0 until ci) {
                val d = distSq(p, cR[j], cG[j], cB[j])
                if (d < minD) minD = d
            }
            if (minD > bestD) { bestD = minD; bestP = p }
        }
        cR[ci] = ((bestP shr 16) and 255).toFloat()
        cG[ci] = ((bestP shr 8) and 255).toFloat()
        cB[ci] = (bestP and 255).toFloat()
    }
    val counts = IntArray(5); val sumR = FloatArray(5); val sumG = FloatArray(5); val sumB = FloatArray(5)
    repeat(10) {
        counts.fill(0); sumR.fill(0f); sumG.fill(0f); sumB.fill(0f)
        for (p in colors) {
            var bestK = 0; var minD = distSq(p, cR[0], cG[0], cB[0])
            for (k in 1 until 5) {
                val d = distSq(p, cR[k], cG[k], cB[k])
                if (d < minD) { minD = d; bestK = k }
            }
            counts[bestK]++
            sumR[bestK] += ((p shr 16) and 255).toFloat()
            sumG[bestK] += ((p shr 8) and 255).toFloat()
            sumB[bestK] += (p and 255).toFloat()
        }
        for (k in 0 until 5) if (counts[k] > 0) {
            val inv = 1f / counts[k]
            cR[k] = sumR[k] * inv; cG[k] = sumG[k] * inv; cB[k] = sumB[k] * inv
        }
    }
    val centers = Array(5) { k -> floatArrayOf(cR[k], cG[k], cB[k]) }
    fun hue(c:FloatArray):Float {
        val high=maxOf(c[0],c[1],c[2]);val low=minOf(c[0],c[1],c[2]);val delta=high-low
        if(delta<12f) return -1f
        val h=when(high) {c[0]->(c[1]-c[2])/delta;c[1]->2f+(c[2]-c[0])/delta;else->4f+(c[0]-c[1])/delta}*60f
        return (h+360f)%360f
    }
    fun related(a:FloatArray,b:FloatArray):Boolean {
        val ha=hue(a);val hb=hue(b)
        if(ha<0 || hb<0) return a===b
        val d=kotlin.math.abs(ha-hb)
        return minOf(d,360f-d)<52f && kotlin.math.abs(maxOf(a[0],a[1],a[2])-maxOf(b[0],b[1],b[2]))<110f
    }
    val best=centers.indices.maxByOrNull {i->centers.indices.filter {j->related(centers[i],centers[j])}.sumOf {counts[it]}}!!
    val group=centers.indices.filter {related(centers[best],centers[it])}
    val total=group.sumOf {counts[it]}.coerceAtLeast(1)
    val c=FloatArray(3) {n->group.sumOf {k->(centers[k][n]*counts[k]).toDouble()}.toFloat()/total}
    return (c[0].toInt() shl 16) or(c[1].toInt() shl 8)or c[2].toInt()
}
