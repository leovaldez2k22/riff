package com.musicglass.desktop

/** R3.19: the dock's second line. Owner's phone rule (PlayerPresentation.miniPlayerStatus), without a notice state. */
internal data class DockStatus(val text:String,val failed:Boolean,val retry:Boolean)

/**
 * A failure replaces the artist line with its message and turns Play into Retry (an explicit Play already rebuilds a
 * failed worker). Buffering while playback is wanted reads "Loading…"; otherwise the artist is shown.
 */
internal fun dockStatus(failure:String?,buffering:Boolean,wantsPlayback:Boolean):DockStatus?=when {
    failure!=null->DockStatus(failure,failed=true,retry=true)
    buffering&&wantsPlayback->DockStatus("Loading…",failed=false,retry=false)
    else->null
}
