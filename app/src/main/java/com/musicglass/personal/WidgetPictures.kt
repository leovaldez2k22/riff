package com.musicglass.personal

import android.content.Context
import android.graphics.*
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.withTimeoutOrNull

/** The pictures the home widgets are made of, each at the size it is shown. Drawn once for every change, never for progress. */
internal object WidgetPictures {
    private const val LOAD_MS = 3500L
    /** No picture is larger than this, whatever the launcher says: Android refuses an update of more than 1.5 screens. */
    private const val MOST_PX = 720
    const val PLAIN = 0xFF34343C.toInt()

    fun px(context: Context, dp: Int) = (dp * context.resources.displayMetrics.density).toInt().coerceIn(1, MOST_PX)
    /** The corners of a widget: from Android 12 the system cuts them, before that the picture must. */
    fun corner(context: Context): Float = if (Build.VERSION.SDK_INT >= 31) 0f else context.resources.getDimension(R.dimen.widget_corner)

    suspend fun load(context: Context, url: String?, px: Int): Bitmap? {
        if (url.isNullOrBlank()) return null
        return withTimeoutOrNull(LOAD_MS) { suspendCatching {
            SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(px).allowHardware(false).build()).image?.toBitmap()
        }.getOrNull() }
    }
    /** The ground a song stands on: Riff+'s accent when one is set, else the colour of its cover. */
    suspend fun tone(context: Context, state: WidgetState): Int {
        if (!state.available) return PLAIN
        Edition.widgetAccent(context)?.let { return pageTone(androidx.compose.ui.graphics.Color(it)).toArgb() }
        return (state.art?.let { withTimeoutOrNull(LOAD_MS) { artworkColour(context, it) } } ?: moodColour(state.title)).let { pageTone(it).toArgb() }
    }

    /** [source] filling [width] x [height]; without one, a note on [plain], or Riff's mark when [mark]. [corners]: left top, right top, right bottom, left bottom. */
    fun cover(context: Context, source: Bitmap?, width: Int, height: Int, plain: Int, mark: Boolean, corners: FloatArray = FloatArray(4)): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888); val canvas = Canvas(out)
        val shape = Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), FloatArray(8) { corners[it / 2] }, Path.Direction.CW) }
        canvas.drawPath(shape, if (source == null) Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lighter(plain) } else filled(source, 0f, 0f, width.toFloat(), height.toFloat()))
        if (source == null) glyph(context, canvas, width / 2f, height / 2f, minOf(width, height) * if (mark) .95f else .42f, mark)
        return out
    }
    /** A round cover inside the track its progress runs on. */
    fun ring(context: Context, source: Bitmap?, side: Int, tone: Int, mark: Boolean): Bitmap {
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val canvas = Canvas(out); val c = side / 2f
        canvas.drawCircle(c, c, c * RING_MIDDLE, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = side * RING_TRACK; color = tone })
        val r = c * RING_COVER
        canvas.drawCircle(c, c, r, if (source == null) Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lighter(tone) } else filled(source, c - r, c - r, r * 2, r * 2))
        if (source == null) glyph(context, canvas, c, c - r * .58f, r * if (mark) .72f else .5f, mark)
        return out
    }
    /** Covers lying as they fell, the most heard the largest; [lies]: x, y, size and angle in dp. */
    fun heap(context: Context, covers: List<Bitmap?>, lies: List<HeapBody>, width: Int, height: Int, floorX: Float, floorY: Float, ground: Int): Bitmap {
        val scale = minOf(context.resources.displayMetrics.density, MOST_PX * 1.4f / maxOf(width, height)); val corner = corner(context) / context.resources.displayMetrics.density
        val out = Bitmap.createBitmap((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out); canvas.scale(scale, scale)
        canvas.clipPath(Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), corner, corner, Path.Direction.CW) }); canvas.drawColor(ground)
        lies.forEachIndexed { i, body ->
            canvas.save(); canvas.translate(floorX + body.x, floorY + body.y); canvas.rotate(Math.toDegrees(body.angle.toDouble()).toFloat()); val half = body.size / 2
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000; maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL) }
            canvas.drawRoundRect(-half, -half + 5, half, half + 5, 11f, 11f, shadow)
            val cover = covers.getOrNull(i)
            canvas.drawRoundRect(-half, -half, half, half, 11f, 11f, if (cover == null) Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lighter(ground or (0xFF shl 24)) } else filled(cover, -half, -half, body.size, body.size))
            if (cover == null) glyph(context, canvas, 0f, 0f, body.size * .42f, false)
            canvas.restore()
        }
        return out
    }
    /** A cover of Speed dial, with a ring when it is the one that plays. */
    fun tile(context: Context, source: Bitmap?, side: Int, plain: Int, round: Boolean, playing: Boolean): Bitmap {
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val canvas = Canvas(out); val density = context.resources.displayMetrics.density
        val line = 2.5f * density; val away = if (playing) line * 1.9f else 0f
        val edge = RectF(away, away, side - away, side - away); val corner = if (round) side / 2f else (15 * density).coerceAtMost(side * .24f)
        val paint = if (source == null) Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lighter(plain) } else filled(source, edge.left, edge.top, edge.width(), edge.height())
        canvas.drawRoundRect(edge, corner - away * if (round) 1f else .5f, corner - away * if (round) 1f else .5f, paint)
        if (source == null) glyph(context, canvas, side / 2f, side / 2f, side * .4f, false)
        if (playing) canvas.drawRoundRect(line / 2, line / 2, side - line / 2, side - line / 2, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = line; color = 0xFFF9F8FC.toInt() })
        return out
    }

    private fun lighter(colour: Int) = androidx.core.graphics.ColorUtils.blendARGB(colour, Color.WHITE, .12f)
    private fun glyph(context: Context, canvas: Canvas, x: Float, y: Float, size: Float, mark: Boolean) {
        val picture = context.getDrawable(if (mark) R.drawable.ic_launcher_foreground else R.drawable.widget_note) ?: return
        picture.setBounds((x - size / 2).toInt(), (y - size / 2).toInt(), (x + size / 2).toInt(), (y + size / 2).toInt()); picture.draw(canvas)
    }
    private fun filled(source: Bitmap, left: Float, top: Float, width: Float, height: Float) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        val scale = maxOf(width / source.width, height / source.height)
        shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(left + (width - source.width * scale) / 2, top + (height - source.height * scale) / 2) }) }
    }
    // The same as in drawable/widget_ring, which draws the progress.
    private const val RING_MIDDLE = 160f / 170
    private const val RING_TRACK = 9f / 170
    private const val RING_COVER = 144f / 162
}
