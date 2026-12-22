package com.musicglass.desktop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/**
 * Redesign v2 §10 `PlayingBars` (`01-home.html .bars`):
 * Three moving bars in [LocalAccent] over a 45% black cover scrim.
 * Under reduced motion, renders deterministic resting bar heights.
 */
@Composable
internal fun PlayingBars(
    modifier: Modifier = Modifier,
    scrim: Boolean = true,
) {
    val motion = LocalMotionPolicy.current
    val accent = LocalAccent.current
    // The bars dance only while the song is heard and the page can be seen: a paused song's bars used to redraw the
    // window for as long as its page was open.
    val audible = collectHostSlice(true) { it.playWhenReady && it.windowMode == WindowMode.Main && !it.playerOpen }
    val moving = audible && !motion.reduced && !LocalPageHidden.current
    val phase: State<Float>? = if (moving) {
        rememberInfiniteTransition(label = "playing bars").animateFloat(
            initialValue = RiffOpacity.transparent,
            targetValue = RiffOpacity.opaque,
            animationSpec = infiniteRepeatable(
                animation = tween(RiffRedesignShell.playingBarCycleMs, easing = LinearEasing), // motion: music-timed
                repeatMode = RepeatMode.Restart,
            ),
            label = "playing bars phase",
        )
    } else null
    // They settle to their resting heights from where they were, instead of jumping there.
    val life = animateFloatAsState(if (moving) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "playing bars settle")
    val lastPhase = remember { floatArrayOf(0f) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (scrim) {
                    Modifier.background(Color.Black.copy(alpha = RiffRedesignShell.playingBarsScrimAlpha))
                } else Modifier,
            )
            .testTag("redesign_playing_bars"),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val bars = RiffRedesignShell.playingBarRestFractions
        // Read while drawing, so a frame of the dance repaints the three bars and rebuilds nothing.
        Box(
            Modifier.padding(bottom = RiffRedesignShell.playingBarBottomPad)
                .size(
                    width = RiffRedesignShell.playingBarWidth * bars.size + RiffRedesignShell.playingBarGap * (bars.size - 1),
                    height = RiffRedesignShell.playingBarMaxHeight,
                )
                .drawBehind {
                    phase?.let { lastPhase[0] = it.value }
                    val width = RiffRedesignShell.playingBarWidth.toPx()
                    val step = width + RiffRedesignShell.playingBarGap.toPx()
                    val corner = CornerRadius(RiffRedesignShell.playingBarCorner.toPx())
                    bars.forEachIndexed { index, rest ->
                        val angle = ((lastPhase[0] + RiffRedesignShell.playingBarPhaseOffsets[index]) % RiffOpacity.opaque) * 2.0 * PI
                        val wave = ((sin(angle) + 1.0) * 0.5).toFloat()
                        val dancing = RiffRedesignShell.playingBarMinFraction +
                            (RiffOpacity.opaque - RiffRedesignShell.playingBarMinFraction) * wave
                        val height = size.height * (rest + (dancing - rest) * life.value)
                        drawRoundRect(accent, Offset(step * index, size.height - height), Size(width, height), corner)
                    }
                },
        )
    }
}

internal enum class SongRowVariant {
    /** 60 dp row, 48 dp cover (Home Quick picks, Search, See all). */
    Standard,
    /** 60 dp row, 40 dp track number column, no cover (Album). */
    AlbumTrack,
    /** 64 dp row, 48 dp cover, Album + Added + Time columns (Playlist, Downloads). */
    Playlist,
    /** 60 dp row, 44 dp cover (On this PC, History). */
    Compact,
}

/**
 * Redesign v2 §10 `SongRow` (`shell.css .song`, `06-album.html .tr`, `07-playlist.html .pr`, `14-this-pc.html .trow`):
 * Covers Standard (60 dp / 48 cover), AlbumTrack (60 dp + track number), Playlist (64 dp + columns), and Compact (60 dp / 44 cover).
 */
@Composable
internal fun SongRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: SongRowVariant = SongRowVariant.Standard,
    cover: (@Composable () -> Unit)? = null,
    trackNumber: Int? = null,
    albumColumn: String? = null,
    addedColumn: String? = null,
    duration: String? = null,
    playing: Boolean = false,
    onMenu: (() -> Unit)? = null,
    trailingExtra: (@Composable RowScope.() -> Unit)? = null,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val height = if (variant == SongRowVariant.Playlist) RiffRedesignShell.playlistRowHeight else RiffRedesignShell.songRowHeight
    val shape = RoundedCornerShape(RiffRedesignShell.songRowCorner)
    val rowBg = when {
        playing -> RiffColors.white.copy(alpha = RiffRedesignShell.songNowFillAlpha)
        hovered -> RiffColors.white.copy(alpha = RiffRedesignShell.songHoverFillAlpha)
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(if (onMenu != null) Modifier.opensMenu { onMenu() } else Modifier)
            .clip(shape)
            .background(rowBg)
            .hoverable(interaction)
            .riffClickable(focusShape = shape, role = Role.Button, label = "$title, $subtitle", onClick = onClick)
            .padding(horizontal = RiffRedesignShell.songRowPadX)
            .testTag("redesign_song_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.songRowGap),
    ) {
        if (variant == SongRowVariant.AlbumTrack && trackNumber != null) {
            Box(Modifier.width(RiffRedesignShell.songRowNumberWidth), contentAlignment = Alignment.Center) {
                if (playing) {
                    Box(Modifier.size(RiffRedesignShell.songRowNumberWidth)) {
                        PlayingBars(scrim = false)
                    }
                } else {
                    RiffText(
                        text = trackNumber.toString(),
                        style = RiffRedesignShell.trackNumberStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignShell.songSubtleTextAlpha),
                        tracked = false,
                    )
                }
            }
        } else if (cover != null) {
            val coverSize = if (variant == SongRowVariant.Compact) {
                RiffRedesignShell.songCoverCompactSize
            } else {
                RiffRedesignShell.songCoverSize
            }
            val coverCorner = if (variant == SongRowVariant.Compact) {
                RiffRedesignShell.songCoverCompactCorner
            } else {
                RiffRedesignShell.songCoverCorner
            }
            Box(
                Modifier
                    .size(coverSize)
                    .clip(RoundedCornerShape(coverCorner))
                    .background(RiffPageColour.slot),
            ) {
                cover()
                if (playing) PlayingBars(scrim = true)
            }
        }

        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = title,
                style = RiffRedesignShell.rowTitleStyle,
                color = if (playing) accent else RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            RiffText(
                text = subtitle,
                style = RiffRedesignShell.rowSubStyle,
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
            )
        }

        if (variant == SongRowVariant.Playlist) {
            if (albumColumn != null) {
                RiffText(
                    text = albumColumn,
                    style = RiffRedesignShell.rowSubStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.weight(RiffRedesignShell.playlistAlbumWeight),
                )
            }
            if (addedColumn != null) {
                RiffText(
                    text = addedColumn,
                    style = RiffRedesignShell.rowSubStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.weight(RiffRedesignShell.playlistAddedWeight),
                )
            }
        }

        trailingExtra?.invoke(this)

        if (duration != null) {
            RiffText(
                text = duration,
                style = RiffRedesignShell.rowSubStyle,
                color = RiffColors.muted,
                tracked = false,
                modifier = Modifier.padding(end = RiffRedesignShell.songRowPadX),
            )
        }

        if (onMenu != null) {
            Box(
                Modifier
                    .size(RiffRedesignShell.songRowMenuSize)
                    .clip(CircleShape)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More options for $title", onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    icon = RiffIcons.More,
                    tint = RiffColors.muted,
                    modifier = Modifier.size(RiffRedesignShell.songRowMenuIcon),
                )
            }
        }
    }
}

/**
 * Redesign v2 §10 `CoverCard` (`shell.css .card`):
 * Square (12 dp corner) or round (artist) cover, 12 dp gap to title (15 / 600), 2 dp gap to subtitle (13 / muted),
 * and a 46 dp white play button on hover.
 */
@Composable
internal fun CoverCard(
    title: String,
    subtitle: String,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    round: Boolean = false,
    onPlay: (() -> Unit)? = null,
    forcedHover: Boolean = false,
    cover: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val showPlay = (hovered || forcedHover) && onPlay != null
    val coverShape = if (round) CircleShape else RoundedCornerShape(RiffRedesignShell.coverCorner)
    Column(
        modifier = modifier
            .width(width)
            .hoverable(interaction)
            .riffClickable(focusShape = RoundedCornerShape(RiffRedesignShell.coverCorner), role = Role.Button, label = "$title, $subtitle", onClick = onClick)
            .testTag("redesign_cover_card"),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box(
            Modifier
                .size(width)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            cover()
            if (showPlay) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = RiffRedesignShell.coverHoverScrimAlpha)),
                )
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(RiffRedesignShell.coverHoverPlayInset)
                        .size(RiffRedesignShell.coverHoverPlaySize)
                        .clip(CircleShape)
                        .background(RiffColors.white)
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Play $title", onClick = { onPlay() }),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        icon = RiffIcons.Play,
                        tint = RiffColors.ink,
                        modifier = Modifier.size(RiffRedesignShell.coverHoverPlayIcon),
                    )
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignShell.coverTitleTop))
        RiffText(
            text = title,
            style = RiffRedesignShell.rowTitleStyle.copy(textAlign = if (round) TextAlign.Center else TextAlign.Start),
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth(),
        )
        if (subtitle.isNotEmpty()) {
            Spacer(Modifier.height(RiffRedesignShell.coverSubTop))
            RiffText(
                text = subtitle,
                style = RiffRedesignShell.rowSubStyle.copy(textAlign = if (round) TextAlign.Center else TextAlign.Start),
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Section 7 rule 3: how many fixed-size tiles fit across [availableWidth] with [gap]. */
internal fun shelfColumnCount(availableWidth: Dp, tileWidth: Dp, gap: Dp = RiffRedesignShell.shelfCoverGap): Int {
    val denom = (tileWidth + gap).value
    if (denom <= 0f) return 1
    return floor(((availableWidth + gap).value / denom).toDouble()).toInt().coerceAtLeast(1)
}

/**
 * Redesign v2 §10 `CoverShelf` (`shell.css .shelf`, `.covers`):
 * Horizontal shelf with [ShelfHeading] and `N across` calculation per §7 rule 3.
 */
@Composable
internal fun <T> CoverShelf(
    title: String,
    items: List<T>,
    tileWidth: Dp,
    modifier: Modifier = Modifier,
    seeAllLabel: String? = null,
    onSeeAll: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    gap: Dp = RiffRedesignShell.shelfCoverGap,
    itemContent: @Composable (T, Dp) -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth().testTag("redesign_cover_shelf")) {
        ShelfHeading(title = title, seeAllLabel = seeAllLabel, onSeeAll = onSeeAll, trailing = trailing)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = shelfColumnCount(maxWidth, tileWidth, gap)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                for (item in items.take(count)) {
                    itemContent(item, tileWidth)
                }
            }
        }
    }
}

/**
 * Redesign v2 §10 `CollectionPicture` (`06-album.html`, `07-playlist.html`, `13-downloads.html`):
 * Left split picture (1 cover, 2×2 mosaic, or 3×3 mosaic) fading smoothly into [pageColor] along its
 * right and bottom edges.
 */
@Composable
internal fun CollectionPicture(
    pageColor: Color,
    modifier: Modifier = Modifier,
    gridColumns: Int = 1,
    tiles: List<@Composable () -> Unit>,
) {
    Box(
        modifier = modifier
            .background(pageColor)
            .testTag("redesign_collection_picture"),
    ) {
        if (gridColumns <= 1) {
            Box(Modifier.fillMaxSize()) { tiles.firstOrNull()?.invoke() }
        } else {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.mosaicGap),
            ) {
                for (row in 0 until gridColumns) {
                    Row(
                        Modifier.weight(RiffRedesignShell.fullFraction).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.mosaicGap),
                    ) {
                        for (col in 0 until gridColumns) {
                            val idx = row * gridColumns + col
                            Box(
                                Modifier
                                    .weight(RiffRedesignShell.fullFraction)
                                    .fillMaxHeight()
                                    .background(RiffPageColour.slot),
                            ) {
                                tiles.getOrNull(idx)?.invoke()
                            }
                        }
                    }
                }
            }
        }
        // Right fade into pageColor
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.horizontalGradient(
                            RiffRedesignShell.collectionRightFadeStart to Color.Transparent,
                            RiffOpacity.opaque to pageColor,
                        ),
                    )
                },
        )
        // Bottom fade into pageColor
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            RiffRedesignShell.collectionBottomFadeStart to Color.Transparent,
                            RiffOpacity.opaque to pageColor,
                        ),
                    )
                },
        )
    }
}

/**
 * Redesign v2 §10 `CollectionHeader` (`06-album.html`, `07-playlist.html`, `13-downloads.html`):
 * Centred block over the picture's foot: optional badge, 56 px title, 26 px artist line, 16 px meta lines,
 * and Shuffle (56 dp round) + wide white Play pill (300 × 60 dp, text in [pageColor]) + trailing round button.
 */
@Composable
internal fun CollectionHeader(
    title: String,
    pageColor: Color,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    badge: (@Composable () -> Unit)? = null,
    artist: String? = null,
    onArtist: (() -> Unit)? = null,
    metaLines: List<String> = emptyList(),
    playLabel: String = "Play",
    trailingIcon: ImageVector = RiffIcons.Add,
    trailingLabel: String = "Save",
    onTrailing: (() -> Unit)? = null,
) {
    val playShape = RoundedCornerShape(RiffRedesignShell.collectionPlayCorner)
    Column(
        modifier = modifier.fillMaxWidth().testTag("redesign_collection_header"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.collectionHeaderGap),
    ) {
        badge?.invoke()
        RiffText(
            text = title,
            style = RiffRedesignShell.collectionTitleStyle.copy(textAlign = TextAlign.Center),
            color = RiffColors.white,
            tracked = false,
            isPageTitle = true,
            maxLines = 2,
            modifier = Modifier.pageTitleFocus(),
        )
        if (artist != null) {
            RiffText(
                text = artist,
                style = RiffRedesignShell.collectionArtistStyle.copy(textAlign = TextAlign.Center),
                color = RiffColors.white,
                tracked = false,
                modifier = if (onArtist != null) {
                    Modifier.riffClickable(role = Role.Button, label = artist, onClick = onArtist)
                } else Modifier,
            )
        }
        for (line in metaLines) {
            RiffText(
                text = line,
                style = RiffRedesignShell.collectionMetaStyle.copy(textAlign = TextAlign.Center),
                color = RiffPageColour.dim,
                tracked = false,
            )
        }
        Spacer(Modifier.height(RiffRedesignShell.collectionActionsTopGap - RiffRedesignShell.collectionHeaderGap))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.collectionActionsGap),
        ) {
            RoundIconButton(
                icon = RiffIcons.Shuffle,
                label = "Shuffle",
                onClick = onShuffle,
                size = RiffRedesignShell.collectionRoundSize,
                iconSize = RiffRedesignShell.collectionRoundGlyph,
                translucentFill = true,
            )
            Row(
                Modifier
                    .width(RiffRedesignShell.collectionPlayWidth)
                    .height(RiffRedesignShell.collectionPlayHeight)
                    .clip(playShape)
                    .background(RiffColors.white)
                    .riffClickable(focusShape = playShape, role = Role.Button, label = playLabel, onClick = onPlay)
                    .testTag("redesign_collection_play"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.collectionPlayIconGap, Alignment.CenterHorizontally),
            ) {
                RiffIcon(
                    icon = RiffIcons.Play,
                    tint = pageColor,
                    modifier = Modifier.size(RiffRedesignShell.collectionPlayIcon),
                )
                RiffText(
                    text = playLabel,
                    style = RiffRedesignShell.collectionPlayStyle,
                    color = pageColor,
                    tracked = false,
                )
            }
            if (onTrailing != null) {
                RoundIconButton(
                    icon = trailingIcon,
                    label = trailingLabel,
                    onClick = onTrailing,
                    size = RiffRedesignShell.collectionRoundSize,
                    iconSize = RiffRedesignShell.collectionRoundGlyph,
                    translucentFill = true,
                )
            }
        }
    }
}
