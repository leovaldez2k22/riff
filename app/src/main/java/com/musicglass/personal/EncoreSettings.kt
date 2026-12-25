package com.musicglass.personal

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

/** Encore's own settings: the weekly goal, the recap, the genres, and what is estimated. */
@Composable internal fun EncoreSettingsSheet(goal: Int, onGoal: (Int) -> Unit, genres: Boolean, finding: Boolean, onGenres: (Boolean) -> Unit, estimated: Boolean, onDismiss: () -> Unit) = GlassSheet(onDismiss) {
    val context = LocalContext.current; var recap by remember { mutableStateOf(encoreRecapOn(context)) }
    fun set(value: Boolean) { recap = value; setEncoreRecapOn(context, value) }
    // Turning the recap on asks for notifications first where Android needs that.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) set(true) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = RiffEncorePage.edge).padding(bottom = RiffSpace.section).testTag("encore_settings_sheet")) {
        Text(string(R.string.encore_settings), color = White, style = RiffEncorePage.name, modifier = Modifier.semantics { heading() })
        Text(string(R.string.encore_goal), color = White, style = RiffEncorePage.song, modifier = Modifier.padding(top = RiffSpace.section, bottom = RiffSpace.item))
        GlassSegmented(ENCORE_GOAL_HOURS.map { if (it == 0) string(R.string.encore_goal_off) else string(R.string.encore_goal_hours, it) }, ENCORE_GOAL_HOURS.indexOf(goal).coerceAtLeast(0), { onGoal(ENCORE_GOAL_HOURS[it]) }, "encore_goal_setting")
        Spacer(Modifier.height(RiffSpace.rowGap))
        Switch(string(R.string.encore_recap), null, recap, "encore_recap_toggle") {
            if (!recap && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else set(!recap) }
        Switch(string(R.string.encore_find_genres), if (finding) string(R.string.encore_finding_genres) else null, genres, "encore_genres_toggle") { onGenres(!genres) }
        if (estimated) Text(string(R.string.encore_estimated), color = RiffEncorePage.soft, style = RiffEncorePage.line, modifier = Modifier.padding(top = RiffSpace.rowGap))
    }
}

@Composable private fun Switch(name: String, detail: String?, on: Boolean, tag: String, onChange: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(RiffLibrary.line).background(White.copy(alpha = .1f)))
    Row(Modifier.fillMaxWidth().heightIn(min = RiffEncorePage.row).toggleable(on, role = Role.Switch) { uiHaptic(); onChange() }.testTag(tag), Arrangement.spacedBy(RiffSpace.rowGap), Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = RiffSpace.item)) { Text(name, color = White, style = RiffEncorePage.song); detail?.let { Text(it, color = RiffEncorePage.soft, style = RiffEncorePage.line) } }
        GlassSwitch(on, onCheckedChange = { onChange() })
    }
}
