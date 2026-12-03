package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlinx.coroutines.withContext

/** The story's own colours, sizes and toys: the card looks like the page it opens, not like Riff's glass. */
private object ToyCard {
    val height = 112.dp
    val year = 40.sp
    val pink = Color(0xFFFF2E93)
    val orange = Color(0xFFFF6A1A)
    val toys = listOf(Triple(.70f, .26f, .17f) to Color(0xFFC6F21B), Triple(.80f, .84f, .30f) to Color(0xFF6B2BFF), Triple(.94f, .74f, .13f) to Color(0xFF22D3EE))
}

/** Whether Encore's Year opens the story of [year]: once the year is over, or from its last December on. */
internal fun toyboxOpens(year: Int, today: LocalDate): Boolean = year < today.year || toyboxSeason(today) == year

/** Whether [year] has enough in it for a story; null until that is known. */
@Composable internal fun rememberToyboxReady(scopes: List<String>, year: Int?, process: AppContainer): Boolean? {
    val revision by process.history.revision.collectAsStateWithLifecycle()
    var ready by remember(scopes, year) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(scopes, year, revision) {
        if (year != null) ready = withContext(process.runtime.dispatchers.io) { suspendCatching { process.stateReady.await(); process.toybox.ready(scopes, year) }.getOrNull() }
    }
    return ready
}

/** From 1 December to 31 January: the way to the year's story, on Home (where it can be put away) and in Encore. */
@Composable internal fun ToyboxCard(provider: YouTubeMusicProvider, modifier: Modifier = Modifier, canPutAway: Boolean = false,
    today: LocalDate = LocalDate.now(), process: AppContainer = AppContainer.get(LocalContext.current)) {
    val year = toyboxSeason(today) ?: return
    val context = LocalContext.current
    val memory = remember { ToyboxMemory(context) }
    var away by remember(year) { mutableStateOf(canPutAway && memory.isPutAway(year)) }
    val scopes = remember(provider.authRevision, provider.storageRevision) { encoreScopes(provider.storageScopeKey()) }
    if (away || rememberToyboxReady(scopes, year, process) != true) return
    ToyboxCardFace(year, modifier, { ToyboxActivity.open(context, year) }, if (canPutAway) ({ memory.putAway(year); away = true }) else null)
}

@Composable internal fun ToyboxCardFace(year: Int, modifier: Modifier = Modifier, onOpen: () -> Unit, onPutAway: (() -> Unit)? = null) {
    Box(modifier.fillMaxWidth().heightIn(min = ToyCard.height).clip(RoundedCornerShape(RiffRadius.card)).background(Brush.linearGradient(listOf(ToyCard.pink, ToyCard.orange)))
        .drawBehind {
            ToyCard.toys.forEach { (at, color) ->
                val r = size.height * at.third; val c = Offset(size.width * at.first, size.height * at.second)
                drawCircle(Color.Black.copy(alpha = .16f), r, c + Offset(r * .25f, r * .3f))
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .55f).compositeOver(color), color), c - Offset(r * .35f, r * .4f), r * 1.1f), r, c)
            }
        }
        .clickable { uiHaptic(); onOpen() }.testTag("toybox_card")) {
        Column(Modifier.align(Alignment.CenterStart).padding(RiffSpace.block)) {
            Text(string(R.string.toybox_card_title, year), color = Color.White, fontSize = ToyCard.year, fontWeight = FontWeight.Black)
            Text(string(R.string.toybox_card_text), color = Color.White, style = RiffText.rowTitle)
        }
        if (onPutAway != null) IconButton({ uiHaptic(); onPutAway() }, Modifier.align(Alignment.TopEnd).testTag("toybox_put_away")) {
            Icon(Icons.Rounded.Close, string(R.string.toybox_put_away), tint = Color.White)
        }
    }
}
