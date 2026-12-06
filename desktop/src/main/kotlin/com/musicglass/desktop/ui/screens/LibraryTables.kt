package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** One non-song Library row; songs use R3.7's paged table. */
internal data class LibraryRow(val key:String,val title:String,val type:String?=null,val by:String="",
    val artwork:SongItem?=null,val round:Boolean=false,val song:SongItem?=null,val values:Map<String,String> = emptyMap())

/** A column of the Library table. [cell] returns null for an empty cell; a column with no values anywhere is hidden. */
internal data class LibraryColumn(val title:String,val weight:Float,val cell:(LibraryRow)->String?,
    val sort:(LibraryRow)->Comparable<*>? = {null},val width:Dp?=null,val pill:Boolean=false)

/**
 * Recovery R4.14 (vision 2.5, G28, M44): one Library table for every non-song tab. The header sorts (second click
 * reverses), its arrow turns, and the rows move to their new places. An empty column is left out of both the header
 * and the rows. Rows are 56 dp; a song row shows play on its artwork on hover.
 *
 * UI-12 (0.50.0): one list, not a cross-fade between two lists on one scroll state; the rows animate to their new
 * order with [Modifier.animateItem], as the queue does.
 */
@Composable internal fun LibraryDataTable(rows:List<LibraryRow>,columns:List<LibraryColumn>,modifier:Modifier=Modifier,
    onOpen:(LibraryRow)->Unit,onPlay:(LibraryRow)->Unit={}) {
    val motion=LocalMotionPolicy.current
    // Hide a column when every row is empty for it; Title is always kept.
    val shown=remember(rows,columns){columns.filterIndexed{index,column->
        index==0||rows.any{!column.cell(it).isNullOrBlank()}
    }}
    val listState=androidx.compose.foundation.lazy.rememberLazyListState()
    val scrolled by remember{derivedStateOf{listState.firstVisibleItemIndex>0||listState.firstVisibleItemScrollOffset>0}}
    var sortIndex by remember{ mutableIntStateOf(-1) }
    var descending by remember{ mutableStateOf(false) }
    val sorted=remember(rows,sortIndex,descending){sortLibraryRows(rows,shown,sortIndex,descending)}
    // UI-17: two rows can carry the same source id (a song twice in a playlist); the occurrence keeps keys unique.
    val keys=remember(sorted){occurrenceKeys(sorted.map{it.key})}
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(RiffDesktop.iconTarget)
            .then(if(scrolled)Modifier.riffGlass(RiffGlassRole.Chrome) else Modifier)
            .padding(horizontal=RiffSpace.item),
            horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
            // Audit S10: the same artwork column as the rows below.
            Spacer(Modifier.width(RiffLibrary.artwork))
            shown.forEachIndexed{index,column->
                val cellModifier=column.width?.let{Modifier.width(it)}?:Modifier.weight(column.weight)
                LibraryHeader(column.title,index==sortIndex,descending,cellModifier){if(sortIndex==index)descending=!descending else{sortIndex=index;descending=false}}
            }
        }
        Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline).background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash)))
        RiffLazyColumn(Modifier.fillMaxSize(),state=listState,contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance)) {
            itemsIndexed(sorted,key={index,_->keys[index]},contentType={_,_->"library-row"}){_,row->
                LibraryDataRow(row,shown,onOpen,onPlay,
                    animate=Modifier.animateItem(fadeInSpec=GlassMotion.timed(GlassMotion.selectionMs,motion),
                        placementSpec=GlassMotion.settle(motion),
                        fadeOutSpec=GlassMotion.exit(GlassMotion.selectionMs,motion)))
            }
        }
    }
}

@Composable
private fun LibraryHeader(label:String,selected:Boolean,descending:Boolean,modifier:Modifier,onClick:()->Unit) {
    val rotation by animateFloatAsState(if(selected&&descending)180f else 0f,
        GlassMotion.timed(GlassMotion.selectionMs,LocalMotionPolicy.current),label="sort arrow")
    Row(modifier.clip(RoundedCornerShape(RiffDesktop.microInset))
        .riffClickable(role=Role.Button,label="Sort by $label, ${if(selected&&!descending) "descending" else "ascending"}",onClick=onClick)
        .padding(end=RiffSpace.tight),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)) {
        RiffText(label,style=RiffText.subtitle,color=if(selected)RiffColors.white else RiffColors.muted)
        if(selected)Box(Modifier.graphicsLayer{rotationZ=rotation}) {
            RiffIcon(RiffIcons.ArrowUp,tint=RiffColors.white,label=if(descending)"Sorted descending" else "Sorted ascending")
        }
    }
}

@Composable
private fun LibraryDataRow(row:LibraryRow,columns:List<LibraryColumn>,onOpen:(LibraryRow)->Unit,onPlay:(LibraryRow)->Unit,
    animate:Modifier=Modifier) {
    val interaction=remember{MutableInteractionSource()}
    val hovered by interaction.collectIsHoveredAsState()
    Row(Modifier.fillMaxWidth().height(RiffLibrary.row).then(animate).hoverable(interaction)
        .pointerInput(row.key,row.song){
            detectTapGestures(
                onTap={onOpen(row)},onDoubleTap={if(row.song!=null)onPlay(row) else onOpen(row)})
        }
        .padding(horizontal=RiffSpace.item),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        Box(Modifier.size(RiffLibrary.artwork).clip(if(row.round)CircleShape else RoundedCornerShape(RiffRadius.artwork))) {
            val art=row.artwork
            if(art!=null)Box(Modifier.matchParentSize().trackArtwork(art,requestPixels=96))
            else Box(Modifier.matchParentSize().background(RiffColors.raised))
            if(hovered&&row.song!=null)Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=RiffOpacity.selected))
                .riffClickable(role=Role.Button,label="Play ${row.title}",hover=HoverKind.None){onPlay(row)},
                contentAlignment=Alignment.Center) {
                RiffIcon(RiffIcons.Play,tint=RiffColors.white,modifier=Modifier.size(RiffLibrary.playGlyph))
            }
        }
        columns.forEachIndexed{index,column->
            val modifier=column.width?.let{Modifier.width(it)}?:Modifier.weight(column.weight)
            val value=column.cell(row)
            if(index==0) {
                RiffText(row.title,modifier=modifier,style=RiffText.body)
            } else if(column.pill&&!value.isNullOrBlank()) {
                Box(modifier,contentAlignment=Alignment.CenterStart) {
                    Box(Modifier.clip(RoundedCornerShape(RiffLibrary.pillCorner))
                        .background(RiffColors.white.copy(alpha=RiffLibrary.pillWash))
                        .padding(horizontal=RiffLibrary.pillPadX,vertical=RiffLibrary.pillPadY)) {
                        RiffText(value,style=RiffText.subtitle)
                    }
                }
            } else RiffText(value.orEmpty(),modifier=modifier,style=RiffText.body,color=RiffColors.muted)
        }
    }
}

/** The table's order: the chosen column ascending, or reversed; [index] is into the visible columns. */
internal fun sortLibraryRows(rows:List<LibraryRow>,columns:List<LibraryColumn>,index:Int,descending:Boolean):List<LibraryRow> {
    if(index !in columns.indices)return rows
    val column=columns[index]
    val ordered=rows.sortedWith(Comparator{a,b->compareValues(column.sort(a),column.sort(b))})
    return if(descending)ordered.reversed() else ordered
}

/**
 * UI-17: list keys that stay unique when the provider sends the same id twice (a song twice in a playlist, two cards
 * for one album). The first occurrence keeps its key; each repeat gains its occurrence number, so Compose never throws
 * "Key ... was already used" and hover and menu state stay with their row.
 */
internal fun occurrenceKeys(keys:List<String>):List<String> {
    val seen=HashMap<String,Int>(keys.size*2)
    return keys.map{key->
        val count=seen.merge(key,1,Int::plus)!!
        if(count==1)key else "$key#$count"
    }
}
