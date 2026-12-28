package com.musicglass.personal

/**
 * What the app's other side keeps on this phone, as records of its own. The copy of Riff's data and Wi-Fi sync carry them
 * whole, without knowing what they say; an edition without that side has none and leaves them out. No call belongs on the main thread.
 */
internal interface SideData {
    /** The accounts there is something for, by the key Riff's stores use. */
    suspend fun owners(): List<String>
    /** Every record of [owner]: its name, and its body as one line. */
    fun all(owner: String): Map<String, String>
    /** Puts [body] in as [id], unless what is here is newer. False when it cannot be used. */
    fun put(owner: String, id: String, body: String): Boolean
    /** One record as [all] would give it now. */
    fun one(owner: String, id: String): String?
    fun drop(owner: String, id: String)
}

/** The name of these records in the copy, and their kind over Wi-Fi. */
internal const val SIDE_RECORD = "watch"
/** Over Wi-Fi they lie under accounts of their own: a computer that does not know them keeps them untouched and passes them on to the user's other devices. */
internal fun sideAccount(account: String) = "$SIDE_RECORD:$account"
internal const val SIDE_RECORDS_MOST = 6_000
/** A line of the copy holds 16 K characters; what is longer stays on this phone. */
internal const val SIDE_BODY_MOST = 12_000
internal const val SIDE_NAME_MOST = 200
