package com.musicglass.personal

/**
 * Drops the shared offline store so the next get() opens it again, as a new process would. The start-up check of the
 * store being dropped runs on an I/O thread (2.3); it is waited for first, so it cannot run late over a test's rows.
 */
internal fun resetOfflineStoreForTest() {
    val field = OfflineMusicStore::class.java.getDeclaredField("instance").apply { isAccessible = true }
    (field.get(null) as OfflineMusicStore?)?.let { runCatching { it.startupReport } }
    field.set(null, null)
}
