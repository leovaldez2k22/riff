package com.musicglass.desktop

import androidx.compose.runtime.*

/** Follow stays under the listener's control until a line tap, explicit resume or a new track. */
@Stable internal class LyricsFollowState {
    var following by mutableStateOf(true);private set
    fun onUserScroll(){following=false}
    fun onLineTap(){following=true}
    fun onResume(){following=true}
}
internal val LocalLyricsVisible=staticCompositionLocalOf{true}
internal val LocalUiRefreshRate=staticCompositionLocalOf{60f}
internal fun lyricDisplayLeadMs(refreshRate:Float):Long=(2000f/(refreshRate.takeIf{it.isFinite()}?:60f).coerceIn(30f,144f)).toLong()

/** The production source uses Compose's frame scheduler and the same monotonic clock as audio anchors. */
internal fun interface LyricsFrameSource { suspend fun nextFrameNanos():Long }
internal object ComposeLyricsFrameSource:LyricsFrameSource {
    override suspend fun nextFrameNanos():Long=withFrameNanos{System.nanoTime()}
}
