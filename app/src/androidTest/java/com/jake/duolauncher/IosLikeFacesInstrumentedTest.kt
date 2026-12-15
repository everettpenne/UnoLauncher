package com.jake.duolauncher

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jake.duolauncher.search.HandoffResolver
import com.jake.duolauncher.search.Spotlight
import com.jake.duolauncher.widgets.AnalogClockFace
import com.jake.duolauncher.widgets.LocalWidgetPreview
import com.jake.duolauncher.widgets.MediaPlayerFace
import com.jake.duolauncher.widgets.MonthFace
import com.jake.duolauncher.widgets.WidgetData
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The wide media card's edge-to-edge artwork, the all-hours dial, the Month widget's Big Day layout, and the search field wrapping a long
 *  entry: that they are drawn, with a picture of each left in Download (uno-faces.png, uno-field.png) for looking at. */
@RunWith(AndroidJUnit4::class)
class IosLikeFacesInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun shoot(name: String) {
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/Download/$name").close()
        Thread.sleep(1500)
    }

    @Test fun theFacesAreDrawn() {
        WidgetData.init(context)
        val clock = 9_001; val month = 9_002; val plain = 9_003
        WidgetData.set(clock, "dial", "hours"); WidgetData.set(month, "style", "big")
        try {
            compose.setContent {
                DuoTheme(true) {
                    Column(Modifier.fillMaxSize().background(Color(0xFF39424E)).padding(top = 56.dp, start = 16.dp, end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        CompositionLocalProvider(LocalWidgetPreview provides true) {
                            Box(Modifier.fillMaxWidth().height(156.dp)) { MediaPlayerFace(9_000) {} }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.size(172.dp)) { AnalogClockFace(clock) {} }
                            Box(Modifier.size(172.dp)) { MonthFace(month) {} }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.size(172.dp)) { AnalogClockFace(plain) {} }
                            Box(Modifier.size(172.dp)) { MonthFace(plain) {} }
                        }
                    }
                }
            }
            compose.onNodeWithTag("media-art-bleed", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithTag("month-big-day", useUnmergedTree = true).assertExists()
            // The artwork starts at the card's own edge and is as tall as the card.
            val card = compose.onNodeWithTag("uno-media-player-9000", useUnmergedTree = true).getUnclippedBoundsInRoot()
            val art = compose.onNodeWithTag("media-art-bleed", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("art $art in card $card", art.left == card.left && art.top == card.top && art.bottom == card.bottom && art.right < (card.left + card.right) / 2)
            shoot("uno-faces.png")
        } finally { WidgetData.clear(clock); WidgetData.clear(month) }
    }

    @Test fun aLongEntryWrapsInTheSearchField() {
        compose.setContent {
            DuoTheme(false) {
                Spotlight(null, emptyList(), emptySet(), emptyList(), false, HandoffResolver(context, ExtrasState()),
                    onLaunch = {}, onOpenFeedLink = {}, onOpenContact = {}, onDismiss = {})
            }
        }
        val field = compose.onNodeWithTag("spotlight-field")
        field.performTextInput("maps")
        compose.waitForIdle()
        val one = field.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        field.performTextInput(" to the hardware shop on the far side of town by the canal")
        compose.waitForIdle()
        val two = field.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("one line $one, long entry $two", two > one + 12.dp && two < one * 2)
        shoot("uno-field.png")
    }
}
