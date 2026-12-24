package com.musicglass.desktop

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopLaunchPromptsTest {
    @get:Rule val folder = TemporaryFolder()

    private val old = ReleaseNotes("0.39.0", listOf("Old change"))
    private val current = ReleaseNotes("0.40.0", listOf("New change"))
    private val future = ReleaseNotes("0.41.0", listOf("Future change"))
    private val notes = listOf(future, current, old)

    private fun start(release: ReleaseNotes?) = DesktopLaunchPrompts(folder.root)
        .takeReleaseCards(release?.let { UpdateVersion.parse(it.version) }, notes)

    @Test fun freshInstallRecordsVersionAndUpgradeShowsOnlyNewCardsOnce() {
        assertTrue(start(old).isEmpty())
        assertEquals(listOf(current), start(current))
        assertTrue(start(current).isEmpty())
    }

    @Test fun firstInstallAndLocalBuildShowNoReleaseCards() {
        assertTrue(start(null).isEmpty())
        assertFalse(folder.root.resolve("whats-new-version").exists())
        assertTrue(start(current).isEmpty())
        assertTrue(start(null).isEmpty())
        assertEquals(listOf(future), start(future))
    }

    @Test fun downgradeShowsNoReleaseCards() {
        assertTrue(start(current).isEmpty())
        assertTrue(start(old).isEmpty())
    }

    /** 24 December 2026: What's New stood on top of the start-up logo, and could be dismissed there. */
    @Test fun noCardOpensOverTheStartupLogo() {
        assertFalse(launchPromptMayShow(windowSeen = true, initialized = true, WindowMode.Main, startupLogo = true))
        assertTrue(launchPromptMayShow(windowSeen = true, initialized = true, WindowMode.Main, startupLogo = false))
        assertFalse(launchPromptMayShow(windowSeen = false, initialized = true, WindowMode.Main, startupLogo = false))
        assertFalse(launchPromptMayShow(windowSeen = true, initialized = false, WindowMode.Main, startupLogo = false))
        assertFalse(launchPromptMayShow(windowSeen = true, initialized = true, WindowMode.MiniCompact, startupLogo = false))
    }

    @Test fun linksTipDismissalSurvivesRestartAndUpgrade() {
        val prompts = DesktopLaunchPrompts(folder.root)
        assertTrue(prompts.takeLinksTip())
        assertFalse(DesktopLaunchPrompts(folder.root).takeLinksTip())
        prompts.dismissLinksTip()
        assertEquals("dismissed", folder.root.resolve("links-tip").readText())
        start(old)
        start(current)
        assertFalse(DesktopLaunchPrompts(folder.root).takeLinksTip())
    }
}
