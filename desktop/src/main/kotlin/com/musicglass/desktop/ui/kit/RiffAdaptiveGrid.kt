package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

internal fun adaptiveGridColumns(width:Dp,minCell:Dp=RiffDesktop.providerTileWidth):Int =
    ((width+RiffSpace.block)/(minCell+RiffSpace.block)).toInt().coerceAtLeast(1)

/** Each lazy item owns at most one visible row, independent of the total collection size. */
internal fun <T> LazyListScope.riffGridRows(values:List<T>,columns:Int,key:(T)->String,content:@Composable (T)->Unit) {
    items((values.size+columns-1)/columns,key={row->key(values[row*columns])}) {row->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            repeat(columns){column->
                val value=values.getOrNull(row*columns+column)
                Box(Modifier.weight(1f)){if(value!=null)content(value)}
            }
        }
    }
}
@Composable internal fun <T> RiffAdaptiveGrid(values:List<T>,key:(T)->String,modifier:Modifier=Modifier,content:@Composable (T)->Unit) {
    BoxWithConstraints(modifier) {
        val columns=adaptiveGridColumns(maxWidth)
        RiffLazyColumn(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)){riffGridRows(values,columns,key,content)}
    }
}
