package com.musicglass.personal.watch

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group

/**
 * Watch's signs, drawn for Riff after the look of YouTube's app: 24 squares, lines two squares thick with round ends.
 * A filled one says that it is so already, or that its tab is open.
 */
internal object WatchSigns {
    private class Part(val path: String, val wide: Float, val cap: StrokeCap, val join: StrokeJoin)
    private fun line(path: String) = Part(path, 2f, StrokeCap.Round, StrokeJoin.Round)
    /** With pointed corners. */
    private fun sharp(path: String) = Part(path, 2f, StrokeCap.Round, StrokeJoin.Miter)
    /** With ends cut straight. */
    private fun flat(path: String) = Part(path, 2f, StrokeCap.Butt, StrokeJoin.Round)
    private fun thin(path: String) = Part(path, 1.5f, StrokeCap.Butt, StrokeJoin.Miter)
    private fun full(path: String) = Part(path, 0f, StrokeCap.Butt, StrokeJoin.Miter)
    private fun sign(name: String, vararg parts: Part, turned: Boolean = false): Lazy<ImageVector> = lazy { ImageVector.Builder("Watch.$name", WatchLook.signGrid, WatchLook.signGrid, 24f, 24f).apply {
        group(rotate = if (turned) 180f else 0f, pivotX = 12f, pivotY = 12f) { parts.forEach { part -> val nodes = addPathNodes(part.path); val ink = SolidColor(Color.Black)
            if (part.wide == 0f) addPath(nodes, PathFillType.EvenOdd, fill = ink) else addPath(nodes, stroke = ink, strokeLineWidth = part.wide, strokeLineCap = part.cap, strokeLineJoin = part.join) } } }.build() }
    private const val THUMB = "M10.2 2.1c2.4.2 4 1.8 3.7 3.9l-.7 2.9a.9.9 0 0 0 .9 1.1h4.1c1.6 0 2.8 1.1 2.8 2.6 0 .8-.3 1.4-.8 1.9.5 1.3.2 2.6-.9 3.4 0 1.9-1.1 3.1-2.9 3.1h-4.9c-2.1 0-3.6-1-5-1.6-.6-.3-1-.4-1.6-.4H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1h1.9c.7 0 1.1-.4 1.4-1.1z"
    private const val HEART = "M12 20.7C7 17.4 2 13.7 2 8.7A5.6 5.6 0 0 1 7.5 3c1.9 0 3.5.9 4.5 2.5C13 3.9 14.6 3 16.5 3A5.6 5.6 0 0 1 22 8.7c0 5-5 8.7-10 12z"
    private const val MARK = "M5 3h14a1 1 0 0 1 1 1v16.4a.7.7 0 0 1-1 .6l-7-4-7 4a.7.7 0 0 1-1-.6V4a1 1 0 0 1 1-1z"
    private const val SHORT = "M8.2 14.2 6 13.4A4 4 0 0 1 5.8 6.6L14 2.1A4 4 0 0 1 18 8.9L15.8 9.8 18 10.6A4 4 0 0 1 18.2 17.4L10 21.9A4 4 0 0 1 6 15.1z"
    private const val ALL = "M1 12a11 11 0 1 1 22 0 11 11 0 0 1-22 0z"
    private const val RING = "M2 12a10 10 0 1 1 20 0 10 10 0 0 1-20 0z"
    private const val LENS = "M3 11a8 8 0 1 1 16 0 8 8 0 0 1-16 0z"
    private const val CONE = "M12 3.2v17.6L4.7 16.6a5.2 5.2 0 0 1 0-9.2z"
    private const val CLOCK = "M12 7v5.1l3.3 1.9"
    private const val BOX = "M3 4h18a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z"
    val Like by sign("Like", line(THUMB))
    val Liked by sign("Liked", line(THUMB), full(THUMB))
    val Dislike by sign("Dislike", line(THUMB), turned = true)
    val Disliked by sign("Disliked", line(THUMB), full(THUMB), turned = true)
    val Heart by sign("Heart", line(HEART))
    val Hearted by sign("Hearted", line(HEART), full(HEART))
    /** A heart on a coin, for what was paid with a comment. */
    val Thanks by sign("Thanks", line(RING), full("M12 17.2c-3.4-2.2-5.2-4-5.2-6.1a2.7 2.7 0 0 1 5.2-1 2.7 2.7 0 0 1 5.2 1c0 2.1-1.8 3.9-5.2 6.1z"))
    val Note by sign("Note", line("M9 17.5a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM9 17.5V5l11-2v12.5M20 15.5a3 3 0 1 1-6 0 3 3 0 0 1 6 0z"))
    val Save by sign("Save", line(MARK))
    val Saved by sign("Saved", line(MARK), full(MARK))
    val Share by sign("Share", line("M11 3.7v4.7C5 8.6 2.3 12.6 2 20.1c2-3.2 4.6-4.7 9-4.7v4.9L21.4 12z"))
    val Load by sign("Load", sharp("M12 3v13.8M6 11l6 6 6-6"), line("M5 21h14"))
    val Arrow by sign("Arrow", sharp("M12 4v15M6 13.2l6 6 6-6"))
    val Talk by sign("Talk", line("M5 3h14a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3h-5.2L8 22.1V19H5a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3z"), line("M7 9h10M7 13h6"))
    val Seek by sign("Seek", line(LENS), line("M16.8 16.8 21 21"))
    val SeekTalk by sign("SeekTalk", line(LENS), line("M16.8 16.8 21 21"), full("M8.5 7h5a1.6 1.6 0 0 1 1.6 1.6v3.8a1.6 1.6 0 0 1-1.6 1.6h-2.2l-2.6 1.9V14h-.2a1.6 1.6 0 0 1-1.6-1.6V8.6A1.6 1.6 0 0 1 8.5 7z"))
    val SeekPerson by sign("SeekPerson", line(LENS), line("M16.8 16.8 21 21"), full("M9 8.3a2 2 0 1 1 4 0 2 2 0 0 1-4 0z"), full("M7.2 15.6a3.8 4.2 0 0 1 7.6 0z"))
    val Gear by sign("Gear", line("M10.66 2.49Q10.85 1.87 11.56 1.91L12.44 1.91Q13.15 1.87 13.34 2.49C13.48 5.06 17.28 7.25 19.56 6.09Q20.2 5.93 20.52 6.57L20.96 7.34Q21.35 7.93 20.9 8.4C18.75 9.81 18.75 14.19 20.9 15.6Q21.35 16.07 20.96 16.66L20.52 17.43Q20.2 18.07 19.56 17.91C17.28 16.75 13.48 18.94 13.34 21.51Q13.15 22.13 12.44 22.09L11.56 22.09Q10.85 22.13 10.66 21.51C10.52 18.94 6.72 16.75 4.44 17.91Q3.8 18.07 3.48 17.43L3.04 16.66Q2.65 16.07 3.1 15.6C5.25 14.19 5.25 9.81 3.1 8.4Q2.65 7.93 3.04 7.34L3.48 6.57Q3.8 5.93 4.44 6.09C6.72 7.25 10.52 5.06 10.66 2.49z"), line("M9 12a3 3 0 1 1 6 0 3 3 0 0 1-6 0z"))
    val Clear by sign("Clear", line("M4 8.5V4h4.5M15.5 4H20v4.5M20 15.5V20h-4.5M8.5 20H4v-4.5"))
    val Close by sign("Close", line("M6 6l12 12M18 6 6 18"))
    val Down by sign("Down", sharp("M6 9l6 6 6-6"))
    val Up by sign("Up", sharp("M6 15l6-6 6 6"))
    val Right by sign("Right", sharp("M9 6l6 6-6 6"))
    val Back by sign("Back", sharp("M20 12H4.4M11 5l-7 7 7 7"))
    val Tick by sign("Tick", sharp("M4 12.8l5 5L20 6.6"))
    val Verified by sign("Verified", full(RING + "M10.4 17.2 5.9 12.7l1.4-1.4 3.1 3.1 6.3-6.3 1.4 1.4z"))
    val Plus by sign("Plus", line("M12 4v16M4 12h16"))
    val Star by sign("Star", full("M12 2c.4 0 .7.2.8.6 1.2 4.6 4 7.4 8.6 8.6.8.2.8 1.4 0 1.6-4.6 1.2-7.4 4-8.6 8.6-.2.8-1.4.8-1.6 0-1.2-4.6-4-7.4-8.6-8.6-.8-.2-.8-1.4 0-1.6 4.6-1.2 7.4-4 8.6-8.6.1-.4.4-.6.8-.6z"))
    val Sliders by sign("Sliders", line("M3 7h3M12 7h9M3 17h9M18 17h3"), line("M6 7a3 3 0 1 1 6 0 3 3 0 0 1-6 0z"), line("M12 17a3 3 0 1 1 6 0 3 3 0 0 1-6 0z"))
    val Dots by sign("Dots", full("M4 12a2 2 0 1 1 4 0 2 2 0 0 1-4 0z"), full("M10 12a2 2 0 1 1 4 0 2 2 0 0 1-4 0z"), full("M16 12a2 2 0 1 1 4 0 2 2 0 0 1-4 0z"))
    val DotsUp by sign("DotsUp", full("M10 6a2 2 0 1 1 4 0 2 2 0 0 1-4 0z"), full("M10 12a2 2 0 1 1 4 0 2 2 0 0 1-4 0z"), full("M10 18a2 2 0 1 1 4 0 2 2 0 0 1-4 0z"))
    val Speed by sign("Speed", line("M14 2.2a10 10 0 0 1 0 19.6M10.3 2.2a10 10 0 0 0-3.9 1.5M3.9 6.2a10 10 0 0 0-1.7 3.7M2.2 14.1a10 10 0 0 0 1.7 3.7M6.4 20.3a10 10 0 0 0 3.9 1.5"), full("M9 7.3v9.4L16.8 12z"))
    val Words by sign("Words", line(BOX), line("M10.1 10A2.4 3 0 1 0 10.1 14M18.1 10A2.4 3 0 1 0 18.1 14"))
    val WordsOn by sign("WordsOn", full("M3 3h18a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM10.8 9.3A3.4 4 0 1 0 10.8 14.7 1 1 0 0 0 9.3 13.3 1.5 2 0 1 1 9.3 10.7 1 1 0 0 0 10.8 9.3zM18.8 9.3A3.4 4 0 1 0 18.8 14.7 1 1 0 0 0 17.3 13.3 1.5 2 0 1 1 17.3 10.7 1 1 0 0 0 18.8 9.3z"))
    val Voice by sign("Voice", line("M6 7.8a4 4 0 1 1 8 0 4 4 0 0 1-8 0z"), line("M3 22a7 7 0 0 1 14 0M16.8 3.8a7 7 0 0 1 0 8.2M20 1.8a11 11 0 0 1 0 12.2"))
    val Lock by sign("Lock", line("M5 10h14a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V11a1 1 0 0 1 1-1zM8 10V6a4 4 0 0 1 8 0v4"), full("M12 12.8a2 2 0 0 1 1 3.7V18a1 1 0 0 1-2 0v-1.5a2 2 0 0 1 1-3.7z"))
    val Ears by sign("Ears", line("M4 12a8 8 0 0 1 16 0v7a1 1 0 0 1-1 1h-2a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3M4 12v7a1 1 0 0 0 1 1h2a1 1 0 0 0 1-1v-4a1 1 0 0 0-1-1H4"))
    val Sound by sign("Sound", line(RING), line("M6 11v2M10 9v6M14 7v10M18 10.5v3"))
    val Moon by sign("Moon", line("M12.3 2A10 10 0 1 0 21 16.7 9 9 0 0 1 12.3 2zM16.6 3.1a10 10 0 0 1 3 2.4M21.4 8.6a10 10 0 0 1 .6 3.7"))
    val Loop by sign("Loop", sharp("M3 13V8a3 3 0 0 1 3-3h14.6M18 2l3 3-3 3M21 11v5a3 3 0 0 1-3 3H3.4M6 16l-3 3 3 3"), sharp("M10.4 9H12v6.2"))
    val Cast by sign("Cast", flat("M2 8.2V5a1 1 0 0 1 1-1h18a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-7M1 11a10 10 0 0 1 10 10M1 15a6 6 0 0 1 6 6"), full("M1 18a3 3 0 0 1 3 3H1z"))
    val QueueNext by sign("QueueNext", sharp("M3 18V6h3.4M16 6h5M9 12h12M9 18h12"), full("M6.2 2.4v7.2L12.8 6z"))
    val QueueLast by sign("QueueLast", sharp("M3 6v12h3.4M16 18h5M9 12h12M9 6h12"), full("M6.2 14.4v7.2l6.6-3.6z"))
    val Flag by sign("Flag", line("M5 22V3M5 4c4-2.5 8 2.5 14 0v10c-6 2.5-10-2.5-14 0"))
    val Bag by sign("Bag", line("M5 8h14l1 13H4zM8.5 11V7a3.5 3.5 0 0 1 7 0v4"))
    val List by sign("List", line("M4 6h16M4 12h16M4 18h9"), full("M16 14.9v7.2l6.3-3.6z"))
    val Lines by sign("Lines", line("M4 6h16M4 10h10M4 14h16M4 18h10"))
    val Clock by sign("Clock", line(RING), line(CLOCK))
    val Before by sign("Before", sharp("M2.4 14A10 10 0 1 0 3 7.6M2 3v5h5"), line(CLOCK))
    val Again by sign("Again", sharp("M2.4 14A10 10 0 1 0 3 7.6M2 3v5h5"))
    val Use by sign("Use", sharp("M6 16V6h10M6 6l12 12"))
    val Bin by sign("Bin", full("M3 5.1c0-1.2 1-2.1 2.2-2.1H9V2a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v1h3.8C20 3 21 3.9 21 5.1z"), flat("M5 7v12a3 3 0 0 0 3 3h8a3 3 0 0 0 3-3V7"), line("M10 9v8M14 9v8"))
    val Pencil by sign("Pencil", line("M3.3 20.7 5.5 14.5 16.6 3.4a2.9 2.9 0 0 1 4.1 4.1L9.6 18.6zM15 5.4l3.8 3.8"))
    val Copy by sign("Copy", line("M9 2h10a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V3a1 1 0 0 1 1-1z"), flat("M5 5h-.3A.8.8 0 0 0 4 5.8V21a1 1 0 0 0 1 1h11.2"))
    val Wide by sign("Wide", sharp("M10 4H4v6M4 4l6 6M14 20h6v-6M20 20l-6-6"))
    val Narrow by sign("Narrow", sharp("M4 10h6V4M10 10 4 4M20 14h-6v6M14 14l6 6"))
    val NotThis by sign("NotThis", line(RING), line("M3.6 7.2l16.8 9.6"))
    val NotTheirs by sign("NotTheirs", line(RING), line("M8.4 8.4l7.2 7.2M15.6 8.4l-7.2 7.2"))
    val Mic by sign("Mic", line("M12 2a4 4 0 0 1 4 4v5a4 4 0 0 1-8 0V6a4 4 0 0 1 4-4zM5 14.7a7.6 7.6 0 0 0 14 0M12 19v3"))
    val Bell by sign("Bell", line("M12 2a6 6 0 0 0-6 6v4.9L3.8 16.5A1 1 0 0 0 4.7 18h14.6a1 1 0 0 0 .9-1.5L18 12.9V8a6 6 0 0 0-6-6z"), flat("M9 18v1a3 3 0 0 0 6 0v-1"))
    val BellOff by sign("BellOff", line("M8.2 3.4A6 6 0 0 1 18 8v4.9l1.6 2.7M6 7.6v5.3l-2.2 3.6A1 1 0 0 0 4.7 18H16.4"), flat("M9 18v1a3 3 0 0 0 6 0v-1"), line("M3 2.6 21 21.4"))
    val BellRing by sign("BellRing", line("M12 3a5.2 5.2 0 0 0-5.2 5.2v4.5L4.9 16a.9.9 0 0 0 .8 1.4h12.6a.9.9 0 0 0 .8-1.4l-1.9-3.3V8.2A5.2 5.2 0 0 0 12 3z"), flat("M9.2 17.4v1.1a2.8 2.8 0 0 0 5.6 0v-1.1"), line("M4.6 2.2A8.6 8.6 0 0 0 2 7.6M19.4 2.2A8.6 8.6 0 0 1 22 7.6"))
    val Loud by sign("Loud", line(CONE), line("M16.2 7.6a6.5 6.5 0 0 1 0 8.8M19 5a11 11 0 0 1 0 14"))
    val Quiet by sign("Quiet", thin("M12.3 13.8v5.5l-4.7-4.5H4v-4.4h3.6l.9-.8M10.3 7l2-2v4.1M4 3.8l17 17M14.8 5a7.5 7.5 0 0 1 4.9 11M14.8 9.6a3.5 3.5 0 0 1 1.9 3.3"))
    val Home by sign("Home", line("M2 9l10-5.9L22 9"), line("M4 8.2V20a1 1 0 0 0 1 1h5v-6a1 1 0 0 1 1-1h2a1 1 0 0 1 1 1v6h5a1 1 0 0 0 1-1V8.2"))
    val HomeOn by sign("HomeOn", line("M2 9l10-5.9L22 9"), full("M12 3 3 8.4V20a2 2 0 0 0 2 2h5v-8h4v8h5a2 2 0 0 0 2-2V8.4z"))
    val Shorts by sign("Shorts", line(SHORT), full("M10 9v6l4.9-3z"))
    val ShortsOn by sign("ShortsOn", full(SHORT + "M10 9v6l4.9-3z"))
    val Subs by sign("Subs", full("M4 3a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2z"), sharp("M3 6h18a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z"), full("M10 10v7l6-3.5z"))
    val SubsOn by sign("SubsOn", full("M4 3a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2z"), full("M3 5h18a2 2 0 0 1 2 2v13a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zM10 10v7l6-3.5z"))
    val Play by sign("Play", full("M6 4.9a1 1 0 0 1 1.5-.9l12 7.1a1 1 0 0 1 0 1.8l-12 7.1a1 1 0 0 1-1.5-.9z"))
    val Pause by sign("Pause", full("M6 3h3.4a.8.8 0 0 1 .8.8v16.4a.8.8 0 0 1-.8.8H6a.8.8 0 0 1-.8-.8V3.8A.8.8 0 0 1 6 3zM14.6 3H18a.8.8 0 0 1 .8.8v16.4a.8.8 0 0 1-.8.8h-3.4a.8.8 0 0 1-.8-.8V3.8a.8.8 0 0 1 .8-.8z"))
    val Next by sign("Next", full("M4 6a1.2 1.2 0 0 1 1.8-1L17.3 12 5.8 19A1.2 1.2 0 0 1 4 18z"), line("M19.1 5.9v12.2"))
    val Previous by sign("Previous", full("M20 6a1.2 1.2 0 0 0-1.8-1L6.7 12l11.5 7a1.2 1.2 0 0 0 1.8-1z"), line("M4.9 5.9v12.2"))
    val Jump by sign("Jump", sharp("M3.6 5.4h10.2a8 8 0 0 1 0 16h-.8M6 2.6 3.2 5.4 6 8.2"))
    val Faster by sign("Faster", full("M3.5 6.3v11.4L12 12z"), full("M12.8 6.3v11.4L21.3 12z"))
    val Plays by sign("Plays", line("M7.5 5.2v13.6L18.4 12z"))
    // What only Riff has, in the same hand.
    val Info by sign("Info", line(RING), line("M12 11v6"), full("M10.7 7.6a1.3 1.3 0 1 1 2.6 0 1.3 1.3 0 0 1-2.6 0z"))
    val Swap by sign("Swap", sharp("M4 8h15.6M16 4l4 4-4 4M20 16H4.4M8 12l-4 4 4 4"))
    val Shuffle by sign("Shuffle", sharp("M3 6h3.5c4.5 0 6 12 10.5 12h3.6M18 15l3 3-3 3M3 18h3.5c1.6 0 2.7-1.5 3.7-3.4M13.6 9.4C14.5 7.5 15.5 6 17 6h3.6M18 3l3 3-3 3"))
    val People by sign("People", line("M5 8a4 4 0 1 1 8 0 4 4 0 0 1-8 0z"), line("M2 20.5a7 7 0 0 1 14 0M16 4.2a4 4 0 0 1 0 7.6M18.5 14.6a7 7 0 0 1 3.5 5.9"))
    val Person by sign("Person", line("M8 8a4 4 0 1 1 8 0 4 4 0 0 1-8 0z"), line("M4 21a8 8 0 0 1 16 0"))
    val PersonGone by sign("PersonGone", line("M6 8a4 4 0 1 1 8 0 4 4 0 0 1-8 0z"), line("M2 21a8 8 0 0 1 14.6-4.5"), line("M17.6 17.6l4 4M21.6 17.6l-4 4"))
    val Account by sign("Account", line(RING), line("M9 9.5a3 3 0 1 1 6 0 3 3 0 0 1-6 0z"), line("M5.7 19.2a7 7 0 0 1 12.6 0"))
    val AccountOn by sign("AccountOn", full(ALL + "M12 5a4 4 0 1 1 0 8 4 4 0 0 1 0-8zM5 19.7a7.6 7.6 0 0 1 14 0 10 10 0 0 1-14 0z"))
    val Sun by sign("Sun", line("M8 12a4 4 0 1 1 8 0 4 4 0 0 1-8 0z"), line("M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"))
    val Send by sign("Send", line("M4 4l17 8-17 8 2.5-8zM6.5 12H13"))
    val Open by sign("Open", sharp("M14 4h6v6M20 4l-9 9"), line("M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"))
    val Link by sign("Link", line("M9.5 14.5l5-5M10.5 7l1.8-1.8a4.6 4.6 0 0 1 6.5 6.5L17 13.5M13.5 17l-1.8 1.8a4.6 4.6 0 0 1-6.5-6.5L7 10.5"))
    val Pin by sign("Pin", line("M8.5 3h7l-1 7 3.5 3v2H6v-2l3.5-3zM12 15v6.5"))
    val Server by sign("Server", line("M4 4h16a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM4 13.5h16a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z"), line("M7 7.5h.01M7 17h.01"))
    /** Riff's own mark, cut to its edges. */
    val Riff: ImageVector by lazy { ImageVector.Builder("Watch.Riff", WatchLook.markWide, WatchLook.signGrid, 54f, 48f).apply { addGroup(translationX = -27f, translationY = -30f)
        addPath(addPathNodes("M27,49 C37,57 43,41 51,34 C61,25 71,30 78,41 C66,34 61,43 53,51 C43,61 34,60 27,49 Z M29,64 C41,73 47,59 55,52 C66,41 76,46 81,56 C68,49 64,63 56,70 C46,80 36,76 29,64 Z"), fill = SolidColor(Color.Black)); clearGroup() }.build() }
}

/** The sign Watch has for one that comes from what Listen and Watch share. */
internal fun ImageVector.asSign(): ImageVector = when (this) { Icons.Rounded.Download -> WatchSigns.Load; Icons.Rounded.Refresh -> WatchSigns.Again; Icons.Rounded.DeleteSweep -> WatchSigns.Bin; else -> this }
