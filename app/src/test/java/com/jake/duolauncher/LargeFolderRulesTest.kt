package com.jake.duolauncher

import com.jake.duolauncher.folders.*

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeFolderRulesTest {
    @Test fun roundTripsThroughStorage() {
        val folders = mapOf(3 to LargeFolder("Work", listOf("a", "b")), 7 to LargeFolder("Fun", emptyList()))
        assertEquals(folders, LargeFolderRules.parse(LargeFolderRules.serialize(folders)))
    }

    @Test fun damagedStorageIsEmptyNotFatal() {
        assertEquals(emptyMap<Int, LargeFolder>(), LargeFolderRules.parse(null))
        assertEquals(emptyMap<Int, LargeFolder>(), LargeFolderRules.parse("not json"))
        assertEquals(mapOf(2 to LargeFolder("Folder", listOf("x"))), LargeFolderRules.parse("""{"2":{"a":["x","x",""]},"zz":{},"4":5}"""))
    }

    @Test fun toggleAddsRemovesAndRefusesWhenFull() {
        val one = LargeFolderRules.toggle(LargeFolder(), "a")!!
        assertEquals(listOf("a"), one.appIds)
        assertEquals(emptyList<String>(), LargeFolderRules.toggle(one, "a")!!.appIds)
        val full = LargeFolder("F", List(LargeFolderRules.MAX_APPS) { "app$it" })
        assertNull(LargeFolderRules.toggle(full, "extra"))
        assertEquals(LargeFolderRules.MAX_APPS - 1, LargeFolderRules.toggle(full, "app3")!!.appIds.size)
    }

    @Test fun renameIsBounded() {
        assertEquals(LargeFolderRules.MAX_TITLE, LargeFolderRules.rename(LargeFolder(), "x".repeat(100)).title.length)
    }

    @Test fun pruneDropsFoldersWhoseWidgetIsGone() {
        val folders = mapOf(1 to LargeFolder("A"), 2 to LargeFolder("B"))
        assertEquals(setOf(2), LargeFolderRules.prune(folders, setOf(2, 9)).keys)
    }

    @Test fun biggerFacesHoldMoreIcons() {
        val small = LargeFolderRules.capacity(160f, 160f)
        val wide = LargeFolderRules.capacity(330f, 160f)
        val tall = LargeFolderRules.capacity(160f, 330f)
        assertTrue(wide.second > small.second)
        assertTrue(tall.second > small.second)
        assertTrue(small.first >= 1 && small.second >= 1)
        assertEquals(1 to 1, LargeFolderRules.capacity(10f, 10f))
    }

    @Test fun thinFacesGetCompactIconsAndNoTitle() {
        val wide = LargeFolderRules.metrics(165f, 85f)   // 2 x 1
        val tall = LargeFolderRules.metrics(80f, 190f)   // 1 x 2
        val normal = LargeFolderRules.metrics(165f, 190f) // 2 x 2
        assertTrue(!wide.titled && !tall.titled && normal.titled)
        assertTrue(wide.icon < normal.icon)
        assertTrue("2 x 1 holds at least 3 icons", LargeFolderRules.capacity(165f, 85f).second >= 3)
        assertTrue("1 x 2 holds at least 3 icons", LargeFolderRules.capacity(80f, 190f).second >= 3)
    }

    /** Every tile a person can make (1 to 4 columns by 1 to 7 rows, but not one cell), in dp, in the Side Dock layout and the iPhone layout
     *  on a Pixel, and with Icon Size turned down and up. A tile one column wide is an icon wide; one row tall, an icon tall. */
    private fun tiles(): List<Triple<Float, Float, Float>> = buildList {
        for ((cell, gap, row, icon) in listOf(listOf(74f, 7f, 80.5f, 60.5f), listOf(89.5f, 23.5f, 95f, 59.4f), listOf(74f, 7f, 70f, 44f), listOf(89.5f, 12f, 104f, 68f)))
            for (w in 1..4) for (h in 1..7) if (w * h >= 2) add(Triple(if (w == 1) icon else cell * w - gap, row * (h - 1) + icon, icon))
    }

    @Test fun everySizeAndCountIsTiledEvenlyInAStandardIconSize() {
        for ((w, h, home) in tiles()) for (count in 1..LargeFolderRules.MAX_APPS) {
            val face = LargeFolderRules.face(w, h, count, home)
            val at = "$w x $h with $count"
            // One of the standard sizes, never something between.
            assertTrue(at, LargeFolderRules.ICON_SIZES.any { kotlin.math.abs(home * it - face.icon) < .001f })
            // The same space before the first, between neighbours and after the last, across and down: so the margins match on both sides.
            assertEquals(at, w, face.columns * face.icon + (face.columns + 1) * face.gapX, .01f)
            assertEquals(at, h, face.rows * face.icon + (face.rows + 1) * face.gapY, .01f)
            // Neighbours never touch and nothing touches the tile's edge; and no more bare tile than whole icons leave: another column or
            // row of this size would not fit.
            for ((gap, n) in listOf(face.gapX to face.columns, face.gapY to face.rows)) {
                assertTrue(at, gap >= face.icon * LargeFolderRules.GAP - .01f)
                assertTrue(at, gap * (n + 1) < face.icon * (1f + LargeFolderRules.GAP) + face.icon * LargeFolderRules.GAP * (n + 1))
            }
            assertTrue(at, face.icon >= 28f)
        }
    }

    @Test fun appsFillFromTheTopLeadingCornerInReadingOrder() {
        for ((w, h, home) in tiles()) for (count in 1..LargeFolderRules.MAX_APPS) {
            val face = LargeFolderRules.face(w, h, count, home)
            val at = "$w x $h with $count"
            assertEquals(at, minOf(count, face.capacity), face.places)
            // The first app is in the corner, a margin in; each next one is the next place along, then the next row down.
            assertEquals(at, face.gapX, face.x(0), 0f); assertEquals(at, face.gapY, face.y(0), 0f)
            for (i in 1 until face.places) assertTrue(at, if (i % face.columns == 0) face.y(i) > face.y(i - 1) && face.x(i) == face.gapX
                else face.x(i) > face.x(i - 1) && face.y(i) == face.y(i - 1))
        }
        assertEquals(0, LargeFolderRules.face(142f, 142f, 0, 60f).places)
    }

    @Test fun iconsAreTheLargestSizeThatShowsEveryAppAndNeverGrowAsAppsAreAdded() {
        for ((w, h, home) in tiles()) {
            val sizes = LargeFolderRules.ICON_SIZES.mapNotNull { LargeFolderRules.tiling(w, h, home * it) }
            var last = Float.MAX_VALUE
            for (count in 1..LargeFolderRules.MAX_APPS) {
                val face = LargeFolderRules.face(w, h, count, home)
                val at = "$w x $h with $count"
                assertTrue(at, face.icon <= last); last = face.icon
                // No larger standard size would have shown as many of the apps.
                sizes.filter { it.icon > face.icon + .001f }.forEach { assertTrue(at, minOf(count, it.capacity) < minOf(count, face.capacity)) }
                // Every app has an icon while any size holds them all; past that, the last place is the cluster of the rest.
                val most = sizes.maxOf { it.capacity }
                assertEquals(at, count > most && most > 1, face.overflow)
                assertEquals(at, if (face.overflow) most - 1 else minOf(count, most), face.apps)
            }
            // An icon does not move while the size holds: the tiling for a size is the tile's, whatever the count.
            val one = LargeFolderRules.face(w, h, 1, home)
            assertEquals("$w x $h", one, LargeFolderRules.face(w, h, one.capacity, home).copy(places = 1))
        }
    }

    @Test fun aThinTileKeepsTheLookItHad() {
        // A 2 by 1 folder beside the Side Dock (142 by 60 dp): two icons three quarters of its height, the same space before, between and after.
        val two = LargeFolderRules.face(142f, 60f, 2, 60f)
        assertEquals(2 to 1, two.columns to two.rows)
        assertEquals(45f, two.icon, .001f)
        assertEquals((142f - 90f) / 3f, two.gapX, .001f); assertEquals(7.5f, two.gapY, .001f)
        // Three to five apps: one icon and the cluster of the rest, as before.
        for (count in 3..5) LargeFolderRules.face(142f, 60f, count, 60f).let { assertTrue(it.overflow); assertEquals(1, it.apps); assertEquals(two.icon, it.icon, 0f) }
        // 1 by 2 is the same, turned.
        val tall = LargeFolderRules.face(60f, 142f, 2, 60f)
        assertEquals(1 to 2, tall.columns to tall.rows); assertEquals(two.gapX, tall.gapY, .001f); assertEquals(two.icon, tall.icon, 0f)
        // A 3 by 1 row has four across and a 4 by 1 five, before they cluster.
        assertEquals(4, LargeFolderRules.face(216f, 60f, 4, 60f).columns)
        assertEquals(5, LargeFolderRules.face(290f, 60f, 5, 60f).columns)
        assertTrue(LargeFolderRules.face(290f, 60f, 6, 60f).overflow)
    }

    @Test fun besideTheSideDockATileHasAPlaceForEachCellAtHomesIconSize() {
        // Measured on a Pixel 10a: cells there are 74 by 80.5 dp and icons 60.5, so a tile is 141, 215 or 291 dp wide. A tile two cells wide
        // used to get one column, three cells two and four cells three, because one more icon missed fitting by a hair; and the icons were
        // pushed out to the tile's edges with wide gaps between.
        fun tile(w: Int, h: Int, count: Int) = LargeFolderRules.face(74f * w - 7f, 80.5f * (h - 1) + 60.5f, count, 60.5f)
        for (w in 2..4) for (h in 2..7) tile(w, h, 1).let { face ->
            assertEquals("$w x $h", 60.5f, face.icon, 0f)
            assertEquals("$w x $h", w, face.columns); assertTrue("$w x $h", face.rows >= h)
            assertTrue("$w x $h", face.gapX in 5f..13f)
        }
        // And a dp or two either way (Icon Size, another screen) does not cost a column.
        for (d in listOf(-3f, 3f)) assertEquals(2, LargeFolderRules.face(141f + d, 141f + d, 1, 60.5f).columns)
        // 2 by 2: four of Home's icons; a fifth app does not shrink them (no smaller size fits more), it clusters.
        assertTrue(tile(2, 2, 5).let { it.icon == 60.5f && it.overflow && it.apps == 3 })
        // 3 by 3: nine at Home's size; ten to sixteen step down to the smallest size, four by four.
        assertEquals(9, tile(3, 3, 9).let { assertEquals(60.5f, it.icon, 0f); it.capacity })
        assertEquals(4 to 4, tile(3, 3, 10).let { assertEquals(60.5f * .75f, it.icon, .001f); it.columns to it.rows })
        // 4 by 4: sixteen at Home's size; a seventeenth steps the icons down a size so all seventeen still have a place.
        assertEquals(60.5f, tile(4, 4, 16).icon, 0f)
        assertTrue(tile(4, 4, 17).let { it.icon < 60.5f && !it.overflow && it.apps == 17 })
        assertEquals(60.5f * .75f, tile(4, 4, 24).let { assertTrue(!it.overflow); it.icon }, .001f)
        // Two folders as wide as each other have the same columns however tall, and as tall as each other the same rows however wide.
        // (A tile one row tall is the exception: its icons are the smallest size, so more of them fit across.)
        for (w in 2..4) assertEquals("$w wide", 1, (2..7).map { tile(w, it, 1).columns }.distinct().size)
        for (h in 2..7) assertEquals("$h tall", 1, (2..4).map { tile(it, h, 1).rows }.distinct().size)
    }

    @Test fun onTheIPhoneLayoutTheBiggerCellsHoldMoreIcons() {
        // Measured on a Pixel 10a: tiles 155.5, 244.5 and 334.5 dp wide, icons 59.4. Tiled with Home's icons close together, a tile four
        // cells wide holds five across; they used to be four, a margin in from each edge with 30 dp between.
        assertEquals(2, LargeFolderRules.face(155.5f, 145f, 1, 59.4f).columns)
        assertEquals(3, LargeFolderRules.face(244.5f, 242f, 1, 59.4f).columns)
        val four = LargeFolderRules.face(334.5f, 348.6f, 1, 59.4f)
        assertEquals(5 to 5, four.columns to four.rows); assertEquals(59.4f, four.icon, 0f)
        assertTrue(four.gapX < 10f && four.gapY < 10f)
        // However tall: a 4 by 7 there once came out four across beside a 4 by 6 that was five.
        for (h in 2..7) assertEquals("4 x $h", 5, LargeFolderRules.face(334.5f, 59.4f + 97f * (h - 1), 1, 59.4f).columns)
    }

    @Test fun aLargeFolderHasAWidgetsCornerAndAThinOneAnIcons() {
        // Two cells each way: the widget's corner, so a folder beside a widget is the same tile.
        assertEquals(com.jake.duolauncher.appearance.Corner.WIDGET_DP, LargeFolderRules.cornerDp(155f, 155f), 0f)
        // One icon tall: an icon's corner for that height, as a small folder's tile has.
        assertEquals(59f * com.jake.duolauncher.appearance.Corner.ICON_FRACTION, LargeFolderRules.cornerDp(155f, 59f), .001f)
        assertEquals(LargeFolderRules.cornerDp(155f, 59f), LargeFolderRules.cornerDp(59f, 155f), 0f)
    }
}
