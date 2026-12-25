package com.musicglass.personal.watch

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable

/** A hashtag, by its words without the sign. */
@Composable internal fun WatchHashtagScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) = Unit

/** The Shorts made with one sound. */
@Composable internal fun WatchSoundScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) = Unit

/** Every place YouTube sorts its videos into. */
@Composable internal fun WatchExploreScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) = Unit

/** One of those places, by its browse id. */
@Composable internal fun WatchPlaceScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) = Unit

/** Films to rent or buy. */
@Composable internal fun WatchFilmsScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) = Unit
