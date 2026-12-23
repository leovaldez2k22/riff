@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.ui.semantics.*
import org.junit.Test
import kotlin.test.*

/** Feature 28: a page that failed for want of a network offers Downloads, not a Retry that cannot work. */
class Feature28OfflinePageTest {

    @Test fun onlyAnUnreachableNetworkCountsAsOffline() {
        assertTrue(isOfflineFailure(java.io.IOException("lookup",java.net.UnknownHostException("music.youtube.com"))))
        assertFalse(isOfflineFailure(java.io.IOException("HTTP 500")))
    }
}
