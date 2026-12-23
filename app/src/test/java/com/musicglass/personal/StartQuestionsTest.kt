package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a start asks: not over the intro, and what a card with another button does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xhdpi")
class StartQuestionsTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val app get() = AppContainer.get(context)
    private fun forget() { whatsNewShowing = WhatsNewShow.None; whatsNewEdition = emptyList(); StartQuestions.whatsNewAsked = false; StartQuestions.whatsNewOpen = false }
    @Before fun before() = forget()
    @After fun after() = forget()

    @Test fun theSheetWaitsUntilNothingStandsOverTheApp() {
        context.getSharedPreferences("music_collections", Context.MODE_PRIVATE).edit().remove("whats_new_seen_version").commit()
        var covered by mutableStateOf(true)
        compose.setContent { RiffTheme { CompositionLocalProvider(LocalStartCovered provides covered) { Box(androidx.compose.ui.Modifier) { WhatsNewSheet(ShellModel(), app.updates, app.installer) } } } }
        compose.waitForIdle()
        compose.onNodeWithTag("whats_new").assertDoesNotExist()
        assertFalse(StartQuestions.whatsNewAsked)
        assertFalse("A start that ends during the intro has shown nothing", context.getSharedPreferences("music_collections", Context.MODE_PRIVATE).contains("whats_new_seen_version"))
        covered = false
        compose.waitForIdle()
        assertTrue(StartQuestions.whatsNewAsked)
        compose.onNodeWithTag("whats_new").assertExists()
    }

    @Test fun theEditionsCardIsSaidOnce() {
        whatsNewEdition = listOf(WhatsNewCard("A new name", "The same app", GET_OTHER, R.string.switch_get_plus)); whatsNewShowing = WhatsNewShow.Edition
        compose.setContent { RiffTheme { WhatsNewSheet(ShellModel(), app.updates, app.installer) } }
        compose.onNodeWithText("A new name").assertExists()
        compose.onNodeWithTag("whats_new_try_$GET_OTHER").assertExists().assertTextEquals(string(R.string.switch_get_plus))
        compose.onNodeWithTag("whats_new_close").performClick()
        compose.waitForIdle()
        assertTrue(whatsNewEdition.isEmpty()); assertEquals(WhatsNewShow.None, whatsNewShowing)
    }

    @Test fun withoutAReleaseFeedTheOtherEditionIsOnTheReleasesPage() = runBlocking {
        val opened = mutableListOf<String>()
        getOtherEdition(context, app.updates, app.installer) { opened += it }
        assertEquals(listOf("https://github.com/leovaldez2k22/riff/releases/latest"), opened)
        assertTrue(app.installer.state is InstallState.Idle)
    }
}
