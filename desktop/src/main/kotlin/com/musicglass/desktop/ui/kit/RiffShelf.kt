@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch

/**
 * Recovery R3.9 (finding F5): a shelf is a heading with paging arrows over a horizontal row, not a touch carousel.
 * The arrows page by one screenful of tiles, animated or instant under reduced motion, are disabled at each end, and
 * disappear when the row fits. [state] and [height] have defaults so a test can read the row's index.
 */
@Composable internal fun RiffShelf(title:String, modifier:Modifier=Modifier, state:LazyListState=rememberLazyListState(),
    height:Dp=RiffDesktop.homeShelfHeight, trailing:@Composable RowScope.() -> Unit = {}, content:LazyListScope.() -> Unit) {
    val scope=rememberCoroutineScope()
    val reduced=LocalMotionPolicy.current.reduced
    Column(modifier) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(title,style=RiffText.sectionHeading.copy(fontSize=RiffHome.shelfTitle,
                fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold),modifier=Modifier.weight(1f))
            trailing()
            val page={state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)}
            fun paged(next:Boolean) {
                scope.launch {
                    val target=(state.firstVisibleItemIndex+(if(next)page() else -page()))
                        .coerceIn(0,(state.layoutInfo.totalItemsCount-1).coerceAtLeast(0))
                    if(reduced)state.scrollToItem(target) else state.animateScrollToItem(target)
                }
            }
            if(state.canScrollBackward||state.canScrollForward){
                RiffIconButton(RiffIcons.ChevronLeft,"Previous page of $title",enabled=state.canScrollBackward){paged(false)}
                RiffIconButton(RiffIcons.ChevronRight,"Next page of $title",enabled=state.canScrollForward){paged(true)}
            }
        }
        RiffLazyRow(Modifier.fillMaxWidth().height(height + RiffHome.tileLabelBlock).onPointerEvent(PointerEventType.Scroll){event->
            // Shift + wheel scrolls the shelf; a plain vertical wheel still scrolls the page.
            val scroll=event.changes.firstOrNull()?.scrollDelta?:return@onPointerEvent
            val step=if(scroll.y!=0f)scroll.y else scroll.x
            if(step!=0f&&event.keyboardModifiers.isShiftPressed){
                event.changes.forEach{it.consume()};scope.launch{state.scrollBy(step)}
            }
        },state=state,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block),content=content)
    }
}
