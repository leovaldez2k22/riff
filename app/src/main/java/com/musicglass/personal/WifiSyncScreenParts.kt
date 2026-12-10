package com.musicglass.personal

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

/*
 * The streamlined Wi-Fi sync page (owner, 10 December 2026, after Gemini's concept in
 * wifi-sync-streamlined-concept.html): a hero card per laptop with the two devices and the link between them, one
 * primary action that fits the moment, a ⋯ sheet for the rare ones, and the connection check behind the link badge.
 * Only the look changed: every action still calls what it called before.
 */

private val pill = RoundedCornerShape(RiffRadius.pill)

/** This phone, the link and the laptop, side by side. Tapping the link runs the connection check. */
@Composable internal fun SyncDeviceStage(phonePlaying: Boolean, laptopName: String, laptopState: String, online: Boolean,
    badge: String, onLinkTap: (() -> Unit)?, tag: String) {
    Row(Modifier.fillMaxWidth().padding(top = RiffSpace.tight, bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
        SyncDevice(PlayerIcons.Phone, string(R.string.this_phone),
            string(if (phonePlaying) R.string.wifi_sync_state_playing else R.string.wifi_sync_state_ready), phonePlaying)
        Column(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card))
            .then(if (onLinkTap != null) Modifier.clickable(role = Role.Button, onClick = hapticClick(onLinkTap)) else Modifier)
            .padding(vertical = RiffSpace.tight).testTag(tag),
            horizontalAlignment = Alignment.CenterHorizontally) {
            LinkArc(online, Modifier.fillMaxWidth().height(WifiSyncStage.arcHeight))
            Text(badge, color = if (online) Mint else Muted, fontSize = RiffType.detail, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clip(pill).background(White.copy(alpha = .1f)).padding(horizontal = WifiSyncStage.badgePadH, vertical = WifiSyncStage.badgePadV))
            if (onLinkTap != null) Text(string(R.string.wifi_sync_tap_to_check), color = White.copy(alpha = .4f), fontSize = WifiSyncStage.hint,
                modifier = Modifier.padding(top = WifiSyncStage.badgePadV))
        }
        SyncDevice(PlayerIcons.Laptop, laptopName, laptopState, online)
    }
}

@Composable private fun RowScope.SyncDevice(icon: ImageVector, name: String, state: String, lit: Boolean) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(WifiSyncStage.device).clip(RoundedCornerShape(RiffRadius.card))
            .background(if (lit) Mint.copy(alpha = .16f) else White.copy(alpha = .07f))
            .border(RiffSettings.hairline, if (lit) Mint.copy(alpha = .45f) else White.copy(alpha = .18f), RoundedCornerShape(RiffRadius.card)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (lit) Mint else White, modifier = Modifier.size(WifiSyncStage.deviceIcon))
        }
        Text(name, color = White, fontSize = RiffType.detail, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = RiffSpace.tight))
        Text(state, color = if (lit) Mint else Muted, fontSize = RiffType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center)
    }
}

/** A dashed arc between the devices; while they are linked a dot breathes at its top. */
@Composable private fun LinkArc(online: Boolean, modifier: Modifier) {
    val motion = LocalMotionPolicy.current
    val breathe = if (online && !motion.reduced) rememberInfiniteTransition(label = "link dot")
        .animateFloat(1f, .45f, infiniteRepeatable(tween(GlassMotion.linkBreatheMs), RepeatMode.Reverse), label = "link dot alpha").value else 1f
    Canvas(modifier) {
        val colour = if (online) Mint else White.copy(alpha = .35f)
        val path = Path().apply {
            moveTo(size.width * .04f, size.height * .8f)
            quadraticTo(size.width / 2f, -size.height * .1f, size.width * .96f, size.height * .8f)
        }
        drawPath(path, colour, style = Stroke(WifiSyncStage.arcStroke.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(WifiSyncStage.arcDash.toPx(), WifiSyncStage.arcDash.toPx()))))
        if (online) drawCircle(Mint.copy(alpha = breathe), WifiSyncStage.arcDot.toPx(), Offset(size.width / 2f, size.height * .35f))
    }
}

/** What the connection check found, in three cells, with the way on to the full log. */
@Composable internal fun ConnectionCheckDrawer(laptopName: String, result: SyncTestResult?, onHide: () -> Unit, onDiagnostics: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = RiffSpace.item).clip(RoundedCornerShape(RiffRadius.card))
        .background(Color.Black.copy(alpha = .3f)).border(RiffSettings.hairline, White.copy(alpha = .1f), RoundedCornerShape(RiffRadius.card))
        .padding(RiffSpace.item).testTag("wifi_sync_test_result"),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(string(R.string.wifi_sync_check_title), color = White, fontSize = RiffType.detail, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f))
            Text(string(R.string.wifi_sync_hide), color = Muted, fontSize = RiffType.detail,
                modifier = Modifier.clip(pill).clickable(onClick = hapticClick(onHide)).padding(horizontal = WifiSyncStage.linkPadH, vertical = WifiSyncStage.badgePadV))
        }
        if (result == null) {
            Text(string(R.string.wifi_sync_checking), color = Muted, fontSize = RiffType.detail)
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            CheckCell(string(R.string.wifi_sync_check_seen), result.found,
                string(if (result.found) R.string.wifi_sync_check_found else R.string.wifi_sync_check_not_found))
            CheckCell(string(R.string.wifi_sync_check_reached), result.reached,
                if (result.reached) result.roundTripMs?.let { string(R.string.wifi_sync_check_ms, it) } ?: string(R.string.wifi_sync_check_found)
                else string(R.string.wifi_sync_check_no_answer))
            CheckCell(string(R.string.wifi_sync_check_key), result.authentic,
                string(if (result.authentic) R.string.wifi_sync_check_verified else R.string.wifi_sync_check_skipped), skipped = !result.reached)
        }
        val ok = result.found && result.reached && result.authentic
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ok) "" else result.failure?.let(::wifiSyncProblem) ?: string(R.string.wifi_sync_check_hint, laptopName),
                color = Muted, fontSize = RiffType.caption, modifier = Modifier.weight(1f))
            Text(string(R.string.diagnostics), color = if (ok) White.copy(alpha = .8f) else Sky, fontSize = RiffType.detail,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(pill).clickable(onClick = hapticClick(onDiagnostics)).padding(horizontal = WifiSyncStage.linkPadH, vertical = WifiSyncStage.badgePadV)
                    .testTag("wifi_sync_diagnostics"))
        }
    }
}

@Composable private fun RowScope.CheckCell(name: String, passed: Boolean, detail: String, skipped: Boolean = false) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.artwork)).background(White.copy(alpha = .05f)).padding(WifiSyncStage.cellPad),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text((if (skipped) "– " else if (passed) "✓ " else "× ") + name, fontWeight = FontWeight.Bold, fontSize = RiffType.detail,
            color = if (skipped) Muted else if (passed) Mint else Pink)
        Text(detail, color = Muted, fontSize = RiffType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The one white action a hero card offers. */
@Composable internal fun SyncPrimaryPill(label: String, enabled: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = RiffSpace.touch).clip(pill).background(White.copy(alpha = if (enabled) 1f else .4f))
        .clickable(enabled = enabled, role = Role.Button, onClick = hapticClick(onClick)).testTag(tag),
        contentAlignment = Alignment.Center) {
        Text(label, color = Ink, fontSize = RiffType.detail, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = RiffSpace.item))
    }
}

/** A quiet glass pill beside the white one: an icon (Sync now) or a short label (⋯). */
@Composable internal fun SyncGlassPill(tag: String, enabled: Boolean = true, description: String? = null, icon: ImageVector? = null,
    label: String? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = RiffSpace.touch).then(if (label == null) Modifier.size(RiffSpace.touch) else Modifier)
        .clip(pill).background(White.copy(alpha = .1f)).border(RiffSettings.hairline, White.copy(alpha = .18f), pill)
        .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = hapticClick(onClick)).testTag(tag),
        contentAlignment = Alignment.Center) {
        val tint = White.copy(alpha = if (enabled) 1f else .35f)
        if (icon != null) Icon(icon, description, tint = tint, modifier = Modifier.size(WifiSyncStage.pillIcon))
        if (label != null) Text(label, color = tint, fontSize = RiffType.detail, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = RiffSpace.item))
    }
}

/** A row of the ⋯ sheet: what it does and a line under it. */
@Composable internal fun SyncSheetRow(title: String, detail: String?, tag: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block, vertical = WifiSyncStage.sheetRowGap).clip(RoundedCornerShape(RiffRadius.card))
        .background(if (danger) Pink.copy(alpha = .16f) else White.copy(alpha = .06f))
        .then(if (danger) Modifier.border(RiffSettings.hairline, Pink.copy(alpha = .42f), RoundedCornerShape(RiffRadius.card)) else Modifier)
        .clickable(role = Role.Button, onClick = hapticClick(onClick)).heightIn(min = RiffSpace.touch)
        .padding(horizontal = RiffSpace.item, vertical = RiffSpace.tight).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) Pink else White, fontSize = RiffType.body, fontWeight = FontWeight.SemiBold)
            if (detail != null) Text(detail, color = Muted, fontSize = RiffType.detail)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = if (danger) Pink else Muted)
    }
}
