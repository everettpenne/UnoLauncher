package com.jake.duolauncher

import com.jake.duolauncher.widgets.*

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** The widget picker shows each Uno widget as a live preview (its real face with sample data), and tapping the preview places the widget. */
class UnoWidgetPickerPreviewTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules = org.junit.rules.RuleChain.outerRule(WhatsNewSeen()).around(compose)
    private fun model() = ViewModelProvider(compose.activity)[LauncherModel::class.java]
    private fun present(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun openPicker() {
        compose.waitUntil(90_000) { !model().state.value.loading }
        runCatching { compose.onNodeWithText("Not now").performClick(); compose.waitForIdle() }
        compose.onNodeWithContentDescription("Home page 1").performClick()
        val layout = model().state.value.layout
        val blocked = layout.widgetPlacements.filter { it.page == 0 }.flatMap { it.coveredIndices() }.toSet()
        val free = (0 until HOME_CELLS).first { it !in blocked && layout.slotAt(it) == null && it >= 12 }
        compose.onNodeWithTag("home-cell-$free").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
        // Holding empty space enters Edit Home; the + menu's Add widget opens the picker.
        compose.chooseFromEditHomeAddMenu("home-edit-add-widget")
        compose.waitUntil(15_000) { present("widget-catalog-list") }
        // Uno's own widgets are one of the apps in the sheet, as on Pixel: open its row.
        compose.onNodeWithTag("widget-catalog-list", useUnmergedTree = true).performScrollToNode(hasTestTag("widget-app-$UNO_WIDGET_PACKAGE"))
        compose.onNodeWithTag("widget-app-$UNO_WIDGET_PACKAGE", useUnmergedTree = true).performClick()
        compose.waitForIdle()
    }

    @Test fun everyUnoWidgetIsShownAsItsRealFaceAndTapThenAddPlacesIt() {
        val before = model().state.value.layout
        try {
            openPicker()
            val faces = mapOf(UnoWidgets.BATTERY to "uno-battery-", UnoWidgets.NOTE to "uno-note-", UnoWidgets.COUNTER to "uno-counter-",
                UnoWidgets.MEDIA_PLAYER to "uno-media-player-", UnoWidgets.WORLD_CLOCK to "uno-world-clock-")
            // (The Liquid battery is a face of Battery now: the picker lists the family once, by its leader, and the face is chosen in Customize.)
            faces.forEach { (id, prefix) ->
                compose.onNodeWithTag("widget-catalog-list", useUnmergedTree = true).performScrollToNode(hasTestTag("widget-builtin-$id"))
                compose.waitForIdle()
                assertTrue("$id has its face as a preview", present(prefix + PreviewSamples.slotFor(id)))
            }
            // The preview's sample data is shown, and never saved as the person's.
            compose.onNodeWithTag("widget-catalog-list", useUnmergedTree = true).performScrollToNode(hasTestTag("widget-builtin-${UnoWidgets.COUNTER}"))
            assertEquals("3", WidgetData.get(PreviewSamples.slotFor(UnoWidgets.COUNTER), "count"))
            WidgetData.set(PreviewSamples.slotFor(UnoWidgets.COUNTER), "count", "99")
            assertEquals("writes to a preview slot are ignored", "3", WidgetData.get(PreviewSamples.slotFor(UnoWidgets.COUNTER), "count"))
            // A tap on the preview selects it (and does not press anything inside the preview); Add puts it straight on Home.
            val count = model().state.value.widgetPlacements.size
            compose.onNodeWithTag("widget-catalog-list", useUnmergedTree = true).performScrollToNode(hasTestTag("widget-builtin-${UnoWidgets.NOTE}"))
            compose.onNodeWithTag("widget-builtin-${UnoWidgets.NOTE}", useUnmergedTree = true).performClick()
            compose.waitUntil(5_000) { present("widget-add-uno:${UnoWidgets.NOTE}") }
            assertEquals("selecting places nothing", count, model().state.value.widgetPlacements.size)
            compose.onNodeWithTag("widget-catalog-list", useUnmergedTree = true).performScrollToNode(hasTestTag("widget-add-uno:${UnoWidgets.NOTE}"))
            compose.onNodeWithTag("widget-add-uno:${UnoWidgets.NOTE}", useUnmergedTree = true).performClick()
            compose.waitUntil(15_000) { model().state.value.widgetPlacements.size > count }
            assertTrue("the sheet closes", !present("visual-widget-picker"))
        } finally { compose.runOnIdle { model().restoreLayout(before) } }
    }
}
