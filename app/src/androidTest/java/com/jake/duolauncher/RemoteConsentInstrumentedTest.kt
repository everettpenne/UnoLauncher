package com.jake.duolauncher

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jake.duolauncher.search.RemoteConsent
import com.jake.duolauncher.search.RemoteConsentPopup
import com.jake.duolauncher.search.RemoteModelStore
import com.jake.duolauncher.search.RemoteNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The question before anything is sent to the remote model, as it is drawn and answered; and the italic note under what the remote
 *  model wrote. Pictures are written to the app's files directory (remote-consent.png) for looking at. */
@RunWith(AndroidJUnit4::class)
class RemoteConsentInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After fun forget() { context.getSharedPreferences("uno_remote_model", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun thePopupHoldsTheQuestionAndSendIsRemembered() {
        RemoteModelStore.setShare(context, false)
        compose.setContent {
            DuoTheme(true) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Column(Modifier.padding(top = 64.dp, start = 24.dp, end = 24.dp)) {
                        Text("Lima is the capital of Peru.", color = MaterialTheme.colorScheme.onBackground)
                        RemoteNote(MaterialTheme.colorScheme.onBackground)
                    }
                    RemoteConsentPopup()
                }
            }
        }
        compose.onNodeWithTag("spotlight-ask-remote-note").assertIsDisplayed()
        assertEquals(0, compose.onAllNodes(hasTestTag("remote-consent")).fetchSemanticsNodes().size)
        // Something wants to be sent: the popup is up and it waits.
        val first = GlobalScope.async(Dispatchers.Default) { RemoteConsent.allowed(context) }
        compose.waitUntil(5_000) { RemoteConsent.asking }
        compose.onNodeWithTag("remote-consent-yes").assertIsDisplayed()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.filesDir, "remote-consent.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // And where it outlives the test app, for looking at from a computer.
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/Download/uno-remote-consent.png").close()
        Thread.sleep(1500)
        // Keep on phone: nothing is sent, nothing is remembered, and it is asked again next time.
        compose.onNodeWithTag("remote-consent-no").performClick()
        assertFalse(runBlocking { first.await() })
        assertFalse(RemoteModelStore.shareAllowed(context))
        val second = GlobalScope.async(Dispatchers.Default) { RemoteConsent.allowed(context) }
        compose.waitUntil(5_000) { RemoteConsent.asking }
        compose.onNodeWithTag("remote-consent-yes").performClick()
        assertTrue(runBlocking { second.await() })
        // Send is kept: the switch is on and nothing asks again.
        assertTrue(RemoteModelStore.shareAllowed(context))
        assertTrue(runBlocking { RemoteConsent.allowed(context) })
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(hasTestTag("remote-consent")).fetchSemanticsNodes().size)
    }
}
