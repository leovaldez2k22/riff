package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Roadmap 3.4.2: the lists are written off the main thread, in order, and a deletion is never undone by a late write. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalCollectionsWriteTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("music_collections", Context.MODE_PRIVATE)
    private fun stored(owner: String, list: String) =
        prefs.getString("account_${owner}_$list", null)?.let { text -> JSONArray(text).let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("id") } } }
    private fun eventually(check: () -> Boolean) { repeat(500) { if (check()) return; Thread.sleep(10) }; check(check()) }

    @Test fun aPlayIsKeptInMemoryAtOnceAndStoredInOrder() {
        val owner = "owner-writes"
        val collections = LocalCollections(context, owner)
        collections.recordOnlinePlayed(ProviderTrack("writeSong01", "One", "Artist"))
        collections.recordOnlinePlayed(ProviderTrack("writeSong02", "Two", "Artist"))
        // A refresh before the write lands reads what was asked for, not the older stored list.
        collections.refresh()
        assertEquals(listOf("writeSong02", "writeSong01"), collections.onlineHistory.map { it.videoId })
        eventually { stored(owner, "online_history") == listOf("writeSong02", "writeSong01") }
    }

    @Test fun clearingAnOwnerDropsItsWritesStillWaiting() {
        val owner = "owner-cleared"
        val collections = LocalCollections(context, owner)
        collections.setOnlineFavorite(ProviderTrack("clearSong01", "One", "Artist"), true)
        clearCollectionScope(context, owner)
        collections.refresh()
        assertEquals(emptyList<ProviderTrack>(), collections.onlineFavorites)
        Thread.sleep(200)
        assertNull("nothing written back after the deletion", stored(owner, "online_favorites"))
    }
}
