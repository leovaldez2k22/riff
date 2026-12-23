package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.Dp

internal fun adaptiveGridColumns(width:Dp,minCell:Dp=RiffDesktop.providerTileWidth):Int =
    ((width+RiffSpace.block)/(minCell+RiffSpace.block)).toInt().coerceAtLeast(1)
