package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/** The tile's shape: artists are round, everything else is the artwork's rounded square (vision 2.1). */
internal fun tileShapeFor(kind: CatalogKind) = if (kind == CatalogKind.Artist) "circle" else "rounded"

/**
 * Recovery R4.11 (vision 2.1, G18-G20, M41): a tile with its name INSIDE the artwork on the phone's black gradient, the
 * artist variant round, and on hover a 44 dp Pill play circle at the bottom right over artwork darkened by 12 % - no
 * lift, no zoom. The circle plays; the rest of the tile opens. [size] and [nameSize] let the speed dial draw the same
 * tile larger; [forcedHover] is the gallery's stand-in for a pointer.
 */
@Composable internal fun ProviderTile(card:ProviderHomeCard,pinned:Boolean,dispatch:HostCommandSink,compact:Boolean=false,owner:String=com.musicglass.data.Scopes.GUEST,forcedHover:Boolean=false,
    size: Dp = RiffDesktop.providerTileWidth, nameSize: TextUnit = RiffHome.shelfName, pick: Boolean = false) {
    val host=LocalDesktopHost.current
    // Android CardPeek: a song's "Not interested" lives in its song menu; an album or playlist keeps it here, when
    // YouTube Music gave the card its feedback token.
    val extra=listOfNotNull(MenuAction("pin",if(pinned)"Unpin from speed dial"else"Pin to speed dial",RiffIcons.Add){dispatch(DesktopCommand.PinHomeCard(card,!pinned))},
        card.notInterestedToken?.takeIf{card.videoId==null}?.let{token->MenuAction("not-interested","Not interested",RiffIcons.RemoveCircle){
            dispatch(DesktopCommand.AccountWrite(AccountWriteAction.NotInterested(NotInterestedEntry(card.key(),card.title,card.subtitle,card.artworkUrl,song=false),
                token,host?.snapshot?.accountToken)))}})
    RiffProviderCardContextMenu(card,extraActions=extra,owner=owner) {
        val density=androidx.compose.ui.platform.LocalDensity.current
        // Owner, 10 December 2026: a song shows its play count under its name.
        val line=withPlayCount(card.subtitle,rememberPlayCount(card))
        val action={if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song(owner)))else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it,accountScope=owner.takeIf{scope->scope.startsWith("account_")}))};Unit}
        // Owner, 21 November 2026 (Home markup, change 6): Quick picks as the phone's rows, artwork beside two lines.
        if(pick)Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffHome.pickArtCorner)).riffClickable(label=card.title,onClick=action)
            .semantics{contentDescription=card.title}.testTag("pick:${card.title}"),
            horizontalArrangement=Arrangement.spacedBy(RiffHome.pickTextGap),verticalAlignment=Alignment.CenterVertically) {
            val pickPixels=remember(density.density){artworkRequestPixels(with(density){RiffHome.pickArt.toPx()})}
            Box(Modifier.size(RiffHome.pickArt).clip(RoundedCornerShape(RiffHome.pickArtCorner))
                .background(RiffColors.white.copy(alpha=RiffHome.placeholder)).trackArtwork(card.song(owner),pickPixels,card.collectionFallbackKey()))
            Column(Modifier.weight(1f)){
                RiffText(card.title)
                RiffText(line,style=RiffText.subtitle,color=RiffColors.muted)
            }
        }
        else if(compact)Row(Modifier.fillMaxWidth().riffGlass(RiffGlassRole.Card, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).riffClickable(label=card.title,onClick=action).padding(RiffSpace.item),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
            val listPixels=remember(density.density){artworkRequestPixels(with(density){RiffSpace.listArtwork.toPx()})}
            Box(Modifier.size(RiffSpace.listArtwork).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(card.song(owner),listPixels,card.collectionFallbackKey()))
            Column(Modifier.weight(1f)){RiffText(card.title);RiffText(line,style=RiffText.subtitle,color=RiffColors.muted)}
        }else {
            val tilePixels=remember(density.density,size){artworkRequestPixels(with(density){size.toPx()})}
            val interaction=remember{MutableInteractionSource()}
            val hovered by interaction.collectIsHoveredAsState()
            val shown=hovered||forcedHover
            val motion=LocalMotionPolicy.current
            val playAlpha by animateFloatAsState(if(shown&&card.videoId!=null)1f else 0f,
                GlassMotion.timed(GlassMotion.selectionMs,motion),label="tile play alpha")
            val playScale by animateFloatAsState(if(shown&&card.videoId!=null)1f else .9f,
                GlassMotion.timed(GlassMotion.selectionMs,motion),label="tile play scale")
            val round=card.kind==CatalogKind.Artist
            val shape=if(round)CircleShape else RoundedCornerShape(RiffRadius.artwork)
            Column(Modifier.width(size).hoverable(interaction)
                .riffClickable(label=card.title,onClick=action)
                .semantics{contentDescription=card.title}
                .testTag("tile:${card.title}")) {
                // Lag audit Fix 5 (27 November 2026): only allocate the surface backdrop while the glass play circle is shown.
                val needsGlassPlay=(shown||playAlpha>0f)&&card.videoId!=null
                val surfaces=if(needsGlassPlay)rememberSurfaceBackdrops(1)else null
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
                    .semantics{contentDescription="artwork:${card.title}"}
                    .testTag(if(round) "tile_artwork_round:${card.title}" else "tile_artwork:${card.title}")) {
                    Box(Modifier.matchParentSize().then(if(surfaces!=null)Modifier.kyantBackdropSource(surfaces.parts[0])else Modifier)) {
                        Box(Modifier.matchParentSize().background(RiffColors.white.copy(alpha=RiffHome.placeholder)))
                        Box(Modifier.matchParentSize().trackArtwork(card.song(owner),tilePixels,card.collectionFallbackKey()))
                        if(shown)Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=RiffHome.hoverDarken)))
                    }
                    // R4.13 (G25): a live station or video carries the phone's solid pink LIVE badge.
                    if(card.kind==CatalogKind.Live)RiffLiveBadge(card.title,Modifier.align(Alignment.TopStart).padding(RiffHome.liveGap))
                    if(playAlpha>0f&&surfaces!=null)Box(Modifier.align(Alignment.BottomEnd).padding(RiffSpace.item)
                        .size(RiffHome.hoverPlay).grafics(playAlpha,playScale)) {
                        RiffTooltip("Play ${card.title}") { CompositionLocalProvider(LocalSurfaceBackdrops provides surfaces) {
                            Box(Modifier.fillMaxSize().clip(CircleShape).riffGlass(RiffGlassRole.Pill,CircleShape)
                                .riffClickable(focusShape=CircleShape,role=Role.Button,label="Play ${card.title}",hover=HoverKind.None){dispatch(DesktopCommand.PlayTrack(card.song(owner)))}
                                .semantics{contentDescription="Play ${card.title}"},contentAlignment=Alignment.Center) {
                                RiffIcon(RiffIcons.Play,tint=RiffColors.ink,modifier=Modifier.size(RiffDesktop.largeArtworkRadius))
                            }
                        } }
                    }
                }
                Spacer(Modifier.height(RiffSpace.tight))
                RiffText(card.title, style=RiffText.rowTitle.copy(fontSize=nameSize,
                    fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold),
                    color=RiffColors.white, maxLines=1, overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign=if(round) androidx.compose.ui.text.style.TextAlign.Center else null,
                    modifier=if(round) Modifier.fillMaxWidth() else Modifier)
                RiffText(line, style=RiffText.subtitle.copy(fontSize=RiffHome.shelfArtist),
                    color=RiffColors.muted, maxLines=1, overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign=if(round) androidx.compose.ui.text.style.TextAlign.Center else null,
                    modifier=if(round) Modifier.fillMaxWidth() else Modifier)
            }
        }
    }
}

/** The play circle's fade and scale without touching the tile's geometry (M41: 0.9 -> 1, no lift). */
private fun Modifier.grafics(alpha: Float, scale: Float) = this.graphicsLayer {
    this.alpha = alpha; scaleX = scale; scaleY = scale
}

/** R4.13 (G25): a live station or video carries the phone's solid pink LIVE badge, on tiles and the On air card alike. */
@Composable internal fun RiffLiveBadge(title:String,modifier:Modifier=Modifier) {
    Box(modifier.clip(RoundedCornerShape(RiffHome.liveCorner)).background(LocalAccent.current)
        .padding(horizontal=RiffHome.livePadX,vertical=RiffHome.livePadY).testTag("live_badge:$title")) {
        RiffText("LIVE",style=RiffText.subtitle.copy(fontSize=RiffHome.liveSize,
            fontWeight=androidx.compose.ui.text.font.FontWeight.Bold),color=RiffColors.white)
    }
}
