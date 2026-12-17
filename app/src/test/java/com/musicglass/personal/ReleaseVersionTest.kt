package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * COORD-VERSION-01: the working source ships as 0.50.1 (version code 40), the patch release after 0.50.0 (39).
 * A stale literal here names the release artifacts `riff-0.50.0.apk`, reuses version code 39, and makes the in-app
 * updater reject the download as `WrongVersion` (UpdateInstaller), so a 0.50.1 release cut from this tree could not
 * install over 0.50.0. Bump both numbers together whenever starting a new release.
 */
class ReleaseVersionTest {
    @Test fun theWorkingSourceIsTheVersionBeingReleased() {
        assertEquals("0.50.1", BuildConfig.VERSION_NAME)
        assertEquals(40, BuildConfig.VERSION_CODE)
    }

    /** An in-app update installs only a higher code than the published 0.50.0, so 39 can never be released again. */
    @Test fun theVersionCodeIsAboveThePublishedRelease() {
        assertTrue("version code ${BuildConfig.VERSION_CODE} must exceed the published 0.50.0 (39)", BuildConfig.VERSION_CODE > 39)
    }
}
