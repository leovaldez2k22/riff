package com.musicglass.desktop
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified

private fun readFontBytes(resource: String): ByteArray =
    checkNotNull(Thread.currentThread().contextClassLoader?.getResourceAsStream(resource) ?: RiffTypographyMarker::class.java.classLoader.getResourceAsStream(resource)) {
        "Missing font resource: $resource"
    }.use { it.readBytes() }

private object RiffTypographyMarker

private val sfRegularBytes: ByteArray by lazy { readFontBytes("fonts/sf_pro_display_regular.otf") }
private val sfMediumBytes: ByteArray by lazy { readFontBytes("fonts/sf_pro_display_medium.otf") }
private val sfBoldBytes: ByteArray by lazy { readFontBytes("fonts/sf_pro_display_bold.otf") }

/** Warm SF Pro Display font bytes and Skia's DirectWrite FontMgr off the UI thread during launch. */
internal fun prewarmStartupFonts() {
    val files = listOf(sfRegularBytes, sfMediumBytes, sfBoldBytes)
    SfProDisplayFamily
    val mgr = org.jetbrains.skia.FontMgr.default
    for (bytes in files) {
        org.jetbrains.skia.Data.makeFromBytes(bytes).use { data ->
            mgr.makeFromData(data)?.close()
        }
    }
}

/**
 * Redesign v2 (T1.1): SF Pro Display everywhere, matching the locked mockups' `@font-face` mapping
 * (400 Regular, 500/600 Medium, 700/800 Bold; no synthesized bold). One lazy family shared by all readers.
 */
internal val SfProDisplayFamily: FontFamily by lazy {
    FontFamily(
        Font("sf_pro_display_regular.otf", sfRegularBytes, FontWeight.Light),
        Font("sf_pro_display_regular.otf", sfRegularBytes, FontWeight.Normal),
        Font("sf_pro_display_medium.otf", sfMediumBytes, FontWeight.Medium),
        Font("sf_pro_display_medium.otf", sfMediumBytes, FontWeight.SemiBold),
        Font("sf_pro_display_bold.otf", sfBoldBytes, FontWeight.Bold),
        Font("sf_pro_display_bold.otf", sfBoldBytes, FontWeight.ExtraBold),
        Font("sf_pro_display_bold.otf", sfBoldBytes, FontWeight.Black),
    )
}

/** Legacy family aliases kept pointing at [SfProDisplayFamily] so generated tokens and existing callers share one instance. */
internal val InterDisplayFamily: FontFamily get() = SfProDisplayFamily
internal val White = RiffColors.white
internal val InterFamily: FontFamily get() = SfProDisplayFamily
// Allowed RiffColors.pink: Rose preset constant alias retained for theme/test compatibility.
internal val Pink = RiffColors.pink
internal val Ink = RiffColors.ink
internal val Raised = RiffColors.raised
internal val Muted = RiffColors.muted

/**
 * Owner, 22 November 2026 (overnight): the phone's letter spacing. The phone sets every Material style with Inter's
 * published dynamic metrics, -0.0223 + 0.185 e^(-0.1745 size) em, so small text opens up and large text closes in; the
 * desktop had fixed values that ran tighter at every size (17 sp: -0.4 sp against the phone's -0.22). The amount is in em,
 * so it follows whatever size a style is given.
 */
internal fun riffTracking(sizeSp: Float) = (-.0223f + .185f * kotlin.math.exp(-.1745f * sizeSp)).em

/** A style with the phone's spacing for its size. Open, positive spacing (small capitals such as "ALEX") is kept as set. */
internal fun androidx.compose.ui.text.TextStyle.phoneTracked(): androidx.compose.ui.text.TextStyle {
    if (!fontSize.isSp) return this
    if (letterSpacing.isSpecified && letterSpacing.value > 0f) return this
    return copy(letterSpacing = riffTracking(fontSize.value))
}
