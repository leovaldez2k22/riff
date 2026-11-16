package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.musicglass.data.PageState

/**
 * Recovery R4.13 (vision 2.3, 2.4): the one layout Podcasts and Radio share, as on the phone - a page title, its
 * subtitle, the liquid chips, and the provider's shelves built from Step 11's shared shelf and tiles. Changing a chip
 * cross-fades the shelves (M6); the header and the end link rise in with M35. LIVE badges come from the tile itself
 * (G25), so a live station anywhere reads the same.
 */
@Composable internal fun CatalogPage(title:String,subtitle:String,chips:List<String>,selected:Int,
    onChip:(Int)->Unit,feed:PageState<ProviderHomeSection>,dispatch:HostCommandSink,retry:DesktopCommand,
    endLink:String,onEndLink:()->Unit,modifier:Modifier=Modifier,owner:String="guest") {
    val motion=LocalMotionPolicy.current
    LaunchedEffect(feed){if(feed==PageState.Empty)dispatch(retry)}
    RiffLazyColumn(modifier.fillMaxSize().padding(horizontal=RiffSpace.screenEdge,vertical=RiffSpace.screenEdge),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key="catalog-header") {
            Column(Modifier.fillMaxWidth().riseIn(0),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                RiffText(title,style=RiffPage.title)
                RiffText(subtitle,style=RiffText.body,color=RiffColors.muted,maxLines=3)
                RiffChipGroup(chips,selected,onSelect=onChip)
            }
        }
        item(key="catalog-body") {
            AnimatedContent(targetState=chips.getOrNull(selected),label="catalog chip",
                transitionSpec={
                    fadeIn(GlassMotion.timed(GlassMotion.selectionMs,motion)) togetherWith
                        fadeOut(GlassMotion.exit(GlassMotion.selectionMs,motion))
                }) { _ ->
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
                    when(val state=feed) {
                        PageState.Loading->RiffText("Loading...",color=RiffColors.muted)
                        PageState.Empty->RiffText("Nothing is available yet.",color=RiffColors.muted,maxLines=2)
                        PageState.NotFound->RiffText("This feed is unavailable.",color=RiffColors.muted,maxLines=2)
                        is PageState.Failed->Column(Modifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                            RiffText(state.message,color=RiffColors.muted,maxLines=3)
                            RiffButton("Retry",{dispatch(retry)})
                        }
                        is PageState.Unsupported->Column(Modifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                            RiffText(state.reason,color=RiffColors.muted,maxLines=3)
                            RiffButton("Retry",{dispatch(retry)})
                        }
                        is PageState.Ready->{
                            if(state.cached)RiffText("Showing cached results",color=RiffColors.muted)
                            state.items.forEachIndexed{index,shelf->
                                Box(Modifier.fillMaxWidth().riseIn(1+index)) {
                                    RiffShelf(shelf.title,height=RiffDesktop.providerTileWidth,trailing={
                                        shelf.more?.let{more->RiffLink("See all",{
                                            dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,
                                                accountScope=owner.takeIf{it.startsWith("account_")}))
                                        })}
                                    }){
                                        items(shelf.cards,key={it.key()}){card->
                                            ProviderTile(card,false,dispatch,owner=owner)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().riseIn(2)) {
                        RiffLink(endLink,onEndLink,Modifier.semantics{contentDescription=endLink})
                    }
                }
            }
        }
    }
}
