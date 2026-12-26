package com.musicglass.personal.watch

import android.content.Context
import com.musicglass.personal.AppContainer
import com.musicglass.personal.CarFolder
import com.musicglass.personal.CarVideos
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.ownServer
import com.musicglass.personal.string
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the car may play of Watch, as sound alone: what was begun, what is new from the channels that are followed, and Watch later. */
internal class WatchCar(private val store: WatchStore, private val open: suspend () -> Boolean, private val owner: () -> String, private val signedIn: () -> Boolean, private val list: suspend (WatchList) -> List<WatchVideo>?) : CarVideos {
    override val title get() = string(R.string.watch_car)
    override fun folders() = listOf(CarFolder("on", string(R.string.watch_car_on))) + (if (signedIn()) listOf(CarFolder("subs", string(R.string.watch_subscriptions))) else emptyList()) + CarFolder("later", string(R.string.watch_later))
    override suspend fun tracks(id: String): List<ProviderTrack>? { if (!open()) return emptyList(); val mine = owner()
        val videos = when (id) {
            "on" -> withContext(Dispatchers.IO) { goingOn(store, mine) }
            "subs" -> list(WatchList.Subscriptions) ?: return null
            "later" -> if (signedIn()) list(WatchList.Later) ?: return null else withContext(Dispatchers.IO) { store.inList(mine, LATER) }
            else -> return null }
        val hidden = withContext(Dispatchers.IO) { store.hidden(mine) }
        return videos.filter { !it.live && !it.upcoming && it.id !in hidden && it.channelId !in hidden }.take(MOST).map(::watchTrack) }
    override suspend fun placeOf(videoId: String): Long = withContext(Dispatchers.IO) { store.place(owner(), videoId) }
    companion object { private const val MOST = 50
        /** Null while Watch is not to be used at all. */
        fun of(context: Context): CarVideos? { if (WatchWidgets.hides(context)) return null; val accounts = WatchAccounts.get(context)
            return WatchCar(WatchStore.get(context), { AppContainer.get(context).stateReady.await(); true }, { accounts.provider.storageScopeKey() }, { accounts.provider.signedIn }) { which -> WatchCatalog(accounts.provider.sessionManager).list(which).getOrNull()?.videos } }
    }
}

/** Videos that were begun and not finished, the last one first. */
internal fun goingOn(store: WatchStore, owner: String, most: Int = 50): List<WatchVideo> = store.places(owner).filter { !it.finished && it.lengthMs > 0 && !ownServer(it.video.id) }.take(most).map { it.video }
