@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

internal enum class LibraryFieldKind {
    Album,
    Artist,
    Playlist,
    Podcast,
    Song,
    LikedAuto,
    DownloadedAuto,
}

internal data class LibraryFieldItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val kind: LibraryFieldKind,
    val artwork: SongItem? = null,
    val pinned: Boolean = false,
    val playing: Boolean = false,
    val tracks: List<SongItem> = emptyList(),
    val browseId: String? = null,
    val localId: String? = null,
    val accountScope: String? = null,
    val song: SongItem? = null,
)

/** Owner, 10 December 2026: an album or playlist without a picture shows one of the phone's 20 stand-in covers. */
internal fun LibraryFieldItem.collectionFallbackKey(): String? =
    if (kind == LibraryFieldKind.Album || kind == LibraryFieldKind.Playlist) browseId ?: localId ?: key else null

/**
 * Redesign v2 widened elliptical Drift field for Library (`05-library.html` `#field`, `.caption`, `.hint`):
 * - Every kind appears in its own shape (square Album/Song, circle Artist, stacked-tab Playlist, 24% squircle Podcast,
 *   plus Liked songs and Downloaded auto tiles placed beside center).
 * - On `All`, large covers carry the 46 dp kind badge chip (icon + label on the largest tiles); narrowed kind pills
 *   fill the field with that kind alone and hide kind badges.
 * - Drag, scroll wheel (Ctrl+wheel zoom), and arrow keys move the field; Enter plays the front item.
 */
@Composable
internal fun LibraryDriftField(
    items: List<LibraryFieldItem>,
    showBadges: Boolean,
    likedTile: LibraryFieldItem?,
    downloadedTile: LibraryFieldItem?,
    onOpen: (LibraryFieldItem) -> Unit,
    onPlay: (LibraryFieldItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val accent = LocalAccent.current

    // Place auto tiles (Liked songs, Downloaded) at the exact honeycomb slots beside center when present.
    val placedItems = remember(items, likedTile, downloadedTile) {
        if (items.isEmpty()) return@remember emptyList()
        val capped = items.take(RiffRedesignLibrary.fieldMaxTiles).toMutableList()
        val places = DriftLayout.places(maxOf(capped.size, 32))
        fun placeSpecial(offsetX: Float, special: LibraryFieldItem?) {
            if (special == null) return
            val slot = DriftLayout.nearest(places, Offset(offsetX, 0f))
            capped.removeAll { it.key == special.key }
            if (slot in 1 until capped.size) {
                capped[slot] = special
            } else if (capped.isNotEmpty()) {
                capped.add(special)
            }
        }
        placeSpecial(RiffRedesignLibrary.fieldLikedOffsetX, likedTile)
        placeSpecial(RiffRedesignLibrary.fieldDownloadedOffsetX, downloadedTile)
        capped
    }

    val state = rememberDriftState(placedItems.firstOrNull()?.key to showBadges)
    SideEffect { state.set(placedItems.size, motion) }

    var size by remember { mutableStateOf(IntSize.Zero) }
    // A page built out of sight has had its entrance by the time it is seen. Grown from the start, its covers are at their
    // size when the page is drawn ahead ([PageWarmUp]); otherwise its first visit draws them for the first time.
    val builtHidden = LocalPageHidden.current
    val grown = remember(state) { Animatable(if (motion.reduced || builtHidden) 1f else 0f) }
    LaunchedEffect(state) {
        val spec: androidx.compose.animation.core.FiniteAnimationSpec<Float> =
            if (motion.reduced) snap() else tween((GlassMotion.artworkMs * motion.scale).toInt().coerceAtLeast(1), easing = GlassMotion.calmEasing) // motion: drift entrance
        grown.animateTo(1f, spec)
    }

    val front = placedItems.getOrNull(state.middle)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .testTag("drift_field")
            .semantics {
                contentDescription = front?.let { "${it.title}. ${it.subtitle}" }.orEmpty()
                role = Role.Button
                stateDescription = if (placedItems.isEmpty()) "Empty" else "${state.middle + 1} of ${placedItems.size}"
                onClick(label = "Play") { front?.let(onPlay); true }
                customActions = listOf(
                    CustomAccessibilityAction("Next item") {
                        state.go((state.middle + 1).coerceAtMost(placedItems.lastIndex.coerceAtLeast(0)))
                        true
                    },
                    CustomAccessibilityAction("Previous item") {
                        state.go((state.middle - 1).coerceAtLeast(0))
                        true
                    },
                )
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false else when (DriftLayout.keyAction(event.key)) {
                    DriftLayout.KeyAction.Left -> { state.step(-1, 0); true }
                    DriftLayout.KeyAction.Right -> { state.step(1, 0); true }
                    DriftLayout.KeyAction.Down -> { state.step(0, 1); true }
                    DriftLayout.KeyAction.Up -> { state.step(0, -1); true }
                    DriftLayout.KeyAction.Open -> { front?.let(onPlay); true }
                    DriftLayout.KeyAction.Escape -> { state.resetZoom(); true }
                    DriftLayout.KeyAction.None -> false
                }
            }
            .focusable()
            .pointerInput(state, density) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val asked = state.asked
                    val moving = state.hold()
                    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    val first = awaitTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        state.drag(over / (density.density * RiffDrift.drag))
                    }
                    if (first != null) {
                        drag(first.id) { change ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            state.drag(change.positionChange() / (density.density * RiffDrift.drag))
                            change.consume()
                        }
                        val v = tracker.calculateVelocity()
                        state.release(Offset(-v.x, -v.y) / (density.density * RiffDrift.drag))
                    } else if (moving && state.asked == asked) {
                        state.release(Offset.Zero)
                    } else if (state.asked == asked) {
                        state.rest()
                    }
                }
            }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                val delta = change.scrollDelta
                if (delta.x != 0f || delta.y != 0f) {
                    state.wheel(delta, event.keyboardModifiers.isCtrlPressed)
                    event.changes.forEach { it.consume() }
                }
            },
    ) {
        val widthDp = with(density) { size.width.toDp().value }
        val heightDp = with(density) { size.height.toDp().value }
        val reachX = minOf(RiffRedesignLibrary.fieldReachX, (widthDp * RiffRedesignLibrary.fieldWidthReachFraction).coerceAtLeast(RiffRedesignLibrary.fieldMinReachY))
        val reachY = minOf(RiffRedesignLibrary.fieldReachY, ((heightDp - RiffRedesignLibrary.fieldHeaderReservedDp).coerceAtLeast(RiffRedesignLibrary.fieldMinReachY) * RiffRedesignLibrary.fieldHeightReachFraction))
        val compactScale = if (heightDp < RiffRedesignLibrary.fieldCompactHeightThreshold) {
            (heightDp / 1080f).coerceIn(RiffRedesignLibrary.fieldCompactScaleMin, 1f)
        } else 1f
        val effectiveScale = RiffRedesignLibrary.fieldScaleFactor * compactScale
        val centerY = when {
            heightDp >= 1000f -> RiffRedesignLibrary.fieldCenterY
            heightDp < RiffRedesignLibrary.fieldCompactHeightThreshold -> {
                val topBand = 230f
                val bottomLimit = (heightDp - RiffRedesignLibrary.captionBottom.value - RiffRedesignLibrary.captionHeight.value).coerceAtLeast(topBand + 80f)
                ((topBand + bottomLimit) / 2f).dp
            }
            else -> (heightDp * RiffRedesignLibrary.fieldCenterYFraction).dp
        }
        val centerYPx = with(density) { centerY.toPx() }
        val middle = state.middle

        val shown = remember(state.places, middle, size, state.zoom, reachX, reachY, effectiveScale) {
            if (size.width <= 0 || size.height <= 0) emptyList()
            else {
                val here = state.places.getOrNull(middle) ?: Offset.Zero
                DriftLayout.visible(
                    places = state.places,
                    middle = here,
                    width = widthDp,
                    height = heightDp,
                    spare = RiffDrift.spare.value,
                    zoom = state.zoom,
                    reachX = reachX,
                    reachY = reachY,
                    scaleFactor = effectiveScale,
                    minSide = RiffRedesignLibrary.fieldMinSide,
                )
            }
        }

        // Lag audit (11 December 2026): every tile is laid out once at the field's full side, and its place, size and
        // fade are set where it is drawn (as DriftField does). Reading the pan and the entrance in composition rebuilt,
        // re-measured and re-shadowed every visible tile on each frame, and changed each cover's requested size as it
        // grew, so its load was cancelled and restarted. The size, badge and stacking order a tile has at rest are
        // worked out from its place, which changes only when the middle tile does.
        val centerX = size.width / 2f
        val here = state.places.getOrNull(middle) ?: Offset.Zero
        val sidePx = with(density) { DriftLayout.SIDE.dp.toPx() }
        shown.forEach { index ->
            val item = placedItems.getOrNull(index) ?: return@forEach
            val place = state.places.getOrNull(index) ?: return@forEach
            val rest = DriftLayout.spot(place.x - here.x, place.y - here.y, 1f, reachX, reachY, effectiveScale, RiffRedesignLibrary.fieldMinSide)
            val restSideDp = rest?.let { DriftLayout.SIDE * it.scale * state.zoom } ?: RiffRedesignLibrary.fieldMinSide
            val tileRequestPx = artworkRequestPixels(with(density) { restSideDp.dp.toPx() })
            val isFront = index == middle
            key(item.key) {
                val scaleNow = remember(place) {
                    {
                        val to = place - state.at
                        DriftLayout.spot(to.x, to.y, grown.value, reachX, reachY, effectiveScale, RiffRedesignLibrary.fieldMinSide)
                    }
                }
                LibraryFieldTile(
                    item = item,
                    roomForBadge = restSideDp > RiffRedesignLibrary.badgeMinTileSide,
                    roomForWord = restSideDp > RiffRedesignLibrary.badgeLabelMinTileSide,
                    requestPx = tileRequestPx,
                    isFront = isFront,
                    showBadge = showBadges,
                    // Read where the tile is placed: a new middle cover restacks the others without rebuilding them (24 December 2026).
                    zOrder = {
                        val from = state.places.getOrNull(state.middle) ?: Offset.Zero
                        if (index == state.middle) (RiffRedesignLibrary.fieldMaxTiles + 200).toFloat()
                        else (DriftLayout.spot(place.x - from.x, place.y - from.y, 1f, reachX, reachY, effectiveScale, RiffRedesignLibrary.fieldMinSide)?.scale ?: 0f) * 100f
                    },
                    tileScale = {
                        val spot = scaleNow()
                        if (spot == null) 0f else (spot.scale * state.zoom).coerceAtLeast(RiffRedesignLibrary.fieldMinSide / DriftLayout.SIDE)
                    },
                    layer = {
                        val spot = scaleNow()
                        if (spot == null) { scaleX = 0f; scaleY = 0f; return@LibraryFieldTile } // gone past the rim until the next rest
                        val scale = (spot.scale * state.zoom).coerceAtLeast(RiffRedesignLibrary.fieldMinSide / DriftLayout.SIDE)
                        translationX = centerX + (spot.x * state.zoom).dp.toPx() - sidePx / 2f
                        translationY = centerYPx + (spot.y * state.zoom).dp.toPx() - sidePx / 2f
                        scaleX = scale; scaleY = scale; alpha = spot.alpha
                    },
                    onClick = {
                        if (isFront) onOpen(item) else state.go(index)
                    },
                )
            }
        }

        // Glass caption bar at bottom-center (05-library.html .caption.glass: centered on full window at wide sizes).
        if (front != null) {
            val captionShape = RoundedCornerShape(RiffRedesignLibrary.captionCorner)
            val captionOffsetX = if (widthDp >= RiffRedesignLibrary.hintMinWidth.value) {
                RiffRedesignLibrary.captionWindowCenterOffset
            } else RiffDesktop.zero
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset(x = captionOffsetX)
                    .padding(bottom = RiffRedesignLibrary.captionBottom)
                    .zIndex(RiffRedesignLibrary.captionZIndex)
                    .height(RiffRedesignLibrary.captionHeight)
                    .riffGlass(
                        role = RiffGlassRole.Chrome,
                        shape = captionShape,
                    )
                    .border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignShell.glassRimAlpha),
                        captionShape,
                    )
                    .padding(
                        start = RiffRedesignLibrary.captionStartPad,
                        end = RiffRedesignLibrary.captionEndPad,
                    )
                    .testTag("library_field_caption"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.captionGap),
            ) {
                Column(Modifier.widthIn(max = RiffRedesignLibrary.captionMaxTextWidth)) {
                    RiffText(
                        text = front.title,
                        style = RiffRedesignLibrary.captionTitleStyle,
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                    )
                    if (front.subtitle.isNotBlank()) {
                        RiffText(
                            text = inRiffDots(front.subtitle),
                            style = RiffRedesignLibrary.captionSubStyle,
                            color = RiffColors.muted,
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    Modifier
                        .size(RiffRedesignLibrary.captionButtonSize)
                        .clip(CircleShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignLibrary.captionOpenBgAlpha))
                        .riffClickable(
                            focusShape = CircleShape,
                            role = Role.Button,
                            label = "Open ${front.title}",
                        ) { onOpen(front) }
                        .testTag("library_caption_open"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        icon = RiffIcons.ChevronRight,
                        tint = RiffColors.white,
                        modifier = Modifier.size(RiffRedesignLibrary.captionOpenIcon),
                    )
                }
                Spacer(Modifier.width(RiffRedesignLibrary.captionPlayExtraStart))
                Box(
                    Modifier
                        .size(RiffRedesignLibrary.captionButtonSize)
                        .clip(CircleShape)
                        .background(accent)
                        .riffClickable(
                            focusShape = CircleShape,
                            role = Role.Button,
                            label = "Play ${front.title}",
                        ) { onPlay(front) }
                        .testTag("library_caption_play"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        icon = RiffIcons.Play,
                        tint = RiffColors.white,
                        modifier = Modifier.size(RiffRedesignLibrary.captionPlayIcon),
                    )
                }
            }
        }

        // Keyboard hint at bottom-right (hidden on narrow windows so it never collides with caption).
        if (widthDp >= RiffRedesignLibrary.hintMinWidth.value) {
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = RiffRedesignLibrary.hintEndFromContent,
                        bottom = RiffRedesignLibrary.hintBottom,
                    )
                    .zIndex(RiffRedesignLibrary.captionZIndex),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.hintGap),
            ) {
                RiffText(
                    text = "Drag, scroll or",
                    style = RiffRedesignLibrary.hintStyle,
                    color = RiffColors.muted.copy(alpha = RiffRedesignLibrary.hintAlpha),
                    tracked = false,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.hintKbdGap)) {
                    HintKbd("\u2190")
                    HintKbd("\u2192")
                    HintKbd("\u2191")
                    HintKbd("\u2193")
                }
                RiffText(
                    text = "to wander \u00b7",
                    style = RiffRedesignLibrary.hintStyle,
                    color = RiffColors.muted.copy(alpha = RiffRedesignLibrary.hintAlpha),
                    tracked = false,
                )
                HintKbd("Enter")
                RiffText(
                    text = "plays",
                    style = RiffRedesignLibrary.hintStyle,
                    color = RiffColors.muted.copy(alpha = RiffRedesignLibrary.hintAlpha),
                    tracked = false,
                )
            }
        }
    }
}

@Composable
private fun HintKbd(label: String) {
    val shape = RoundedCornerShape(RiffRedesignLibrary.hintKbdCorner)
    Box(
        Modifier
            .clip(shape)
            .background(RiffColors.white.copy(alpha = RiffRedesignLibrary.hintKbdBgAlpha))
            .padding(
                horizontal = RiffRedesignLibrary.hintKbdPadX,
                vertical = RiffRedesignLibrary.hintKbdPadY,
            ),
        contentAlignment = Alignment.Center,
    ) {
        RiffText(
            text = label,
            style = RiffRedesignLibrary.hintKbdStyle,
            color = RiffColors.white,
            tracked = false,
        )
    }
}

@Composable
private fun BoxScope.LibraryFieldTile(
    item: LibraryFieldItem,
    roomForBadge: Boolean,
    roomForWord: Boolean,
    requestPx: Int,
    isFront: Boolean,
    showBadge: Boolean,
    zOrder: () -> Float,
    tileScale: () -> Float,
    layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit,
    onClick: () -> Unit,
) {
    // Laid out at the field's full side and scaled where drawn ([layer]); sizes inside are in that full-side frame.
    val sideDp = DriftLayout.SIDE
    val shape: Shape = when (item.kind) {
        LibraryFieldKind.Artist -> CircleShape
        LibraryFieldKind.Podcast -> RoundedCornerShape(percent = RiffRedesignLibrary.podcastCornerPercent)
        else -> RoundedCornerShape(RiffRedesignLibrary.tileCorner)
    }
    val badgeShape = RoundedCornerShape(RiffRedesignLibrary.badgeCorner)
    val badgeSpec: Pair<ImageVector, String>? = if (showBadge && roomForBadge) {
        when (item.kind) {
            LibraryFieldKind.Song -> RiffIcons.MusicNote to "Song"
            LibraryFieldKind.Playlist -> RiffIcons.LibraryList to "Playlist"
            LibraryFieldKind.Podcast -> RiffIcons.Podcasts to "Podcast"
            else -> null
        }
    } else null

    Box(
        Modifier
            .layout { measurable, constraints ->
                val placed = measurable.measure(constraints)
                layout(placed.width, placed.height) { placed.place(0, 0, zOrder()) }
            }
            .align(Alignment.TopStart)
            .requiredSize(sideDp.dp)
            .graphicsLayer { layer() }
            // Stacked tabs behind playlist tiles (05-library.html #field .fc.playlist::before/::after).
            .then(
                if (item.kind == LibraryFieldKind.Playlist) {
                    Modifier.drawBehind {
                        val cr = CornerRadius(RiffRedesignLibrary.playlistTabCorner.toPx())
                        val w1 = size.width * (1f - RiffRedesignLibrary.playlistTab1Inset * 2f)
                        val h1 = size.height * RiffRedesignLibrary.playlistTab1Height
                        drawRoundRect(
                            color = RiffColors.white.copy(alpha = RiffRedesignLibrary.playlistTab1Alpha),
                            topLeft = Offset(size.width * RiffRedesignLibrary.playlistTab1Inset, -size.height * RiffRedesignLibrary.playlistTab1Top),
                            size = Size(w1, h1),
                            cornerRadius = cr,
                        )
                        val w2 = size.width * (1f - RiffRedesignLibrary.playlistTab2Inset * 2f)
                        drawRoundRect(
                            color = RiffColors.white.copy(alpha = RiffRedesignLibrary.playlistTab2Alpha),
                            topLeft = Offset(size.width * RiffRedesignLibrary.playlistTab2Inset, -size.height * RiffRedesignLibrary.playlistTab2Top),
                            size = Size(w2, h1),
                            cornerRadius = cr,
                        )
                    }
                } else Modifier,
            )
            // Only apply an elevated GPU shadow layer to the hero front tile; peripheral honeycomb tiles use a crisp
            // hairline rim instead of allocating 25–60 separate elevated Skia shadow layers on every frame.
            .then(
                if (isFront) Modifier.shadow(elevation = RiffRedesignLibrary.frontShadow, shape = shape)
                else Modifier,
            )
            .clip(shape)
            .border(
                width = if (isFront) RiffRedesignLibrary.frontBorderWidth else RiffRedesignShell.hairline,
                color = if (isFront) RiffColors.white.copy(alpha = RiffRedesignLibrary.frontBorderAlpha) else Color.Black.copy(alpha = RiffRedesignLibrary.backBorderAlpha),
                shape = shape,
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = item.title, onClick = onClick)
            .semantics { contentDescription = item.title }
            .testTag(
                if (isFront) "library_field_front"
                else "library_field_tile:${item.key}",
            ),
    ) {
        when (item.kind) {
            LibraryFieldKind.LikedAuto -> Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(RiffRedesignLibrary.likedGradStart, RiffRedesignLibrary.likedGradEnd),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    icon = RiffIcons.likeFilled,
                    tint = RiffColors.white,
                    modifier = Modifier.size((sideDp * RiffRedesignLibrary.autoIconFraction).dp),
                )
            }
            LibraryFieldKind.DownloadedAuto -> Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(RiffRedesignLibrary.downloadedGradStart, RiffRedesignLibrary.downloadedGradEnd),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    icon = RiffIcons.Download,
                    tint = RiffColors.white,
                    modifier = Modifier.size((sideDp * RiffRedesignLibrary.autoIconFraction).dp),
                )
            }
            else -> {
                Box(Modifier.fillMaxSize().background(RiffPageColour.slot))
                (item.artwork ?: EmptyDesktopTrack.takeIf { item.collectionFallbackKey() != null })?.let { art ->
                    Box(Modifier.fillMaxSize().trackArtwork(art, requestPixels = requestPx, fallbackKey = item.collectionFallbackKey()))
                }
            }
        }

        if (badgeSpec != null) {
            val (badgeIcon, badgeLabel) = badgeSpec
            val showWord = roomForWord
            val inset = (sideDp * RiffRedesignLibrary.badgeInsetFraction).dp
            // The badge keeps its own size however the tile is scaled.
            val badgeLayer = Modifier.graphicsLayer {
                val scale = tileScale().takeIf { it > 0f } ?: 1f
                scaleX = 1f / scale; scaleY = 1f / scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f)
            }
            if (showWord) {
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = inset, bottom = inset)
                        .then(badgeLayer)
                        .height(RiffRedesignLibrary.badgeHeight)
                        .clip(badgeShape)
                        .background(Color.Black.copy(alpha = RiffRedesignLibrary.badgeBgAlpha))
                        .padding(
                            start = RiffRedesignLibrary.badgeStartPad,
                            end = RiffRedesignLibrary.badgeEndPad,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.badgeGap),
                ) {
                    RiffIcon(badgeIcon, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.badgeIconSize))
                    RiffText(badgeLabel, style = RiffRedesignShell.pillLabelStyle, color = RiffColors.white, tracked = false)
                }
            } else {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = inset, bottom = inset)
                        .then(badgeLayer)
                        .size(RiffRedesignLibrary.badgeHeight)
                        .clip(badgeShape)
                        .background(Color.Black.copy(alpha = RiffRedesignLibrary.badgeBgAlpha)),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(badgeIcon, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.badgeIconSize))
                }
            }
        }
    }
}
