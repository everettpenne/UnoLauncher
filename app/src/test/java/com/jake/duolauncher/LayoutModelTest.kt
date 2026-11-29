package com.jake.duolauncher

import org.junit.Assert.*
import org.junit.Test

class LayoutModelTest {
    @Test fun `aligned dock spans first through third icon images on the physical Fold presets`() {
        val p = LayoutPreset(rowGap = 16.263264f, dockWidth = 73.46808f, dockPosition = .503011f)
        for (labels in listOf(true, false)) {
            val g = homeGeometry(475.43f, 696.38f, p, labels, statusHeight = 160f, labelHeight = 21.12f)
            val firstImageTop = g.contentTop + g.widgetHeight + g.widgetGapY
            val thirdImageBottom = firstImageTop + 2f * g.rowHeight + g.box
            assertEquals(firstImageTop, g.dockTop, .01f)
            assertEquals(thirdImageBottom, g.dockTop + g.dockHeight, .01f)
            assertEquals(g.dockHeight, 4f * g.dockRowHeight + 16f, .01f)
            val feed = homeGeometry(475.43f, 696.38f, p, labels, statusHeight = 160f, labelHeight = 21.12f, inLibrary = true)
            assertEquals(g.dockTop, feed.dockTop, .01f)
            assertEquals(g.dockHeight, feed.dockHeight, .01f)
        }
    }
    @Test fun `manual dock mode keeps saved position and alignment does not overwrite it`() {
        val p = LayoutPreset(dockPosition = .43f, dockAlignToGrid = false)
        val manual = homeGeometry(475f, 700f, p, true)
        assertEquals(700f * .43f - 128f, manual.dockTop, .01f)
        assertEquals(256f, manual.dockHeight, .01f)
        assertEquals(.43f, p.copy(dockAlignToGrid = true).sanitized().dockPosition)
    }
    @Test fun `search keeps four complete dock targets between status and keyboard`() {
        for (width in listOf(475f, 933f)) for (height in listOf(310f, 330f, 375f, 420f)) {
            for (position in listOf(.25f, .56f, .75f)) {
                val g = homeGeometry(width, height, LayoutPreset(dockPosition = position), true,
                    statusHeight = 80f, inLibrary = true)
                assertTrue(g.dockTop >= 80f)
                assertTrue(g.dockTop + g.dockHeight <= height - 12f + .01f)
                assertTrue(g.dockRowHeight >= 48f)
                assertTrue(4f * g.dockRowHeight + 16f <= g.dockHeight + .01f)
            }
        }
    }
    @Test fun `hiding labels preserves row rhythm and large text gains room`() {
        val regular = homeGeometry(475f, 700f, LayoutPreset(), true)
        val hidden = homeGeometry(475f, 700f, LayoutPreset(), false)
        val largeText = homeGeometry(475f, 700f, LayoutPreset(), true, labelHeight = 34f)
        assertEquals(regular.rowHeight, hidden.rowHeight)
        // The row already has more room than a name needs (it is as tall as makes a 2 x 2 widget square), so larger text keeps it; it is never less than icon plus name.
        assertTrue(largeText.rowHeight >= largeText.box + 34f)
        assertTrue(largeText.rowHeight >= regular.rowHeight)
        assertTrue(regular.iconSize / (regular.gridWidth / 4f) in .70f.. .77f)
    }
    @Test fun `new icon default preserves tuned presets and current schema values`() {
        assertEquals(66f, upgradePreset(LayoutPreset(iconSize = 60f), 2, false).iconSize)
        val custom = LayoutPreset(62f, 13f, 72f, .67f)
        assertEquals(custom, upgradePreset(custom, 2, true))
        assertEquals(LayoutPreset(iconSize = 60f), upgradePreset(LayoutPreset(iconSize = 60f), 3, false))
        assertEquals(LayoutPreset(), upgradePreset(LayoutPreset(54f, 12f, 64f), 1, false))
        assertEquals(LayoutPreset(), upgradePreset(LayoutPreset(58f, 12f, 64f), 1, true))
    }
    @Test fun `dock fits above controls at Fold cover inner and short landscape sizes`() {
        val sizes = listOf(475f to 700f, 933f to 650f, 850f to 840f, 360f to 620f, 740f to 280f)
        for ((width, height) in sizes) for (position in listOf(.25f, .56f, .75f)) {
            val p = LayoutPreset(dockPosition = position)
            val g = homeGeometry(width, height, p, true)
            assertTrue("$width x $height", g.dockTop >= 8f)
            // Sideways only the search button is under the dock; upright the page strip is too.
            val below = if (width > height) 72f else 124f
            assertTrue("Dock overlaps bottom controls at $width x $height", g.dockTop + g.dockHeight <= height - below + .01f)
            assertTrue(g.gridWidth + p.dockWidth + 24f <= g.homeWidth)
            assertTrue(g.iconSize + 8f <= g.gridWidth / 4f)
            if (g.dockHeight == 256f) {
                val library = homeGeometry(width, height, p, true, inLibrary = true)
                assertEquals("Paging must preserve even a low dock position", g.dockTop, library.dockTop, .01f)
            }
        }
    }
    @Test fun `expanded pane appears from actual window width`() {
        assertFalse(homeGeometry(475f, 700f, LayoutPreset(), true).expanded)
        assertTrue(homeGeometry(933f, 650f, LayoutPreset(), true).expanded)
        assertTrue(homeGeometry(933f, 650f, LayoutPreset(), true).homeWidth <= 460f)
    }
    @Test fun `raising dock cannot overlap measured status or lower controls`() {
        for ((height, status) in listOf(700f to 124f, 650f to 124f, 280f to 80f)) {
            for (position in listOf(.25f, .56f, .75f)) {
                val g = homeGeometry(475f, height, LayoutPreset(dockPosition = position), true, status)
                assertTrue(g.dockTop >= status)
                assertTrue(g.dockTop + g.dockHeight <= height - (if (475f > height) 72f else 124f) + .01f)
                assertTrue(g.dockHeight >= 68f)
            }
        }
    }
    @Test fun `reconciliation preserves custom order while handling installs removals duplicates`() {
        assertEquals(listOf("c", "a", "d"), reconcileOrder(listOf("c", "gone", "a", "c"), listOf("a", "c", "d")))
        assertEquals(emptyList<String>(), reconcileOrder(listOf("a"), emptyList()))
    }
    @Test fun `reordering across page boundary does not drop apps`() {
        val apps = (0..31).map { "app$it" }
        val moved = moveApp(apps, "app16", -1)
        assertEquals("app16", moved[15])
        assertEquals("app15", moved[16])
        assertEquals(apps.toSet(), moved.toSet())
        assertEquals("app31", moveApp(apps, "app31", -100).first())
        assertEquals(apps, moveApp(apps, "missing", 1))
    }
    @Test fun `out of range preferences are constrained before layout`() {
        val p = LayoutPreset(999f, -40f, 2f, 12f).sanitized()
        assertEquals(ICON_SIZE_MAX, p.iconSize); assertEquals(0f, p.rowGap)
        assertEquals(56f, p.dockWidth); assertEquals(.75f, p.dockPosition)
    }
    @Test fun `new installs and refresh do not pin apps and empty home stays empty`() {
        assertEquals(listOf("c", "a"), reconcilePins(listOf("c", "gone", "a", "c"), listOf("a", "c", "new")))
        assertEquals(emptyList<String>(), reconcilePins(emptyList(), listOf("new")))
    }
    @Test fun `migration uses suggestions for auto sorted legacy home but retains manual first page`() {
        val installed = (0..31).map { "app%02d".format(it) }
        assertEquals(listOf("app20", "app10"), migrateHomePins(installed, installed, listOf("app20", "app10", "gone")))
        val custom = listOf("app31") + installed.dropLast(1)
        assertEquals(custom.take(16), migrateHomePins(custom, installed, listOf("app20")))
    }
    @Test fun `home always has a page independently of the library`() {
        assertEquals(1, homePageCount(0)); assertEquals(1, homePageCount(HOME_CELLS)); assertEquals(2, homePageCount(HOME_CELLS + 1))
    }

    @Test fun aSidewaysPhoneKeepsLegibleIconsAndScrollsRatherThanShrinkingPastThem() {
        // A phone turned sideways (about 731 x 363 dp after the bars), as the default Home (48 dp below) and not (96 dp, with the Set as Home pill).
        for (reserve in listOf(48f, 96f)) {
            val g = homeGeometry(731f, 363f, LayoutPreset(), true, labelHeight = 20f, homeBottomSpace = reserve)
            assertTrue("a 48 dp icon box at least (reserve $reserve): ${g.iconBox}", g.iconBox >= 48f - .01f)
            assertTrue("the grid is no narrower than the floor", g.gridWidth >= SIDEWAYS_MIN_GRID_DP - .01f)
            assertFalse("seven rows do not fit, so the page scrolls (reserve $reserve)", fits(g, 363f, reserve))
        }
    }

    @Test fun aSidewaysWindowTallEnoughForEveryRowIsNarrowedOnlyAsFarAsItNeeds() {
        val g = homeGeometry(1000f, 560f, LayoutPreset(), true, labelHeight = 20f, homeBottomSpace = 48f)
        assertTrue(fits(g, 560f, 48f))
        assertTrue(g.gridWidth >= SIDEWAYS_MIN_GRID_DP - .01f)
    }

    @Test fun sidewaysTheDockKeepsAllFourAppsWithOnlyTheSearchButtonUnderIt() {
        for (status in listOf(0f, 46f)) {
            val g = homeGeometry(731f, 363f, LayoutPreset(), true, statusHeight = status, labelHeight = 20f, homeBottomSpace = 96f)
            assertTrue("four whole touch targets (status $status): ${g.dockHeight}", g.dockHeight >= 4f * 48f + 16f - .01f)
            assertTrue("clear of the search button", g.dockTop + g.dockHeight <= 363f - 72f + .01f)
        }
    }
}
