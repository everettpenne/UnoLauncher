package com.jake.duolauncher

import com.jake.duolauncher.widgets.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The widget families (widgets/WidgetFamilies.kt): who belongs where, what the picker lists, and switching a face in place. */
class WidgetFamiliesTest {
    private val members = WidgetFamilies.all.flatMap { it.ids }

    @Test fun everyMemberBelongsToExactlyOneFamily() {
        assertEquals("a widget is in two families: $members", members.size, members.toSet().size)
        members.forEach { id -> assertEquals(1, WidgetFamilies.all.count { id in it.ids }) }
    }

    @Test fun everyMemberIsARealWidgetThatKeepsItsData() {
        val registered = UnoWidgets.all.map { it.id }.toSet() + CLOCK_WIDGET + DATE_WIDGET
        members.forEach { id ->
            assertTrue("$id is not a widget", id in registered)
            assertTrue(isBuiltinWidgetId(id))
            // Its slot's data survives Home's prune whichever face it shows, the legacy Clock and Date as much as the library's.
            assertTrue(WidgetPersonas.keepsData(id))
        }
    }

    @Test fun leadersAreTheFamiliesFirstFaces() {
        assertEquals(mapOf("Clock" to CLOCK_WIDGET, "Calendar" to DATE_WIDGET, "Battery" to UnoWidgets.BATTERY, "Notes" to UnoWidgets.NOTE,
            "Tracker" to UnoWidgets.COUNTER, "Sky" to UnoWidgets.SUN, "Timer" to UnoWidgets.TIMERS),
            WidgetFamilies.all.associate { it.name to it.leader })
        assertEquals(CLOCK_WIDGET, WidgetFamilies.leader(UnoWidgets.LOCK_CLOCK))
        assertEquals(UnoWidgets.DICE, WidgetFamilies.leader(UnoWidgets.DICE))
        assertEquals(listOf(DATE_WIDGET, UnoWidgets.MONTH, UnoWidgets.YEAR_DOTS, UnoWidgets.PROGRESS), WidgetFamilies.faces(UnoWidgets.PROGRESS).map { it.id })
        assertTrue(WidgetFamilies.faces(UnoWidgets.COUNTDOWN).isEmpty())
    }

    @Test fun sameFamily() {
        assertTrue(WidgetFamilies.sameFamily(CLOCK_WIDGET, UnoWidgets.ANALOG_CLOCK))
        assertTrue(WidgetFamilies.sameFamily(UnoWidgets.LOCK_CLOCK, UnoWidgets.LOCK_CLOCK))
        assertTrue(WidgetFamilies.sameFamily(UnoWidgets.HABIT, UnoWidgets.WATER))
        assertFalse(WidgetFamilies.sameFamily(CLOCK_WIDGET, DATE_WIDGET))
        assertFalse(WidgetFamilies.sameFamily(UnoWidgets.BATTERY, UnoWidgets.STORAGE))
        assertFalse(WidgetFamilies.sameFamily(UnoWidgets.DICE, UnoWidgets.DICE))
        assertFalse(WidgetFamilies.sameFamily(42, 42))
    }

    @Test fun namesAndFacesMatchTheirStrings() {
        val xml = File(listOf(File("src/main/res/values/strings.xml"), File("app/src/main/res/values/strings.xml")).first { it.exists() }.path).readText()
        val strings = Regex("""<string name="([^"]+)">([^<]*)</string>""").findAll(xml).associate { it.groupValues[1] to it.groupValues[2] }
        val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        fun text(res: Int) = strings[names[res]]
        WidgetFamilies.all.forEach { family ->
            assertEquals(family.name, text(family.nameRes))
            assertTrue("${family.name} needs a blurb", !text(family.blurbRes).isNullOrBlank())
            family.faces.forEach { assertEquals(it.name, text(it.nameRes)) }
        }
        assertEquals(listOf("Clock", "Calendar", "Battery", "Notes", "Tracker", "Sky", "Timer"), WidgetFamilies.all.map { it.name })
    }

    @Test fun aFamilyMemberIsNamedByItsFamilyWithItsFace() {
        assertEquals("Clock", WidgetNames.builtIn(UnoWidgets.ANALOG_CLOCK))
        assertEquals("Analog", WidgetNames.face(UnoWidgets.ANALOG_CLOCK))
        assertEquals("Calendar · Progress", WidgetNames.withFace(UnoWidgets.PROGRESS))
        assertEquals("Sky", WidgetNames.builtIn(UnoWidgets.MOON))
        assertEquals("Countdown", WidgetNames.withFace(UnoWidgets.COUNTDOWN))
        assertNull(WidgetNames.face(UnoWidgets.COUNTDOWN))
    }

    @Test fun thePickerListsEachFamilyOnceAndOneLargeFolder() {
        val ids = UnoPickerRules.ids()
        assertEquals(ids.size, ids.toSet().size)
        WidgetFamilies.all.forEach { family ->
            assertTrue(family.leader in ids)
            family.ids.drop(1).forEach { assertFalse("$it is a face of ${family.name}", it in ids); assertTrue(WidgetFamilies.hiddenFromPicker(it)) }
        }
        assertTrue(FOLDER_WIDGET in ids)
        assertFalse(INFO_WIDGET in ids || FOLDER_WIDE_PICK in ids || FOLDER_TALL_PICK in ids)
        // Nothing is lost: every registered widget is listed, or is a face of a family that is.
        UnoWidgets.all.forEach { def -> assertTrue("${def.label} can't be found", def.id in ids || WidgetFamilies.leader(def.id) in ids) }
    }

    @Test fun searchingAHiddenFacesNameFindsItsFamily() {
        val label: (Int) -> String? = { UnoWidgets.byId(it)?.label }
        mapOf("analog" to CLOCK_WIDGET, "moon" to UnoWidgets.SUN, "stopwatch" to UnoWidgets.TIMERS, "checklist" to UnoWidgets.NOTE,
            "water" to UnoWidgets.COUNTER, "habit" to UnoWidgets.COUNTER, "month" to DATE_WIDGET, "big type" to CLOCK_WIDGET,
            "lock screen" to CLOCK_WIDGET, "liquid" to UnoWidgets.BATTERY, "year" to DATE_WIDGET, "sunset" to UnoWidgets.SUN).forEach { (query, leader) ->
            val found = UnoPickerRules.ids().filter { id -> WidgetFamilies.searchTerms(id, label).any { it.lowercase().contains(query) } }
            assertTrue("\"$query\" should find $leader, found $found", leader in found)
        }
    }

    private fun layoutWith(vararg placements: WidgetPlacement) = HomeLayout(emptyList(), emptyList(), widgetPlacements = placements.toList())

    @Test fun retypingChangesOnlyTheId() {
        val clock = WidgetPlacement(3, CLOCK_WIDGET, 1, 0, 2, 4, 2)
        val other = WidgetPlacement(4, UnoWidgets.DICE, 1, 0, 0, 2, 2)
        val layout = layoutWith(clock, other)
        val analog = WidgetFamilies.retype(layout, 3, UnoWidgets.ANALOG_CLOCK)!!
        // Same slot, page, place and size (a face keeps the slot's span), the other widget untouched.
        assertEquals(listOf(clock.copy(id = UnoWidgets.ANALOG_CLOCK), other), analog.widgetPlacements)
        // And back to the legacy id, which is a face like the rest.
        assertEquals(layout, WidgetFamilies.retype(analog, 3, CLOCK_WIDGET))
        // Refused: another family, the same face, a widget in no family, an empty slot.
        assertNull(WidgetFamilies.retype(layout, 3, DATE_WIDGET))
        assertNull(WidgetFamilies.retype(layout, 3, CLOCK_WIDGET))
        assertNull(WidgetFamilies.retype(layout, 4, UnoWidgets.STORAGE))
        assertNull(WidgetFamilies.retype(layout, 9, UnoWidgets.ANALOG_CLOCK))
    }

    @Test fun retypingAStackedWidgetKeepsItsSlotAndPage() {
        val note = StackRules.unoCode(UnoWidgets.NOTE, 7)
        val dice = StackRules.unoCode(UnoWidgets.DICE, 8)
        val stacks = mapOf(2 to listOf(55, note, dice))
        val (next, code) = StackRules.retype(stacks, 2, note, UnoWidgets.CHECKLIST)!!
        assertEquals(UnoWidgets.CHECKLIST, StackRules.unoWidgetId(code))
        assertEquals("its saved data stays with it", 7, StackRules.unoSlot(code))
        assertEquals(listOf(55, code, dice), next[2])
        assertEquals(next, StackRules.parse(StackRules.serialize(next)))
        // Back again gives the code it had.
        assertEquals(note, StackRules.retype(next, 2, code, UnoWidgets.NOTE)!!.second)
        // Refused: an app's widget, another family, a member not in this stack, the same face.
        assertNull(StackRules.retype(stacks, 2, 55, UnoWidgets.CHECKLIST))
        assertNull(StackRules.retype(stacks, 2, dice, UnoWidgets.STORAGE))
        assertNull(StackRules.retype(stacks, 3, note, UnoWidgets.CHECKLIST))
        assertNull(StackRules.retype(stacks, 2, note, UnoWidgets.NOTE))
        // Refused when the new code is already in a stack, so a member is never there twice.
        val clash = mapOf(2 to listOf(note), 5 to listOf(StackRules.unoCode(UnoWidgets.CHECKLIST, 7)))
        assertNull(StackRules.retype(clash, 2, note, UnoWidgets.CHECKLIST))
    }
}
