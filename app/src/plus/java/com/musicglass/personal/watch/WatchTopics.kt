package com.musicglass.personal.watch

import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.GlassMotion
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.serialization.json.JsonElement

/** Something many comments of a video are about, in a few words of YouTube's AI, with one of them; [token] brings the others. */
@Immutable internal data class CommentTopic(val title: String, val sample: String, val face: String?, val token: String)

/** The topics of a video's comments; empty where YouTube made none. */
internal fun readTalkTopics(root: JsonElement?): List<CommentTopic> = root.first("commentTopicsModel").let { it["items"] ?: it.first("items") }.list.mapNotNull { one ->
    val first = one["comments"].list.firstOrNull()
    CommentTopic(one["topicSummary"]["content"].string?.trim()?.ifBlank { null } ?: return@mapNotNull null, first["commentText"]["content"].string.orEmpty().trim(), first["avatar"].first("sources").list.lastOrNull()["url"].string,
        one["onTap"].first("reloadContinuationData")["continuation"].string ?: return@mapNotNull null)
}

/** The parts of the comments that lie beside each other. */
internal enum class TalkPart { Comments, Topics, Timed, Hype }

/** What the comments are about; one of them opens the comments it was drawn from. */
@Composable internal fun TopicsPage(topics: List<CommentTopic>, onOpen: (CommentTopic) -> Unit) = LazyColumn(Modifier.fillMaxSize().testTag("watch_topics_list"), contentPadding = PaddingValues(start = WatchLook.edge, end = WatchLook.edge, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.under), verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    item("said") { Row(Modifier.padding(vertical = WatchLook.badgePadV), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Icon(WatchSigns.Star, null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.card)); Text(string(R.string.watch_topics_by), color = WatchLook.dim, style = WatchLook.small) } }
    items(topics, { it.token }) { one -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onOpen(one) }.padding(WatchLook.badgeEdge).testTag("watch_topic:${one.title}"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(WatchLook.badgePadH)) { Text(one.title, color = White, style = WatchLook.name)
            if (one.sample.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { WatchFace(one.face, "", WatchLook.card); Text(one.sample, color = White.copy(alpha = .8f), style = WatchLook.small, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
        Icon(WatchSigns.Right, null, tint = WatchLook.dim) } }
}

/** The dots that say how many cards lie beside each other; the one that shows is drawn out. */
@Composable internal fun PageDots(count: Int, at: Int) = Row(horizontalArrangement = Arrangement.spacedBy(WatchLook.badgePadH), verticalAlignment = Alignment.CenterVertically) { repeat(count) { val wide by animateDpAsState(if (it == at) WatchLook.inset else WatchLook.dot, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "page dot"); Box(Modifier.size(wide, WatchLook.dot).background(if (it == at) White else Color.White.copy(alpha = .3f), CircleShape)) } }
/** The star of the hype, the only colour on its card. */
@Composable internal fun HypeStar(modifier: Modifier) = Icon(WatchSigns.Star, null, tint = Color.White, modifier = modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.linearGradient(HYPE), blendMode = BlendMode.SrcIn) })
private val HYPE = listOf(Color(0xFFFFC83D), Color(0xFFFF7A3C), Color(0xFFFF4D9D))
