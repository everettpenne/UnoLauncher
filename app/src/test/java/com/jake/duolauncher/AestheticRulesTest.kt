package com.jake.duolauncher

import androidx.compose.ui.graphics.Color
import com.jake.duolauncher.appearance.Aesthetic
import com.jake.duolauncher.appearance.AestheticRules
import com.jake.duolauncher.appearance.GlassKind
import com.jake.duolauncher.appearance.SurfaceMaterial
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one look every surface takes its material from. */
class AestheticRulesTest {
    private fun m(a: Aesthetic, kind: GlassKind, glass: Boolean = true, hyper: Boolean = true) = AestheticRules.material(a, kind, glass, hyper)

    @Test fun standardIsCardsForPanelsAndClearGlassForHomesChrome() {
        assertEquals(SurfaceMaterial.CARD, m(Aesthetic.STANDARD, GlassKind.REGULAR))
        assertEquals(SurfaceMaterial.CLEAR_GLASS, m(Aesthetic.STANDARD, GlassKind.CLEAR))
    }

    @Test fun frostedIsFrostedEverywhere() {
        assertEquals(SurfaceMaterial.FROSTED_GLASS, m(Aesthetic.FROSTED, GlassKind.REGULAR))
        assertEquals(SurfaceMaterial.FROSTED_GLASS, m(Aesthetic.FROSTED, GlassKind.CLEAR))
    }

    @Test fun hyperIsHyperEverywhereAndFrostedWhereItCannotBe() {
        assertEquals(SurfaceMaterial.HYPER, m(Aesthetic.HYPER, GlassKind.REGULAR))
        assertEquals(SurfaceMaterial.HYPER, m(Aesthetic.HYPER, GlassKind.CLEAR))
        assertEquals(SurfaceMaterial.FROSTED_GLASS, m(Aesthetic.HYPER, GlassKind.REGULAR, hyper = false))
    }

    @Test fun reduceTransparencyMakesEverythingACard() {
        for (a in Aesthetic.entries) for (k in GlassKind.entries) assertEquals(SurfaceMaterial.CARD, m(a, k, glass = false))
    }

    @Test fun eachLookHasItsWidgetTile() {
        assertEquals(WidgetStyle.CARD, AestheticRules.widgetStyle(Aesthetic.STANDARD, true))
        assertEquals(WidgetStyle.FROSTED, AestheticRules.widgetStyle(Aesthetic.FROSTED, true))
        assertEquals(WidgetStyle.HYPER, AestheticRules.widgetStyle(Aesthetic.HYPER, true))
        assertEquals(WidgetStyle.FROSTED, AestheticRules.widgetStyle(Aesthetic.HYPER, false))
    }

    @Test fun hyperGlassMovesIconsInAndOutButKeepsOtherStyles() {
        assertEquals(IconStyle.HYPER_COLOR, AestheticRules.iconStyle(Aesthetic.HYPER, IconStyle.ORIGINAL))
        assertEquals(IconStyle.HYPER_LIGHT, AestheticRules.iconStyle(Aesthetic.HYPER, IconStyle.HYPER_LIGHT))
        assertEquals(IconStyle.ORIGINAL, AestheticRules.iconStyle(Aesthetic.STANDARD, IconStyle.HYPER_LIGHT))
        assertEquals(IconStyle.THEMED, AestheticRules.iconStyle(Aesthetic.FROSTED, IconStyle.THEMED))
    }

    @Test fun updatingTakesTheLookClosestToTheOldSwitches() {
        assertEquals(Aesthetic.HYPER, AestheticRules.migrate(null, hyperCards = true, clearGlass = true))
        assertEquals(Aesthetic.FROSTED, AestheticRules.migrate(null, hyperCards = false, clearGlass = false))
        assertEquals(Aesthetic.STANDARD, AestheticRules.migrate(null, hyperCards = false, clearGlass = true))
        assertEquals(Aesthetic.FROSTED, AestheticRules.migrate("FROSTED", hyperCards = true, clearGlass = true))
    }

    @Test fun aPanelDarkByDesignKeepsItsColourAsACard() {
        val folder = Color(0xFF1F2024)
        assertEquals(folder, AestheticRules.cardFill(folder, dark = false))
        assertEquals(AestheticRules.cardColor(false), AestheticRules.cardFill(Color.White.copy(alpha = .4f), dark = false))
        assertEquals(AestheticRules.cardColor(true), AestheticRules.cardFill(folder, dark = true))
    }

    @Test fun platesAreWhiteOnCardsAndFaintOnHyper() {
        assertEquals(Color.White, AestheticRules.plateColor(SurfaceMaterial.CARD, dark = false))
        assert(AestheticRules.plateColor(SurfaceMaterial.HYPER, dark = false).alpha < AestheticRules.plateColor(SurfaceMaterial.FROSTED_GLASS, dark = false).alpha)
    }
}
