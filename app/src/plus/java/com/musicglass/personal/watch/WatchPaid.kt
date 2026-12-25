package com.musicglass.personal.watch

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable

/** A channel's membership. */
@Composable internal fun WatchJoinScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) = Unit

/** What a channel or a video sells. */
@Composable internal fun WatchShopScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) = Unit
