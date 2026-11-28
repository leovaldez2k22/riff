package com.musicglass.desktop

import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import org.junit.Test
import kotlin.test.*

/** R3.18: Home's error row leads to Downloads only when the network itself is unreachable. */
class OfflineFailureTest {
    @Test fun thePhoneShortcutCases() {
        assertTrue(offlineDownloadsShortcut("No connection",offline=true))
        assertFalse(offlineDownloadsShortcut("HTTP 500",offline=false),"YouTube Music failing on a working network is not being offline")
        assertFalse(offlineDownloadsShortcut(null,offline=true),"no error, nothing to replace")
    }

    @Test fun aMissingHostIsOffline() {
        assertTrue(isOfflineFailure(UnknownHostException("music.youtube.com")))
    }

    @Test fun aWrappedConnectFailureIsOffline() {
        assertTrue(isOfflineFailure(IOException("feed failed",ConnectException("refused"))))
    }

    @Test fun aWorkingNetworkFailingServerIsNotOffline() {
        assertFalse(isOfflineFailure(IllegalStateException("HTTP 500")))
        assertFalse(isOfflineFailure(IOException("read failed")))
        assertFalse(isOfflineFailure(IOException("outer",IllegalStateException("inner"))))
    }
}
