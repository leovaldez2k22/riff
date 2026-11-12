package com.musicglass.personal

/** Playlists and albums are always read whole; other collections show their first page. */
internal fun collectionNeedsAll(id:String)=id.startsWith("VL") || id.startsWith("MPRE")
/** The first page, as browseCatalog (and the car) reads it. */
internal fun collectionPageKey(id:String)="collection:$id"
/** The whole list, read to its last page by completeCollection. A separate key, so the car's page one never stands in for it; cachedCollection reads this one for a playlist or album. */
internal fun collectionAllKey(id:String)="collection-all:$id"
