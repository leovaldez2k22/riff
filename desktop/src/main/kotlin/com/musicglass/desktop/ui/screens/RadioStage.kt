package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/**
 * Recovery R4.13 (vision 2.4): Radio on the shared [CatalogPage]. The chips are Featured, All, then RadioCatalog's
 * categories in its own order; choosing one loads that category, and its live stations carry the tile's LIVE badge.
 */
@Composable internal fun RadioStage(feed:com.musicglass.data.PageState<ProviderHomeSection>,category:String,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val chips = radioCategories
    val selected = chips.indexOf(category).coerceAtLeast(0)
    CatalogPage(title = "Radio", subtitle = "Live now on YouTube", chips = chips, selected = selected,
        onChip = { index -> dispatch(DesktopCommand.LoadPublicFeed(false, chips[index])) },
        feed = feed, dispatch = dispatch, retry = DesktopCommand.LoadPublicFeed(false, category),
        endLink = "Find more live stations",
        onEndLink = {
            dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
            dispatch(DesktopCommand.SubmitSearch("live music"))
        }, modifier = modifier, empty = CatalogEmpty("stations", "Search live music",
            "Try another category, or search for live music."), onAir = true)
}
