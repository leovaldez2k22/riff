package com.musicglass.desktop

/** Small deterministic k-means palette; combines nearby shades of a dominant gradient. */
internal fun dominantArtworkRgb(pixels:IntArray):Int {
    // Lag audit, 27 November 2026: this took about a quarter of Riff's CPU while covers loaded, because every pixel was
    // boxed into a list and every distance went through lambdas. Same algorithm and same arithmetic order on plain arrays,
    // so each cover keeps its colour (PaletteParityTest), roughly a hundred times faster.
    var colors=IntArray(pixels.size);var size=0
    for(p in pixels){val high=maxOf((p shr 16)and 255,(p shr 8)and 255,p and 255);if(high in 24..240)colors[size++]=p}
    if(size==0){colors=pixels;size=pixels.size}
    if(size==0) return 0x283444
    fun channel(p:Int,n:Int)=((p shr (16-n*8))and 255).toFloat()
    fun distance(p:Int,c:FloatArray):Double {
        val d0=channel(p,0)-c[0];val d1=channel(p,1)-c[1];val d2=channel(p,2)-c[2]
        return 0.0+(d0*d0).toDouble()+(d1*d1).toDouble()+(d2*d2).toDouble()
    }
    val centers=ArrayList<FloatArray>(5).apply{add(FloatArray(3){channel(colors[0],it)})}
    repeat(4) {
        var best=colors[0];var bestScore=Double.NEGATIVE_INFINITY
        for(i in 0 until size){val v=colors[i];var near=Double.POSITIVE_INFINITY
            for(c in centers){val d=distance(v,c);if(d<near)near=d}
            if(near>bestScore){bestScore=near;best=v}}
        centers+=FloatArray(3){channel(best,it)}
    }
    var counts=IntArray(5)
    repeat(10) {
        counts=IntArray(5);val sums=Array(5){FloatArray(3)}
        for(i in 0 until size){val p=colors[i];var k=0;var near=distance(p,centers[0])
            for(j in 1 until centers.size){val d=distance(p,centers[j]);if(d<near){near=d;k=j}}
            counts[k]++;val sum=sums[k];sum[0]+=channel(p,0);sum[1]+=channel(p,1);sum[2]+=channel(p,2)}
        for(k in centers.indices)if(counts[k]>0)for(n in 0..2)centers[k][n]=sums[k][n]/counts[k]
    }
    fun hue(c:FloatArray):Float {
        val high=c.max();val low=c.min();val delta=high-low
        if(delta<12f) return -1f
        val h=when(high) {c[0]->(c[1]-c[2])/delta;c[1]->2f+(c[2]-c[0])/delta;else->4f+(c[0]-c[1])/delta}*60f
        return (h+360f)%360f
    }
    fun related(a:FloatArray,b:FloatArray):Boolean {
        val ha=hue(a);val hb=hue(b)
        if(ha<0 || hb<0) return a===b
        val d=kotlin.math.abs(ha-hb)
        return minOf(d,360f-d)<52f && kotlin.math.abs(a.max()-b.max())<110f
    }
    val best=centers.indices.maxByOrNull {i->centers.indices.filter {j->related(centers[i],centers[j])}.sumOf {counts[it]}}!!
    val group=centers.indices.filter {related(centers[best],centers[it])}
    val total=group.sumOf {counts[it]}.coerceAtLeast(1)
    val c=FloatArray(3) {n->group.sumOf {k->(centers[k][n]*counts[k]).toDouble()}.toFloat()/total}
    return (c[0].toInt() shl 16) or(c[1].toInt() shl 8)or c[2].toInt()
}

