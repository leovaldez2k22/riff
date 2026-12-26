package com.musicglass.personal

/** A folder of [CarVideos]. */
internal class CarFolder(val id: String, val title: String)

/** Videos of the app's other side the car may play, as sound alone. */
internal interface CarVideos {
    val title: String
    fun folders(): List<CarFolder>
    /** Null when it could not be loaded. */
    suspend fun tracks(id: String): List<ProviderTrack>?
    /** Where [videoId] was left, in milliseconds. */
    suspend fun placeOf(videoId: String): Long
}
