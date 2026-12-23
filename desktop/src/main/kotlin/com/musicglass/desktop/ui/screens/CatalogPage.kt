package com.musicglass.desktop

import androidx.compose.foundation.layout.*

/** Change 6: what an empty Podcasts or Radio page says, in the page's own words. */
internal data class CatalogEmpty(val noun:String,val button:String,val line:String="Try another category, or search for one.") {
    fun heading(category:String?)=if(category==null)"No $noun yet" else "No $noun in $category yet"
}
