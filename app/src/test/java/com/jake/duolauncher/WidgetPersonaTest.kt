package com.jake.duolauncher

import com.jake.duolauncher.appearance.DisplayFace
import com.jake.duolauncher.widgets.AccentChoice
import com.jake.duolauncher.widgets.PersonaPalette
import com.jake.duolauncher.widgets.WidgetPersona
import com.jake.duolauncher.widgets.WidgetPersonaCodec
import com.jake.duolauncher.widgets.WidgetPersonas
import com.jake.duolauncher.widgets.WidgetTypefaces
import com.jake.duolauncher.widgets.UnoWidgets
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetTypefacesTest {
    @After fun restore() { WidgetTypefaces.displayAvailable = { com.jake.duolauncher.appearance.DisplayFonts.resolve(it) == it } }

    @Test fun keysAreUniqueShortAndSafe() {
        val keys = WidgetTypefaces.all.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(keys.all { Regex("[a-z0-9_]{1,24}").matches(it) })
    }

    @Test fun everyBundledFaceListsItsAxesWithSaneRanges() {
        val bundled = WidgetTypefaces.all.filter { it.res != null }
        assertEquals(7, bundled.size)
        bundled.forEach { face ->
            assertTrue(face.key, face.axes.isNotEmpty())
            face.axes.forEach { assertTrue("${face.key} ${it.tag}", it.min < it.max && it.default in it.min..it.max && it.step > 0f) }
        }
        // The system's Roboto Flex faces keep their fixed settings.
        assertTrue(WidgetTypefaces.all.first { it.key == "chunky" }.axes.isEmpty())
    }

    @Test fun everyAxisIsSetClampedAndUnknownTagsAreIgnored() {
        val flex = WidgetTypefaces.all.first { it.key == "gsflex" }
        val values = WidgetTypefaces.axisValues(flex, mapOf("wght" to 5000f, "wdth" to -3f, "XXXX" to 9f))
        assertEquals(listOf("wght", "wdth", "ROND"), values.keys.toList())
        assertEquals(1000f, values["wght"])
        assertEquals(25f, values["wdth"])
        assertEquals(0f, values["ROND"])   // not stored: the axis's default
        assertEquals("'wght' 1000, 'wdth' 25, 'ROND' 0", WidgetTypefaces.variationString(flex, mapOf("wght" to 5000f, "wdth" to -3f)))
    }

    @Test fun valuesSnapToTheAxisStep() {
        val fraunces = WidgetTypefaces.all.first { it.key == "fraunces" }
        val values = WidgetTypefaces.axisValues(fraunces, mapOf("wght" to 653f, "WONK" to .4f, "SOFT" to Float.NaN))
        assertEquals(650f, values["wght"])
        assertEquals(0f, values["WONK"])
        assertEquals(50f, values["SOFT"])
        // Two slider positions in the same step share one memoised font.
        assertEquals(WidgetTypefaces.memoKey(fraunces, mapOf("wght" to 651f)), WidgetTypefaces.memoKey(fraunces, mapOf("wght" to 649f)))
    }

    @Test fun unknownOrMissingFacesFallBack() {
        assertNull(WidgetTypefaces.find("nope"))
        assertEquals(WidgetTypefaces.DEFAULT, WidgetTypefaces.resolve("nope"))
        assertEquals(WidgetTypefaces.DEFAULT, WidgetTypefaces.resolve(null))
        WidgetTypefaces.displayAvailable = { it != DisplayFace.SCRIPT }
        assertNull(WidgetTypefaces.find("script"))
        assertFalse(WidgetTypefaces.available().any { it.key == "script" })
        assertTrue(WidgetTypefaces.available().any { it.key == "kablammo" })
        assertEquals("kablammo", WidgetTypefaces.resolve("kablammo").key)
    }

    @Test fun declaredWeightFollowsTheWeightAxis() {
        val doto = WidgetTypefaces.all.first { it.key == "doto" }
        assertEquals(700, WidgetTypefaces.declaredWeight(doto, WidgetTypefaces.axisValues(doto, emptyMap())).weight)
        assertEquals(300, WidgetTypefaces.declaredWeight(doto, WidgetTypefaces.axisValues(doto, mapOf("wght" to 300f))).weight)
    }
}

class WidgetPersonaTest {
    @Test fun aDefaultPersonaStoresNothing() {
        assertEquals("", WidgetPersonaCodec.encode(WidgetPersona.DEFAULT))
        assertEquals(WidgetPersona.DEFAULT, WidgetPersonaCodec.decode(""))
        assertEquals(WidgetPersona.DEFAULT, WidgetPersonaCodec.decode(null))
    }

    @Test fun aPersonaRoundTrips() {
        val p = WidgetPersona("fraunces", mapOf("wght" to 650f, "SOFT" to 12.5f), AccentChoice.MaterialYou(2), showTitle = false, lively = false)
        val raw = WidgetPersonaCodec.encode(p)
        assertEquals("f=fraunces;a=SOFT:12.5,wght:650;c=my2;t=0;l=0", raw)
        assertEquals(p, WidgetPersonaCodec.decode(raw))
        listOf(AccentChoice.Default, AccentChoice.Wallpaper, AccentChoice.MaterialYou(1), AccentChoice.MaterialYou(3), AccentChoice.Swatch("rose")).forEach {
            assertEquals(it, WidgetPersonaCodec.decode(WidgetPersonaCodec.encode(WidgetPersona(accent = it))).accent)
        }
    }

    @Test fun damagedValuesFallBackFieldByField() {
        val p = WidgetPersonaCodec.decode("f=Bad Key;a=wght:abc,TOOLONG:3,wdth:80;c=my9;t=1;zz=1;garbage")
        assertNull(p.typeface)
        // Axes mean nothing without a typeface.
        assertTrue(p.axes.isEmpty())
        assertEquals(AccentChoice.Default, p.accent)
        assertTrue(p.showTitle && p.lively)
        assertEquals(mapOf("wdth" to 80f), WidgetPersonaCodec.decode("f=gsflex;a=wght:abc,TOOLONG:3,wdth:80").axes)
        assertEquals(AccentChoice.Default, WidgetPersonaCodec.accentOf("no-such-swatch"))
        // An unknown typeface key is kept (a newer version's), and the drawing falls back.
        assertEquals("future_face", WidgetPersonaCodec.decode("f=future_face").typeface)
    }

    @Test fun anAxisAtItsDefaultIsNotStored() {
        val flex = WidgetTypefaces.all.first { it.key == "gsflex" }
        val p = WidgetPersona("gsflex").withAxis(flex, "wght", 800f)
        assertEquals(mapOf("wght" to 800f), p.axes)
        assertTrue(p.withAxis(flex, "wght", 600f).axes.isEmpty())
        assertEquals(p, p.withAxis(flex, "NOPE", 3f))
    }

    @Test fun theStoredValueFitsABackup() {
        val longest = WidgetPersona("gsflex", mapOf("wght" to 999f, "wdth" to 151f, "ROND" to 100f), AccentChoice.Swatch("tangerine"), false, false)
        assertTrue(WidgetPersonaCodec.encode(longest).length < 2_000)
        assertTrue(Regex("[A-Za-z0-9_]{1,48}").matches("123_${WidgetPersonas.FIELD}"))
    }

    @Test fun paletteKeysAreUniqueAndNeverCollideWithOtherCodes() {
        val keys = PersonaPalette.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(keys.none { it == "wall" || it.startsWith("my") })
        assertEquals(12, keys.size)
    }

    @Test fun clockAndDateWidgetsKeepTheirData() {
        assertTrue(WidgetPersonas.keepsData(CLOCK_WIDGET))
        assertTrue(WidgetPersonas.keepsData(DATE_WIDGET))
        assertTrue(WidgetPersonas.keepsData(UnoWidgets.BATTERY))
        assertFalse(WidgetPersonas.keepsData(FOLDER_WIDGET))
        assertFalse(WidgetPersonas.keepsData(EMPTY_WIDGET))
        assertFalse(WidgetPersonas.keepsData(NEEDS_BINDING_WIDGET))
        assertFalse(WidgetPersonas.keepsData(42))
    }

    @Test fun aPersonaTypefaceChangesTheFigures() {
        val size = androidx.compose.ui.unit.TextUnit(40f, androidx.compose.ui.unit.TextUnitType.Sp)
        val style = com.jake.duolauncher.widgets.WidgetType.numberStyle(size, WidgetPersona("doto", mapOf("wght" to 400f)))
        assertEquals(400, style.fontWeight?.weight)
        assertEquals(androidx.compose.ui.text.font.FontSynthesis.None, style.fontSynthesis)
        assertEquals("tnum", style.fontFeatureSettings)
        assertEquals(size, style.fontSize)
        // An unknown face keeps the launcher's own figures.
        assertEquals(com.jake.duolauncher.widgets.WidgetType.numberStyle(size), com.jake.duolauncher.widgets.WidgetType.numberStyle(size, WidgetPersona("future_face")))
    }
}
