package com.musicglass.personal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner, 13 Nov: Home's can't-load row leads to Downloads only when the phone has no internet at all. */
class HomeOfflineTest {
    @Test fun downloadsAreOfferedOnlyWhenTheFeedFailedWithNoInternet() {
        assertTrue(offlineDownloadsShortcut("No connection", online = false))
        assertFalse("YouTube Music failing on a working network is not being offline", offlineDownloadsShortcut("HTTP 500", online = true))
        assertFalse("no error, nothing to replace", offlineDownloadsShortcut(null, online = false))
    }
}
