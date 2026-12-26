package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * COORD-VERSION-01: the working source is 1.0.0's first release candidate (version code 41), after 0.50.1 (40).
 * A stale literal here names the release artifacts `riff-0.50.1.apk`, reuses version code 40, and makes the in-app
 * updater reject the download as `WrongVersion` (UpdateInstaller), so a release cut from this tree could not
 * install over 0.50.1. Bump both numbers together whenever starting a new release.
 */
class ReleaseVersionTest {
    @Test fun theWorkingSourceIsTheVersionBeingReleased() {
        assertEquals("1.0.0-rc1", BuildConfig.VERSION_NAME)
        assertEquals(41, BuildConfig.VERSION_CODE)
    }

    /** An in-app update installs only a higher code than the published 0.50.1, so 40 can never be released again. */
    @Test fun theVersionCodeIsAboveThePublishedRelease() {
        assertTrue("version code ${BuildConfig.VERSION_CODE} must exceed the published 0.50.1 (40)", BuildConfig.VERSION_CODE > 40)
    }
}
