package com.musicglass.personal.watch

import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonElement

/**
 * The poll or the quiz that hangs on a post. What each choice got comes only to someone who is signed in, and then twice: as
 * it stands with their vote on it, and without. Signed out there are the choices and how many voted.
 */
internal fun readPoll(hung: JsonElement?): WatchPoll? {
    val quiz = hung["quizRenderer"]; val all = hung["pollRenderer"] ?: quiz ?: return null
    fun action(node: JsonElement?) = node.first("performCommentActionEndpoint")["action"].string?.takeIf { it.isNotBlank() }
    val choices = all["choices"].list.mapNotNull { one ->
        val text = words(one["text"]).trim(); val picture = picture(one["image"])
        fun share(kind: String): WatchShare? { val said = words(one["votePercentage$kind"]).trim(); val part = one["voteRatio$kind"].string?.toFloatOrNull() ?: said.filter { it.isDigit() || it == '.' }.toFloatOrNull()?.div(100f) ?: return null
            return part.coerceIn(0f, 1f).let { WatchShare(it, said.ifEmpty { "${(it * 100).roundToInt()}%" }) } }
        val plain = share(""); if (text.isEmpty() && picture == null) null
        else WatchChoice(text, picture, one["selected"].string == "true", action(one["selectServiceEndpoint"]), action(one["deselectServiceEndpoint"]), share("IfSelected") ?: plain, share("IfNotSelected") ?: plain,
            if (quiz == null) null else one["isCorrect"].string == "true", words(one["explanation"]).trim())
    }
    if (choices.isEmpty()) return null
    return WatchPoll(choices, words(all["totalVotes"]), quiz != null, all["choices"].list.any { it["voteRatio"] != null || it["votePercentage"] != null })
}

/** The choices of a poll, one under another: a tap votes, another one moves the vote, and one on the same takes it back. A quiz is answered once. */
@Composable internal fun WatchPollRows(post: WatchPost, model: WatchModel, modifier: Modifier = Modifier) {
    val poll = model.mine.poll(post) ?: return; val policy = LocalMotionPolicy.current; val shape = RoundedCornerShape(WatchLook.rowCorner)
    fun vote(at: Int) { val one = poll.choices[at]; uiHaptic()
        if (!model.signedIn) model.notice(string(R.string.watch_sign_in_vote)) else if ((if (one.chosen) one.unvote else one.vote) == null) model.notice(string(R.string.watch_vote_closed)) else model.mine.vote(post, at) }
    Column(modifier.fillMaxWidth().testTag("watch_poll:${post.id}"), Arrangement.spacedBy(WatchLook.headingTop)) {
        poll.choices.forEachIndexed { at, one ->
            val share = if (poll.quiz) null else poll.share(at); val part by animateFloatAsState(share?.part ?: 0f, GlassMotion.timed(GlassMotion.selectionMs, policy), label = "watch poll")
            // Answered, a quiz tells the right one, and the wrong one that was picked.
            val right = poll.quiz && poll.voted && one.right == true; val wrong = poll.quiz && one.chosen && one.right == false
            val ink = if (right) WatchLook.chatMember else if (wrong) WatchLook.record else WatchLook.accent
            Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clip(shape).background(WatchLook.soft)
                .drawBehind { val wide = size.width * part; drawRect(ink.copy(alpha = if (one.chosen) .42f else .2f), if (layoutDirection == LayoutDirection.Rtl) Offset(size.width - wide, 0f) else Offset.Zero, Size(wide, size.height)) }
                .border(WatchLook.thinLine, shade(if (one.chosen || right) ink else ink.copy(alpha = 0f)), shape)
                .selectable(one.chosen, enabled = watchActs && !(poll.quiz && poll.voted), role = Role.RadioButton) { vote(at) }.testTag("watch_vote:${post.id}:$at")
                .padding(horizontal = if (one.picture == null) WatchLook.badgeEdge else WatchLook.headingTop, vertical = WatchLook.headingTop), Arrangement.spacedBy(WatchLook.badgeRise), Alignment.CenterVertically) {
                if (one.picture != null) { val place = rememberStillPlace(); val all = poll.choices.mapNotNull { it.picture }
                    // The picture is looked at; the rest of the row votes.
                    PostPicture(one.picture, Modifier.size(WatchLook.wordsPicture).stillPlace(place).graphicsLayer { alpha = if (model.album.shown?.place === place) 0f else 1f }.clip(shape).background(WatchLook.slot).clickable(onClickLabel = string(R.string.watch_picture_large), role = Role.Button) { uiHaptic(); model.album.shown = Album(all, all.indexOf(one.picture), place) }.testTag("watch_poll_picture:${post.id}:$at"), one.text.ifBlank { string(R.string.watch_picture_x, at + 1, poll.choices.size) }, ContentScale.Crop) }
                Text(one.text, color = White, style = WatchLook.body, modifier = Modifier.weight(1f))
                if (share != null) Text(share.words, color = White, style = WatchLook.button, modifier = Modifier.testTag("watch_vote_share:${post.id}:$at"))
                Pops(right || one.chosen) { Box(Modifier.size(WatchLook.card).clip(CircleShape).background(ink), contentAlignment = Alignment.Center) { Icon(if (wrong) WatchSigns.Close else WatchSigns.Tick, null, tint = Color.Black, modifier = Modifier.size(WatchLook.badgeEdge)) } }
            }
        }
        if (poll.quiz && poll.voted) { val won = poll.choices[poll.chosen].right == true; val why = (poll.choices.firstOrNull { it.right == true }?.why).orEmpty().ifBlank { poll.choices[poll.chosen].why }
            Text(string(if (won) R.string.watch_quiz_right else R.string.watch_quiz_wrong) + if (why.isBlank()) "" else " · $why", color = White, style = WatchLook.small, modifier = Modifier.testTag("watch_quiz_why:${post.id}")) }
        if (poll.total.isNotBlank()) Text(poll.total, color = WatchLook.dim, style = WatchLook.small)
    }
}
