package com.jake.duolauncher

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jake.duolauncher.search.RemoteModelStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The Remote Model settings as they are used: switched on, filled in, left without pressing Done. A picture is written to the app's
 *  files directory as remote-settings.png for looking at. */
@RunWith(AndroidJUnit4::class)
class RemoteModelSettingsInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After fun forget() { context.getSharedPreferences("uno_remote_model", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun switchedOnItAsksForTheThreeThingsAndKeepsWhatIsTypedWhenThePageIsLeft() {
        context.getSharedPreferences("uno_remote_model", Context.MODE_PRIVATE).edit().clear().commit()
        var shown by mutableStateOf(true)
        compose.setContent {
            DuoTheme(true) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 48.dp, start = 12.dp, end = 12.dp)) {
                    if (shown) RemoteModelGroup()
                }
            }
        }
        // Off: only the switch, and nothing is in use.
        compose.onNodeWithTag("remote-model-switch").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTagCount("remote-model-address"))
        compose.onNodeWithTag("remote-model-switch").performClick()
        compose.waitForIdle()
        assertTrue(RemoteModelStore.enabled(context))
        compose.onNodeWithTag("remote-model-address").performTextInput("https://model.example/v1")
        compose.onNodeWithTag("remote-model-name").performTextInput("a-model")
        compose.onNodeWithTag("remote-model-key").performTextInput("placeholder-key-123")
        compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.filesDir, "remote-settings.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Leaving the page (no Done pressed on the last field) keeps all three.
        shown = false
        compose.waitForIdle()
        val saved = RemoteModelStore.settings(context)
        assertEquals("https://model.example/v1", saved.address)
        assertEquals("a-model", saved.model)
        assertTrue(saved.hasKey)
        assertEquals("placeholder-key-123", RemoteModelStore.config(context)!!.key)
        // Back on the page, the key is not shown again.
        shown = true
        compose.waitForIdle()
        compose.onNodeWithTag("remote-model-forget").assertIsDisplayed()
        assertFalse(compose.onNodeWithTag("remote-model-key").fetchSemanticsNode().config.toString().contains("placeholder-key-123"))
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
}
