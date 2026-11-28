package com.musicglass.desktop

/**
 * Owner, 13 Nov: while the seek bar is dragged, the line sung at the drag position, from the lyrics already loaded
 * for this song. Null between lines, for an instrumental gap, for untimed lyrics and for blank text.
 */
internal fun seekLyricLine(loaded:LyricsLoadState.Loaded?,atMs:Long):String? {
    val document=loaded?.document?:return null
    if(!document.timed)return null
    val line=document.lines.getOrNull(activeLyricLine(document.lines,atMs+loaded.offsetMs))?:return null
    if(line.gap)return null
    return line.text.takeIf{it.isNotBlank()}
}
