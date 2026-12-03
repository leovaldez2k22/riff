package com.musicglass.personal

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Item 2: "Riff X is available" over Home, only while Home is in front, and one question instead of two. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xhdpi")
class UpdatePromptTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val clock = FakeClock()
    private var homeClear by mutableStateOf(false)

    private fun updates(): UpdateChecker {
        val prefs = context.getSharedPreferences("update_prompt_ui", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        fun asset(name: String) = """{"name":"$name","size":9000000,"browser_download_url":"https://github.com/example/riff/releases/download/v0.31.0/$name","digest":"sha256:${"c".repeat(64)}"}"""
        val body = """[{"tag_name":"v0.31.0","html_url":"https://github.com/example/riff/releases/tag/v0.31.0","assets":[${asset("riff-0.31.0.apk")},${asset("riff-plus-0.31.0.apk")}]}]"""
        val updates = UpdateChecker(prefs, "https://feed.example/releases", listOf("github.com"), "0.30.0",
            BuildIdentity("a".repeat(40), "clean", "b".repeat(64), "release", 36),
            OkHttpClient.Builder().addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                    .body(body.toResponseBody("application/json".toMediaType())).build()
            }.build(), clock, { NetworkConditions(wifi = true, unmetered = true, validated = true) }, { false }, Dispatchers.Unconfined, {})
        runBlocking { updates.checkNow() }
        return updates
    }

    /** Android's "Install unknown apps" is off, so a confirmed install stops at that question and nothing is sent. */
    private fun installer() = UpdateInstaller(context.getSharedPreferences("update_prompt_install", Context.MODE_PRIVATE), File(context.cacheDir, "prompt"),
        ApkTransfer(OkHttpClient.Builder().addInterceptor { error("nothing is sent") }.build()),
        { NetworkConditions(wifi = true, unmetered = true, validated = true) }, { Long.MAX_VALUE }, { null }, { error("not asked") }, { false },
        object : InstallSink {
            override fun commit(apk: File, target: InstallTarget) = error("nothing is installed")
            override fun abandon(sessionId: Int) = Unit
        }, CoroutineScope(Dispatchers.Unconfined), {})

    private fun settle() { compose.waitForIdle(); compose.mainClock.advanceTimeBy(UPDATE_PROMPT_SETTLE_MS + 200); compose.waitForIdle() }

    @Test fun itWaitsUntilHomeIsInFrontAndLaterKeepsItAwayForTheDay() {
        val updates = updates()
        compose.setContent { RiffTheme { UpdatePromptHost(homeClear, updates, installer()) } }
        settle()
        compose.onNodeWithTag("update_prompt").assertDoesNotExist()
        assertNotNull("not counted while it waits", updates.promptDue())
        homeClear = true
        settle()
        compose.onNodeWithTag("update_prompt").assertExists()
        compose.onNodeWithText(string(R.string.riff_version_is_available, "0.31.0")).assertExists()
        compose.onNodeWithText(string(R.string.update_prompt_installed, "0.30.0")).assertExists()
        compose.onNodeWithTag("update_prompt_later").performClick()
        settle()
        compose.onNodeWithTag("update_prompt").assertDoesNotExist()
        // Back to Home the same day: quiet. The next day: again.
        homeClear = false; settle(); homeClear = true; settle()
        compose.onNodeWithTag("update_prompt").assertDoesNotExist()
        clock.advance(24 * 60 * 60 * 1000L)
        homeClear = false; settle(); homeClear = true; settle()
        compose.onNodeWithTag("update_prompt_skip").performClick()
        settle()
        clock.advance(48 * 60 * 60 * 1000L)
        assertNull(updates.promptDue())
    }

    @Test fun updateIsTheAnswerToTheInstallQuestionToo() {
        val updates = updates()
        val installer = installer()
        homeClear = true
        compose.setContent { RiffTheme { UpdateInstallHost(installer, updates.pageHosts); UpdatePromptHost(homeClear, updates, installer) } }
        settle()
        compose.onNodeWithTag("update_prompt_update").performClick()
        settle()
        compose.onNodeWithTag("update_prompt").assertDoesNotExist()
        compose.onNodeWithTag("update_install_prompt").assertDoesNotExist()
        assertTrue(installer.state is InstallState.NeedsAccess)
        assertEquals("0.31.0", (installer.state as InstallState.NeedsAccess).target.version.toString())
    }

    @Test fun turningTheCheckOffClosesIt() {
        val updates = updates()
        homeClear = true
        compose.setContent { RiffTheme { UpdatePromptHost(homeClear, updates, installer()) } }
        settle()
        compose.onNodeWithTag("update_prompt").assertExists()
        updates.updateEnabled(false)
        settle()
        compose.onNodeWithTag("update_prompt").assertDoesNotExist()
    }
}
