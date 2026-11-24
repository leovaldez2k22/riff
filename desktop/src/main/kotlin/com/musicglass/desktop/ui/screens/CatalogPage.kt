package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import com.musicglass.data.PageState

/**
 * Recovery R4.13 (vision 2.3, 2.4): the one layout Podcasts and Radio share, as on the phone - a page title, its
 * subtitle, the liquid chips, and the provider's shelves built from Step 11's shared shelf and tiles. Changing a chip
 * cross-fades the shelves (M6); the header and the end link rise in with M35. LIVE badges come from the tile itself
 * (G25), so a live station anywhere reads the same.
 */
@Composable internal fun CatalogPage(title:String,subtitle:String,chips:List<String>,selected:Int,
    onChip:(Int)->Unit,feed:PageState<ProviderHomeSection>,dispatch:HostCommandSink,retry:DesktopCommand,
    endLink:String,onEndLink:()->Unit,modifier:Modifier=Modifier,owner:String="guest",
    empty:CatalogEmpty=CatalogEmpty("items","Search"),onAir:Boolean=false) {
    val motion=LocalMotionPolicy.current
    // DESK-UI-SCREENS-01: keyed on the retry command, not the feed state. An empty answer publishes Loading then Empty,
    // so a `feed` key re-dispatched the load every time it came back empty - an endless provider-request loop while the
    // Podcasts or Radio tab was open.
    LaunchedEffect(retry){if(feed==PageState.Empty)dispatch(retry)}
    // Owner, 21 November 2026 (Podcasts and Radio markup, change 1): the window's full width, as Home and Search use;
    // shelves run on to the edge and everything else keeps the page's right margin. The subtitle repeated the title.
    val pageEnd=RiffSpace.screenEdge+RiffHome.pageEnd
    val edge=Modifier.padding(end=pageEnd)
    RiffLazyColumn(modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,top=RiffSpace.screenEdge,bottom=RiffSpace.screenEdge),
        contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key="catalog-header") {
            Column(Modifier.fillMaxWidth().then(edge).riseIn(0),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                RiffText(title,style=RiffPage.title)
                // Change 2: Home's soft chips.
                RiffChipGroup(chips,selected,onSelect=onChip,soft=true)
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
                        PageState.Loading->CatalogSkeleton()
                        // Change 6: words that fit the page, lined up under the chips, and a way on to Search.
                        PageState.Empty->Box(edge){RiffEmptyState(RiffIcons.Search,
                            empty.heading(chips.getOrNull(selected)?.takeIf{selected>0}),empty.line,empty.button,onEndLink,
                            alignStart=true)}
                        PageState.NotFound->Box(edge){RiffFailedState(title,false,{dispatch(retry)},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})}
                        is PageState.Failed->Box(edge){RiffFailedPage(state,title,{dispatch(retry)},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})}
                        is PageState.Unsupported->Box(edge){RiffFailedState(title,false,{dispatch(retry)},{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))})}
                        is PageState.Ready->{
                            if(state.cached)RiffText("Showing cached results",color=RiffColors.muted,modifier=edge)
                            // Change 5: Radio opens on the first live station as a wide On air card.
                            val hero=if(onAir)state.items.firstNotNullOfOrNull{shelf->shelf.cards.firstOrNull{it.kind==CatalogKind.Live}} else null
                            if(hero!=null)Box(Modifier.fillMaxWidth().then(edge).riseIn(1)) {
                                SearchTopCard(hero,dispatch,line="On air · ${hero.subtitle}",tag="on_air")
                            }
                            state.items.forEachIndexed{index,shelf->
                                val cards=shelf.cards.filter{it.key()!=hero?.key()}
                                if(cards.isEmpty())return@forEachIndexed
                                val more=shelf.more?.let{more->{
                                    dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,
                                        accountScope=owner.takeIf{it.startsWith("account_")}))
                                }}
                                Box(Modifier.fillMaxWidth().riseIn(2+index)) {
                                    if(isEpisodeShelf(cards))CatalogEpisodeRows(shelf.title,cards,dispatch,owner,edge,more)
                                    // Change 3: 28 sp headings, Home's 200 dp tiles with 16 sp names, rails to the edge.
                                    else RiffShelf(shelf.title,height=RiffHome.tile,more=more,endPad=pageEnd,
                                        titleStyle=RiffSearch.sectionHeading){
                                        items(cards,key={it.key()}){card->
                                            ProviderTile(card,false,dispatch,owner=owner,size=RiffHome.tile,nameSize=RiffHome.tileName)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if(feed is PageState.Ready)Box(Modifier.fillMaxWidth().then(edge).riseIn(2)) {
                        RiffLink(endLink,onEndLink,Modifier.semantics{contentDescription=endLink})
                    }
                }
            }
        }
    }
}

/** Change 6: what an empty Podcasts or Radio page says, in the page's own words. */
internal data class CatalogEmpty(val noun:String,val button:String,val line:String="Try another category, or search for one.") {
    fun heading(category:String?)=if(category==null)"No $noun yet" else "No $noun in $category yet"
}

/** A shelf of episodes, which the provider sends as squares but are better read as a list. */
internal fun isEpisodeShelf(cards:List<ProviderHomeCard>)=cards.isNotEmpty()&&cards.count{it.kind==CatalogKind.Episode}*2>cards.size

/**
 * Change 4: episodes as rows in two columns - artwork, the episode's name, its show and length - as Home's Quick picks
 * shows songs, so episodes no longer look like albums.
 */
@Composable private fun CatalogEpisodeRows(title:String,cards:List<ProviderHomeCard>,dispatch:HostCommandSink,owner:String,
    edge:Modifier,more:(() -> Unit)?) {
    val shown=cards.take(RiffHome.PICK_ROWS*RiffSearch.SONG_COLUMNS)
    val perColumn=(shown.size+RiffSearch.SONG_COLUMNS-1)/RiffSearch.SONG_COLUMNS
    Column(Modifier.fillMaxWidth().then(edge),verticalArrangement=Arrangement.spacedBy(RiffHome.headerGap)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            RiffText(title,style=RiffSearch.sectionHeading,modifier=Modifier.weight(1f))
            more?.let{RiffMorePill(title,it)}
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSearch.songColumnGap)) {
            shown.chunked(perColumn.coerceAtLeast(1)).forEach{column->
                Column(Modifier.weight(1f).testTag("episode_column"),verticalArrangement=Arrangement.spacedBy(RiffHome.pickGap)) {
                    column.forEach{card->ProviderTile(card.copy(subtitle=searchSongLine(card.subtitle)),false,dispatch,owner=owner,pick=true)}
                }
            }
            repeat(RiffSearch.SONG_COLUMNS-shown.chunked(perColumn.coerceAtLeast(1)).size){Box(Modifier.weight(1f)){}}
        }
    }
}
