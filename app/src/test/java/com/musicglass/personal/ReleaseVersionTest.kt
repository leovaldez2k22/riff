package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * COORD-VERSION-01: the working source ships as 0.50.0 (version code 39; the owner renamed 0.46.0 to 0.50.0 on 5 December), the release after the published 0.45.0 (38).
 * A stale literal here names the release artifacts `riff-0.45.0.apk`, reuses version code 38, and makes the in-app
 * updater reject the download as `WrongVersion` (UpdateInstaller), so a 0.50.0 release cut from this tree could not
 * install over anything. Bump both numbers in the same change as the version in `docs/README.md`.
 */
class ReleaseVersionTest {
    @Test fun theWorkingSourceIsTheVersionBeingReleased() {
        assertEquals("0.50.0", BuildConfig.VERSION_NAME)
        assertEquals(39, BuildConfig.VERSION_CODE)
    }

    /** An in-app update installs only a higher code than the published 0.45.0, so 38 can never be released again. */
    @Test fun theVersionCodeIsAboveThePublishedRelease() {
        assertTrue("version code ${BuildConfig.VERSION_CODE} must exceed the published 0.45.0 (38)", BuildConfig.VERSION_CODE > 38)
    }
}
