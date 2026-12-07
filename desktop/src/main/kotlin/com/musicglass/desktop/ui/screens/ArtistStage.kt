package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** R4.16: the artist page on the photo-and-colour layout. */
@Composable internal fun ArtistDetailStage(state:CollectionScreenState,albums:List<AlbumItem>,source:CollectionPageSource?,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val gallery = LocalArtistGalleryOverride.current
    if (gallery != null) {
        ArtistPage(gallery.state, albums, dispatch, modifier)
        return
    }
    // Owner, 21 November 2026: the artist page fades in from its loading state.
    RiffSwap(state,{it.kind to it.id to it.page::class},Modifier,"artist page"){shown->
        if(!CollectionStatus(shown,dispatch))ArtistPage(shown,albums,dispatch,modifier)
    }
}
