package com.musicglass.personal.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The shipped Baseline Profile: cold start to the usable shell, one collection scroll, the mini player
 * expanding to the full player, the queue opening, Podcasts, Radio and Search, and Watch's Home, a video and its tabs. Fixture content only; nothing here reaches a provider.
 * Run with :app:generateReleaseBaselineProfile (docs/quality/performance.md).
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()
    @Before fun begin() = cleanSlate()

    @Test fun shellPlayerQueueAndCollection() = rule.collect(packageName = TARGET) {
        plainFeed(); feed("tracks", "200")
        pressHome()
        launch()
        home()
        scrollScreen()
        openPlaylist()
        playPlaylist()
        scrollScreen("playlist_detail")
        openPlayer()
        openQueue()
        scrollScreen("queue_list")
        closeQueue()
        closePlayer()
        listOf("tab_podcasts", "tab_radio", "tab_search", "tab_home").forEach { tab -> tap(tab); scrollScreen() }
        if (!HAS_WATCH) return@collect
        openWatch()
        repeat(2) { scrollScreen("watch_home") }
        device.findObject(By.res(WATCH_CARD)).click()
        shown("watch_video"); device.waitForIdle()
        device.pressBack(); shown("watch_home")
        listOf("watch_tab:Subs", "watch_tab:You", "watch_tab:Home").forEach { tab -> tap(tab) }
    }
}
