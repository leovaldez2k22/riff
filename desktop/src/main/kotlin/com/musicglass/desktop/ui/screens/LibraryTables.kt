package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*

/** One non-song Library row; songs use R3.7's paged table. */
internal data class LibraryRow(val key:String,val title:String,val type:String?=null,val by:String="",
    val artwork:SongItem?=null,val round:Boolean=false,val song:SongItem?=null,val values:Map<String,String> = emptyMap())
