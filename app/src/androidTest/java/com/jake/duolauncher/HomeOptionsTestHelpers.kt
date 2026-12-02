package com.jake.duolauncher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput

/**
 * Opens customization's overview through the same narrow background margin used on a packed Home page. Holding empty space puts Home
 * straight into Edit Home; the edit bar's + menu has Customize, which opens the sheet on its Appearance page, so Back is taken once to
 * reach the overview the callers start from.
 */
internal fun ComposeTestRule.openHomeCustomization(page: Int? = null) {
    val margin = page?.let { onNodeWithTag("home-options-margin-$it") }
        ?: (-1..20).firstNotNullOfOrNull { candidate ->
            onNodeWithTag("home-options-margin-$candidate").takeIf {
                runCatching { it.assertIsDisplayed() }.isSuccess
            }
        }
        ?: error("No visible Home options margin")
    margin.performTouchInput {
        down(Offset(center.x, center.y))
        advanceEventTime(750)
        up()
    }
    waitForIdle()
    chooseFromEditHomeAddMenu("home-edit-customize")
    waitUntil(10_000) { onAllNodesWithTag("customization-back").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("customization-back").performClick()
    waitUntil(10_000) { onAllNodesWithTag("customization-back").fetchSemanticsNodes().isEmpty() }
    waitForIdle()
}

/**
 * In Edit Home (holding empty space now enters it directly), opens the edit bar's + menu and taps the item tagged [itemTag]
 * (for example "home-edit-add-widget" or "home-edit-customize").
 */
internal fun ComposeTestRule.chooseFromEditHomeAddMenu(itemTag: String) {
    waitUntil(10_000) { onAllNodesWithTag("home-edit-add", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("home-edit-add").performClick()
    waitUntil(10_000) { onAllNodesWithTag(itemTag).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag(itemTag).performClick()
    waitForIdle()
}
