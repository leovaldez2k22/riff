package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** R4.16: the artist page on the photo-and-colour layout. */
@Composable internal fun ArtistDetailStage(state:CollectionScreenState,albums:List<AlbumItem>,source:CollectionPageSource?,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    if(CollectionStatus(state,dispatch))return
    ArtistPage(state,albums,dispatch,modifier)
}
