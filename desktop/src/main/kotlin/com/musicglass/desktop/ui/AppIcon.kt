package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.BasicStroke
import java.awt.Color as AwtColor
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * PLAN.md Task 15.3: draws Riff's 16 app icon designs (7 styles + 9 patterned tiles) in any of the 16 colours
 * from Riff's exact ribbon geometry (`scripts/appearance/generate_icons.py`), at any pixel size, for the window,
 * Windows taskbar button, system tray, and Settings → Look live preview.
 */
internal object AppIcon {
    private const val VIEWPORT = 108.0
    // The ring reserves more room around the ribbons so they stay inside its inner edge.
    fun ribbonScale(design: IconDesign): Float = if (design == IconDesign.Ring) 1.10f else 1.62f
    private val DARK = AwtColor(9, 9, 11)
    private val LIGHT = AwtColor(245, 244, 248)
    private val WHITE = AwtColor(255, 255, 255)

    private val ribbonTop: Path2D.Double = Path2D.Double().apply {
        moveTo(27.0, 49.0)
        curveTo(37.0, 57.0, 43.0, 41.0, 51.0, 34.0)
        curveTo(61.0, 25.0, 71.0, 30.0, 78.0, 41.0)
        curveTo(66.0, 34.0, 61.0, 43.0, 53.0, 51.0)
        curveTo(43.0, 61.0, 34.0, 60.0, 27.0, 49.0)
        closePath()
    }

    private val ribbonBot: Path2D.Double = Path2D.Double().apply {
        moveTo(29.0, 64.0)
        curveTo(41.0, 73.0, 47.0, 59.0, 55.0, 52.0)
        curveTo(66.0, 41.0, 76.0, 46.0, 81.0, 56.0)
        curveTo(68.0, 49.0, 64.0, 63.0, 56.0, 70.0)
        curveTo(46.0, 80.0, 36.0, 76.0, 29.0, 64.0)
        closePath()
    }

    private val badge: Path2D.Double = Path2D.Double().apply {
        moveTo(72.7, 25.0)
        lineTo(75.3, 25.0); lineTo(75.3, 27.7); lineTo(78.0, 27.7)
        lineTo(78.0, 30.3); lineTo(75.3, 30.3); lineTo(75.3, 33.0)
        lineTo(72.7, 33.0); lineTo(72.7, 30.3); lineTo(70.0, 30.3)
        lineTo(70.0, 27.7); lineTo(72.7, 27.7)
        closePath()
    }

    private fun awtColor(argb: Long): AwtColor =
        AwtColor(((argb shr 16) and 0xFF).toInt(), ((argb shr 8) and 0xFF).toInt(), (argb and 0xFF).toInt())

    private fun blend(a: AwtColor, b: AwtColor, t: Double): AwtColor {
        val r = (a.red + (b.red - a.red) * t).roundToInt().coerceIn(0, 255)
        val g = (a.green + (b.green - a.green) * t).roundToInt().coerceIn(0, 255)
        val bl = (a.blue + (b.blue - a.blue) * t).roundToInt().coerceIn(0, 255)
        return AwtColor(r, g, bl)
    }

    private fun withAlpha(c: AwtColor, alpha: Double): AwtColor =
        AwtColor(c.red, c.green, c.blue, (alpha * 255.0).roundToInt().coerceIn(0, 255))

    /** Renders [design] in [colour] to an ARGB [BufferedImage] of [size]x[size] pixels with rounded-square clipping. */
    fun renderImage(design: IconDesign, colour: AccentPreset, size: Int = 256, rounded: Boolean = true): BufferedImage {
        val px = size.coerceIn(16, 512)
        val image = BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            val scale = px / VIEWPORT
            g.scale(scale, scale)
            if (rounded) {
                g.clip = RoundRectangle2D.Double(0.0, 0.0, VIEWPORT, VIEWPORT, 24.0, 24.0)
            }
            val front = awtColor(colour.icon)
            val partner = awtColor(colour.partner)
            drawBackground(g, design, front, partner)
            drawForeground(g, design, front, partner)
        } finally {
            g.dispose()
        }
        return image
    }

    /** Multi-resolution icon set for Windows titlebar, taskbar button, and Alt+Tab switcher. */
    fun windowImages(design: IconDesign, colour: AccentPreset): List<BufferedImage> =
        listOf(16, 24, 32, 48, 64, 128, 256).map { renderImage(design, colour, it) }

    /**
     * Encodes [design] in [colour] as a standard Vista+ multi-resolution PNG-in-ICO byte array (16..256 px) suitable
     * for Win32 `LoadImageW`, `WM_SETICON`, and Windows `.lnk` Desktop/Start Menu/Taskbar shortcuts.
     */
    fun encodeIco(
        design: IconDesign,
        colour: AccentPreset,
        sizes: List<Int> = listOf(16, 24, 32, 48, 64, 128, 256),
    ): ByteArray {
        require(sizes.isNotEmpty())
        val frames = sizes.map { size ->
            val clamped = size.coerceIn(16, 256)
            val baos = ByteArrayOutputStream()
            check(ImageIO.write(renderImage(design, colour, clamped), "png", baos)) { "Failed to encode PNG icon frame" }
            clamped to baos.toByteArray()
        }
        val headerAndDirBytes = 6 + frames.size * 16
        val totalBytes = headerAndDirBytes + frames.sumOf { it.second.size }
        val buf = ByteBuffer.allocate(totalBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0) // reserved
        buf.putShort(1) // type = 1 (ICO)
        buf.putShort(frames.size.toShort())
        var offset = headerAndDirBytes
        for ((size, png) in frames) {
            val dim = if (size >= 256) 0 else size
            buf.put(dim.toByte()) // width (0 = 256)
            buf.put(dim.toByte()) // height (0 = 256)
            buf.put(0) // color palette count
            buf.put(0) // reserved
            buf.putShort(1) // color planes
            buf.putShort(32) // bits per pixel
            buf.putInt(png.size)
            buf.putInt(offset)
            offset += png.size
        }
        for ((_, png) in frames) {
            buf.put(png)
        }
        return buf.array()
    }

    /** Atomically writes a multi-resolution `.ico` file for [design] and [colour] to [target]. */
    fun writeIco(design: IconDesign, colour: AccentPreset, target: File): File {
        target.parentFile?.mkdirs()
        val bytes = encodeIco(design, colour)
        val tmp = File(target.parentFile, "${target.name}.${System.nanoTime()}.tmp")
        try {
            tmp.writeBytes(bytes)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
        return target
    }

    /** Compose [Painter] for `Window(icon = ...)` and Settings previews (PLAN.md Task 15.3 signature). */
    fun painter(design: IconDesign, colour: AccentPreset, size: Int = 256): Painter =
        BitmapPainter(renderImage(design, colour, size).toComposeImageBitmap())

    private fun drawBackground(g: Graphics2D, design: IconDesign, front: AwtColor, partner: AwtColor) {
        when (design) {
            IconDesign.A, IconDesign.D, IconDesign.E, IconDesign.H -> fillRect(g, DARK)
            IconDesign.C -> fillRect(g, front)
            IconDesign.F -> fillRect(g, LIGHT)
            IconDesign.I -> fillRect(g, blend(DARK, front, 0.18))
            IconDesign.Deep -> fillRect(g, blend(DARK, front, 0.36))
            IconDesign.Pastel -> fillRect(g, blend(WHITE, front, 0.30))
            IconDesign.Split -> {
                fillRect(g, front)
                g.color = blend(front, DARK, 0.32)
                g.fill(Path2D.Double().apply { moveTo(108.0, 0.0); lineTo(108.0, 108.0); lineTo(0.0, 108.0); closePath() })
            }
            IconDesign.Horizon -> {
                g.color = blend(DARK, front, 0.14)
                g.fillRect(0, 0, 108, 56)
                g.color = front
                g.fillRect(0, 56, 108, 52)
            }
            IconDesign.Stripes -> {
                fillRect(g, DARK)
                g.color = withAlpha(front, 0.20)
                var offset = -96.0
                while (offset < 120.0) {
                    val stripe = Path2D.Double().apply {
                        moveTo(offset, 108.0); lineTo(offset + 108.0, 0.0)
                        lineTo(offset + 115.0, 0.0); lineTo(offset + 7.0, 108.0); closePath()
                    }
                    g.fill(stripe)
                    offset += 18.0
                }
            }
            IconDesign.Dots -> {
                fillRect(g, DARK)
                g.color = withAlpha(front, 0.24)
                var x = 18.0
                while (x < 96.0) {
                    var y = 18.0
                    while (y < 96.0) {
                        g.fill(Ellipse2D.Double(x - 2.4, y - 2.4, 4.8, 4.8))
                        y += 16.0
                    }
                    x += 16.0
                }
            }
            IconDesign.Duotone -> {
                fillRect(g, front)
                g.color = partner
                g.fill(Path2D.Double().apply { moveTo(108.0, 0.0); lineTo(108.0, 108.0); lineTo(0.0, 108.0); closePath() })
            }
            IconDesign.Corner -> {
                fillRect(g, DARK)
                g.color = front
                g.fill(Path2D.Double().apply {
                    moveTo(52.0, 0.0); lineTo(108.0, 0.0); lineTo(108.0, 56.0)
                    curveTo(76.0, 56.0, 52.0, 32.0, 52.0, 0.0); closePath()
                })
            }
            IconDesign.Ring -> {
                fillRect(g, DARK)
                g.color = front
                g.stroke = BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.draw(Ellipse2D.Double(19.0, 19.0, 70.0, 70.0))
            }
        }
    }

    private fun drawForeground(g: Graphics2D, design: IconDesign, front: AwtColor, partner: AwtColor) {
        val saved = g.transform
        val pivot = VIEWPORT / 2.0
        g.translate(pivot, pivot)
        val scale = ribbonScale(design).toDouble()
        g.scale(scale, scale)
        g.translate(-pivot, -pivot)
        try {
            when (design) {
                IconDesign.A, IconDesign.F, IconDesign.Stripes, IconDesign.Dots, IconDesign.Ring -> {
                    fillBoth(g, front); fillShape(g, badge, front)
                }
                IconDesign.C, IconDesign.Split, IconDesign.Pastel, IconDesign.Duotone -> {
                    fillBoth(g, DARK); fillShape(g, badge, DARK)
                }
                IconDesign.D -> {
                    val rot = AffineTransform.getRotateInstance(Math.toRadians(90.0), pivot, pivot)
                    val old = g.transform
                    g.transform(rot)
                    fillBoth(g, partner)
                    g.transform = old
                    fillBoth(g, front)
                }
                IconDesign.E -> {
                    g.color = front
                    g.stroke = BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    g.draw(ribbonTop)
                    g.draw(ribbonBot)
                    fillShape(g, badge, front)
                }
                IconDesign.H -> {
                    fillShape(g, ribbonTop, front)
                    fillShape(g, ribbonBot, partner)
                    fillShape(g, badge, front)
                }
                IconDesign.I -> {
                    val soft = blend(front, WHITE, 0.42)
                    fillBoth(g, soft); fillShape(g, badge, soft)
                }
                IconDesign.Horizon -> {
                    fillBoth(g, LIGHT); fillShape(g, badge, LIGHT)
                }
                IconDesign.Deep -> {
                    val bright = blend(front, WHITE, 0.28)
                    fillBoth(g, bright); fillShape(g, badge, bright)
                }
                IconDesign.Corner -> {
                    fillBoth(g, LIGHT); fillShape(g, badge, DARK)
                }
            }
        } finally {
            g.transform = saved
        }
    }

    private fun fillRect(g: Graphics2D, color: AwtColor) {
        g.color = color
        g.fillRect(0, 0, 108, 108)
    }

    private fun fillBoth(g: Graphics2D, color: AwtColor) {
        g.color = color
        g.fill(ribbonTop)
        g.fill(ribbonBot)
    }

    private fun fillShape(g: Graphics2D, shape: Path2D.Double, color: AwtColor) {
        g.color = color
        g.fill(shape)
    }
}

@Composable
internal fun AppIconPreview(
    design: IconDesign,
    colour: AccentPreset,
    sizePx: Int = 96,
    modifier: Modifier = Modifier,
) {
    val painter = remember(design, colour, sizePx) { AppIcon.painter(design, colour, sizePx) }
    Image(painter = painter, contentDescription = "${design.label} ${accentDisplayName(colour)} icon", modifier = modifier)
}
