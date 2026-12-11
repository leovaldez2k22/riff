package com.musicglass.desktop

import com.musicglass.data.PageState
import kotlin.test.Test
import kotlin.test.assertEquals

/** Owner, 11 December 2026: signed in, All is YouTube Music's library main page, in its order. */
class LibraryLandingTest {
    @Test fun theMainPageIsTakenAsItIs() {
        val owner = "account_" + "a".repeat(64)
        val cards = listOf(
            ProviderHomeCard("Liked music", "Auto playlist", null, browseId = "VLLM", kind = CatalogKind.Playlist),
            ProviderHomeCard("Taylor Swift", "Artist", null, browseId = "UCtaylor", kind = CatalogKind.Artist),
            ProviderHomeCard("Disco Elysium", "Album", null, browseId = "MPREdisco", kind = CatalogKind.Album),
            ProviderHomeCard("Favourites", "Playlist", null, browseId = "VLPLfav", kind = CatalogKind.Playlist),
            ProviderHomeCard("Favourites", "Playlist", null, browseId = "VLPLfav", kind = CatalogKind.Playlist),
        )
        val account = AccountLibraryView(owner, mapOf(AccountLibraryKind.Landing to PageState.Ready(cards)), connected = true)
        val liked = LibraryFieldItem("auto:liked", "Liked songs", "Auto playlist", LibraryFieldKind.LikedAuto)
        val items = libraryLandingItems(account, owner, liked)
        assertEquals(listOf("auto:liked", "art:UCtaylor", "alb:MPREdisco", "pl:VLPLfav"), items.map { it.key })
        assertEquals(listOf("art:UCtaylor", "alb:MPREdisco", "pl:VLPLfav"), libraryLandingItems(account, owner, null).map { it.key })
        assertEquals(emptyList(), libraryLandingItems(AccountLibraryView(owner), owner, liked))
    }
}
