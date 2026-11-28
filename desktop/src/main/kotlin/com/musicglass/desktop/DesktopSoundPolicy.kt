package com.musicglass.desktop

internal fun desktopBoostPercent(value:Int):Int=value.coerceIn(100,300)
internal fun desktopBoostGain(enabled:Boolean,percent:Int):Float=if(enabled)desktopBoostPercent(percent)/100f else 1f
