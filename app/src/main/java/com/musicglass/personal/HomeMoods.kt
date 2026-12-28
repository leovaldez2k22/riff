package com.musicglass.personal

import android.app.job.JobScheduler
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** The cover each mood's tile shows: its first playlist's, kept on this phone so the tiles need no loading the next time. */
internal class MoodCovers private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mood_covers", Context.MODE_PRIVATE)
    val covers = mutableStateMapOf<String, String>().apply { prefs.all.forEach { (mood, url) -> (url as? String)?.let { put(mood, it) } } }
    private val gate = Semaphore(2)
    fun remember(mood: String, shelves: List<ProviderHomeSection>) {
        val url = shelves.asSequence().flatMap { it.cards }.firstNotNullOfOrNull { it.artworkUrl } ?: return
        if (covers[mood] != url) { covers[mood] = url; prefs.edit().putString(mood, url).apply() }
    }
    /** Asks for a mood whose cover is not known yet. Its shelves stay in the feed cache, so opening it is then immediate. */
    suspend fun findCover(provider: YouTubeMusicProvider, mood: String) { if (mood !in covers) gate.withPermit { if (provider.cachedFeed("home:$mood") == null) provider.inLine(); provider.homeSections(mood).onSuccess { remember(mood, it) } } }
    companion object {
        @Volatile private var instance: MoodCovers? = null
        fun get(context: Context) = instance ?: synchronized(this) { instance ?: MoodCovers(context).also { instance = it } }
    }
}

/** Up to 0.45.0 each mood had a photograph, fetched by a daily job. The page has its covers' colours now: the job and the files go. */
internal suspend fun retireMoodPhotos(context: Context) = withContext(Dispatchers.IO) {
    val photos = File(context.filesDir, "mood_photos"); val prefs = File(context.dataDir, "shared_prefs/daily_mood_photos.xml")
    if (!photos.exists() && !prefs.exists()) return@withContext
    context.getSystemService(JobScheduler::class.java)?.cancel(MOOD_PHOTO_JOB)
    photos.deleteRecursively(); context.deleteSharedPreferences("daily_mood_photos")
}
internal const val MOOD_PHOTO_JOB = 15201

/** "Moods", or the mood that is on; tapped again it goes. */
@Composable internal fun MoodButton(mood: String, onClick: () -> Unit) {
    val spoken = if (mood.isBlank()) null else string(R.string.leave_x, mood)
    Row(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(if (mood.isBlank()) PageColour.button else White).clickable(role = Role.Button, onClick = onClick)
        .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier).padding(start = RiffSpace.block, end = RiffSpace.rowPad).testTag("home_moods"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        val ink = if (mood.isBlank()) White else Color.Black
        Text(mood.ifBlank { string(R.string.moods) }, color = ink, style = RiffArtist.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = RiffHome.moodName))
        Icon(if (mood.isBlank()) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.Close, null, tint = ink, modifier = Modifier.size(RiffSpace.icon))
    }
}

/** Every mood and kind of music YouTube offers, as tiles in the colour of what is in them. */
@Composable internal fun MoodSheet(provider: YouTubeMusicProvider, covers: MoodCovers, mood: String, onClose: () -> Unit, onPick: (String) -> Unit) {
    GlassSheet(onClose) {
        Text(string(R.string.what_mood), color = White, style = RiffHome.head, modifier = Modifier.padding(start = RiffSpace.screenEdge, end = RiffSpace.screenEdge, bottom = RiffSpace.rowPad).semantics { heading() })
        LazyVerticalGrid(GridCells.Adaptive(RiffHome.mood), Modifier.fillMaxWidth().testTag("mood_sheet"), contentPadding = PaddingValues(start = RiffSpace.block, end = RiffSpace.block, bottom = RiffSpace.block),
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap), verticalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
            item("all", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().heightIn(min = RiffHome.moodAll).clip(RoundedCornerShape(RiffHome.moodCorner)).background(White.copy(alpha = .12f)).then(chosen(mood.isBlank()))
                    .selectable(mood.isBlank(), role = Role.Button) { uiHaptic(HapticCue.Selection); onPick("") }.padding(horizontal = RiffSpace.block).testTag("mood_all"), contentAlignment = Alignment.CenterStart) { Text(string(R.string.everything), color = White, style = RiffHome.moodTitle) }
            }
            items(provider.homeMoods, key = { it.title }) { item -> MoodTile(provider, covers, item.title, item.title == mood) { uiHaptic(HapticCue.Selection); onPick(item.title) } }
        }
    }
}
private fun chosen(on: Boolean) = if (on) Modifier.border(RiffHome.ring, White, RoundedCornerShape(RiffHome.moodCorner)) else Modifier

@Composable private fun MoodTile(provider: YouTubeMusicProvider, covers: MoodCovers, title: String, on: Boolean, onClick: () -> Unit) {
    val cover = covers.covers[title]; val context = LocalContext.current
    // Covers not seen before are looked up only where data is not being saved.
    LaunchedEffect(title) { if (!dataSaverOn(context)) covers.findCover(provider, title) }
    val plain = remember(title) { moodColour(title) }; val own by rememberArtworkTargetColorState(cover); val shade = remember(own) { coverShade(own) }
    Box(Modifier.fillMaxWidth().heightIn(min = RiffHome.moodHigh).clip(RoundedCornerShape(RiffHome.moodCorner)).drawBehind { if (cover == null) drawRect(plain) else { drawRect(own.copy(alpha = 1f)); drawRect(shade) } }.then(chosen(on))
        .selectable(on, role = Role.Button, onClick = onClick).testTag("mood_tile")) {
        if (cover != null) FieldCover(cover, title, Modifier.align(Alignment.TopEnd).offset(x = RiffHome.moodOut, y = RiffSpace.rowPad).size(RiffHome.moodCover).graphicsLayer { rotationZ = 9f }.clip(RoundedCornerShape(RiffSearch.coverCorner)))
        Text(title, color = White, style = RiffHome.moodTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(start = RiffSpace.block, bottom = RiffSpace.rowGap, end = if (cover == null) RiffSpace.block else RiffHome.moodCover))
    }
}
/** A tile's colour until its cover is known: always the same one for a mood. */
internal fun moodColour(title: String): Color = moodColours[Math.floorMod(title.hashCode(), moodColours.size)]
private val moodColours = listOf(Color(0xFF5B4A7A), Color(0xFF33597A), Color(0xFF2F6658), Color(0xFF7A4A33), Color(0xFF7A3B55), Color(0xFF5F5B2E), Color(0xFF3D4C86), Color(0xFF6A3F3F))
