package com.musicglass.personal

import android.content.Context
import androidx.annotation.MainThread
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerNotes
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.media3.cast.Cast
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.musicglass.sync.RemoteCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Feature 19: the speakers and TVs on this Wi-Fi, under the player's output pill. Choosing one starts a Cast session;
 * the playback service then moves playback there (CastSync).
 */

/** Cast works only with Google Play services; without them the pill opens the system's output switcher as before. */
internal suspend fun castAvailable(
    context: Context,
    playServicesAvailable: (Context) -> Boolean = {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(it) == ConnectionResult.SUCCESS
    },
    castReady: (Context) -> Boolean = ::castReadyOnMain,
): Boolean {
    if (!withContext(Dispatchers.IO) { playServicesAvailable(context) }) return false
    return withContext(Dispatchers.Main.immediate) { castReady(context) }
}

@MainThread
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
private fun castReadyOnMain(context: Context): Boolean {
    val cast = Cast.getSingletonInstance(context)
    if (cast.needsInitialization()) cast.initialize()
    return cast.castContextLoadFailure == null
}

/** The speaker playing now, or null when nothing is cast. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun castingTo(context: Context): String? =
    Cast.getSingletonInstance(context).takeUnless { it.needsInitialization() }?.currentCastSession?.takeIf { it.isConnected }?.castDevice?.friendlyName

/**
 * Calls [changed] when a Cast speaker is selected, changed or let go (3.4.4). Passive: no discovery is started.
 * Returns what stops it.
 */
internal fun watchCastSessions(context: Context, changed: () -> Unit): () -> Unit {
    val router = MediaRouter.getInstance(context)
    val callback = object : MediaRouter.Callback() {
        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = changed()
        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = changed()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = changed()
    }
    router.addCallback(castSelector, callback, 0)
    return { router.removeCallback(callback) }
}

private val castSelector = MediaRouteSelector.Builder()
    .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)).build()

/** The Cast devices found while the picker is open. Discovery runs only then: it costs the battery. */
@Composable
private fun castRoutes(): List<MediaRouter.RouteInfo> {
    val context = LocalContext.current
    var routes by remember { mutableStateOf(emptyList<MediaRouter.RouteInfo>()) }
    DisposableEffect(context) {
        val router = MediaRouter.getInstance(context)
        fun refresh() { routes = router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(castSelector) } }
        val callback = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        }
        router.addCallback(castSelector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        refresh()
        onDispose { router.removeCallback(callback) }
    }
    return routes
}

/**
 * Speakers and TVs: owner, 10 November 2026, a frosted pop-out from the output button like the player's ⋯ menu, not a
 * grey sheet. Discovery runs only while it is open (its rows are composed only then).
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
@Composable
internal fun CastPicker(expanded: Boolean, anchor: androidx.compose.ui.unit.IntRect?, casting: String?,
    onPhoneOutputs: () -> Unit, onDismiss: () -> Unit, canCast: Boolean = true, link: WifiSyncLink? = null,
    localPlaying: () -> Boolean = { false }, onNotice: (String) -> Unit = {},
    onProjectLyrics: () -> Unit = {}) {
    val context = LocalContext.current
    val title = string(if (link?.connected != null) R.string.audio_output else R.string.speakers_and_tvs)
    PlayerActionMenu(expanded, onDismiss, anchor, paneTitle = title) {
        val laptop = link?.connected
        if (laptop != null) {
            val now = link.handler.laptopPlaying
            val phoneIsPlaying = localPlaying()
            var selectedTab by remember(laptop.id, link.controllingLaptop) {
                mutableIntStateOf(if (link.controllingLaptop && now != null) 1 else 0)
            }
            val phoneLabel = string(R.string.this_phone)
            Text(string(R.string.wifi_sync_device_bridge), color = White.copy(alpha = .55f), style = RiffText.subtitle,
                modifier = Modifier.padding(horizontal = RiffMenu.edge, vertical = RiffSpace.tight))
            Column(
                Modifier.fillMaxWidth().padding(horizontal = RiffMenu.edge, vertical = RiffSpace.tight),
                verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
            ) {
                GlassSegmented(
                    labels = listOf(phoneLabel, laptop.name),
                    selected = selectedTab,
                    onSelect = { idx ->
                        selectedTab = idx
                        if (idx == 0) {
                            link.controlLaptop(false)
                        } else if (now != null) {
                            link.controlLaptop(true)
                        }
                    },
                    tag = "player_device_bridge",
                )
                val statusText = if (selectedTab == 0) {
                    if (phoneIsPlaying) string(R.string.wifi_sync_remote_playing_now) else string(R.string.phone_bluetooth_and_headphones)
                } else {
                    when {
                        now == null -> string(R.string.wifi_sync_linked)
                        !now.playing -> now.title.ifBlank { string(R.string.wifi_sync_linked) }
                        now.artist.isBlank() -> string(R.string.wifi_sync_output_playing_title, now.title)
                        else -> string(R.string.wifi_sync_output_playing_track, now.title, now.artist)
                    }
                }
                Text(statusText, color = White.copy(alpha = .65f), style = RiffText.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (selectedTab == 0 && (phoneIsPlaying || now == null)) {
                    SlideToMoveAudioBar(
                        label = string(R.string.wifi_sync_slide_to_move, laptop.name),
                        pull = false,
                        tag = "player_slide_to_move",
                        onTrigger = {
                            if (!link.handOff()) onNotice(string(R.string.wifi_sync_cannot_hand_off))
                            onDismiss()
                        },
                    )
                } else if (selectedTab == 1 && now != null) {
                    SlideToMoveAudioBar(
                        label = string(R.string.wifi_sync_slide_to_pull),
                        pull = true,
                        tag = "player_slide_to_pull",
                        onTrigger = {
                            link.remote(RemoteCommand.RequestHandoff)
                            onDismiss()
                        },
                    )
                } else if (now != null) {
                    SlideToMoveAudioBar(
                        label = string(R.string.wifi_sync_slide_to_pull),
                        pull = true,
                        tag = "player_slide_to_pull",
                        onTrigger = {
                            link.remote(RemoteCommand.RequestHandoff)
                            onDismiss()
                        },
                    )
                }
            }
            if (link.canProjectToLaptop()) {
                OutputRow(Icons.Rounded.SpeakerNotes, string(R.string.wifi_sync_project_lyrics), laptop.name, "player_project_lyrics") {
                    onDismiss()
                    onProjectLyrics()
                }
            }
            SongActionDivider()
        }
        OutputRow(Icons.Rounded.Smartphone, string(R.string.this_phone), string(R.string.phone_bluetooth_and_headphones), "cast_phone") {
            if (casting != null) Cast.getSingletonInstance(context).endCurrentSession(true)
            onDismiss()
            if (link?.controllingLaptop == true) link.controlLaptop(false) else onPhoneOutputs()
        }
        if (!canCast) return@PlayerActionMenu
        val routes = castRoutes()
        Text(string(R.string.speakers_and_tvs), color = White.copy(alpha = .55f), style = RiffMenu.text,
            modifier = Modifier.padding(horizontal = RiffMenu.edge, vertical = RiffSpace.item))
        routes.forEach { route ->
            val playing = route.isSelected && casting != null
            OutputRow(if (playing) Icons.Rounded.CastConnected else if (route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV) Icons.Rounded.Tv else Icons.Rounded.Speaker,
                route.name, if (playing) string(R.string.casting_to_x, route.name) else route.description.orEmpty(), "cast_route") {
                link?.controlLaptop(false)
                if (!playing) MediaRouter.getInstance(context).selectRoute(route)
                onDismiss()
            }
        }
        if (routes.isEmpty()) Text(string(R.string.looking_for_speakers), color = White.copy(alpha = .55f), style = RiffMenu.text,
            modifier = Modifier.padding(horizontal = RiffMenu.edge, vertical = RiffSpace.rowGap).testTag("cast_looking"))
        if (casting != null) OutputRow(Icons.Rounded.CastConnected, string(R.string.stop_casting), casting, "cast_stop") {
            Cast.getSingletonInstance(context).endCurrentSession(true); onDismiss()
        }
    }
}

/** A pop-out row as in the ⋯ menu, with the output's detail under its name. */
@Composable
private fun OutputRow(icon: ImageVector, title: String, detail: String, tag: String, selected: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RiffMenu.row).clickable(onClick = hapticClick(onClick))
        .padding(horizontal = RiffMenu.edge, vertical = RiffSpace.item).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffMenu.iconGap)) {
        Icon(icon, contentDescription = null, tint = if (selected) Pink else White, modifier = Modifier.size(RiffMenu.icon))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) Pink else White, style = RiffMenu.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, color = White.copy(alpha = .55f), style = RiffText.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private const val BRIDGE_TRIGGER_FRACTION = 0.72f

/** Tactile horizontal glass transfer slider for Option A Device Bridge on Android. */
@Composable
private fun SlideToMoveAudioBar(label: String, pull: Boolean, tag: String, onTrigger: () -> Unit) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val motion = LocalMotionPolicy.current
    val fraction = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    val latestTrigger by rememberUpdatedState(onTrigger)
    val trackHeight = RiffMenu.row
    val thumbWidth = RiffPlayer.circle
    val thumbHeight = RiffPlayer.circle
    val thumbInset = RiffSpace.tight
    val pill = RoundedCornerShape(RiffRadius.pill)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(trackHeight)
            .clip(pill)
            .background(White.copy(alpha = .09f))
            .testTag(tag)
            .semantics {
                this.contentDescription = label
                this.role = Role.Button
                this.onClick(label = label) { uiHaptic(HapticCue.Confirm); latestTrigger(); true }
            }
            .pointerInput(label) {
                val thumbPx = with(density) { (thumbWidth + thumbInset * 2).toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val travel = (size.width - thumbPx).coerceAtLeast(1f)
                    down.consume()
                    dragging = true
                    uiHaptic(HapticCue.Selection)
                    var f = ((down.position.x - thumbPx / 2f) / travel).coerceIn(0f, 1f)
                    scope.launch { fraction.snapTo(f) }
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        f = ((change.position.x - thumbPx / 2f) / travel).coerceIn(0f, 1f)
                        scope.launch { fraction.snapTo(f) }
                        change.consume()
                    }
                    dragging = false
                    if (f >= BRIDGE_TRIGGER_FRACTION) {
                        uiHaptic(HapticCue.Confirm)
                        latestTrigger()
                    } else {
                        scope.launch {
                            if (motion.reduced) fraction.snapTo(0f)
                            else fraction.animateTo(0f, GlassMotion.settle(motion))
                        }
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val progress = fraction.value.coerceIn(0f, 1f)
        val travelDp = (maxWidth - thumbWidth - thumbInset * 2).coerceAtLeast(Dp(0f))
        val ready = progress >= BRIDGE_TRIGGER_FRACTION
        Box(
            Modifier.fillMaxHeight()
                .width(thumbWidth + thumbInset * 2 + travelDp * progress)
                .clip(pill)
                .background(Pink.copy(alpha = if (ready) .82f else .28f)),
        )
        Box(
            Modifier.fillMaxSize().padding(start = thumbWidth + thumbInset * 2, end = RiffSpace.item),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = White.copy(alpha = (1f - progress).coerceIn(.35f, 1f)),
                style = RiffText.subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.offset(x = thumbInset + travelDp * progress)
                .size(thumbWidth, thumbHeight)
                .clip(pill)
                .background(if (ready || dragging) Pink else White.copy(alpha = .22f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (pull) Icons.Rounded.Smartphone else Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (ready || dragging) androidx.compose.ui.graphics.Color.Black else White,
                modifier = Modifier.size(RiffMenu.icon),
            )
        }
    }
}
