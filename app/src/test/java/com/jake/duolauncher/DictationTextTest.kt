package com.jake.duolauncher

import com.jake.duolauncher.keyboard.DictationText
import org.junit.Assert.assertEquals
import org.junit.Test

class DictationTextTest {
    @Test fun anEmptyFieldTakesTheWordsAsSpoken() = assertEquals("Meet me at noon.", DictationText.fit("", " Meet me at noon. "))
    @Test fun afterASentenceASpaceAndTheCapitalStay() = assertEquals(" Meet me at noon.", DictationText.fit("Hello.", "Meet me at noon."))
    @Test fun afterASpaceNoSecondSpace() = assertEquals("Meet me.", DictationText.fit("Hello. ", "Meet me."))
    @Test fun midSentenceTheFirstLetterIsSmall() = assertEquals(" and bring the keys.", DictationText.fit("Come over", "And bring the keys."))
    @Test fun midSentenceAfterASpace() = assertEquals("and bring the keys.", DictationText.fit("Come over, ", "And bring the keys."))
    @Test fun iKeepsItsCapital() { assertEquals(" I think so.", DictationText.fit("Well", "I think so.")); assertEquals(" I'm sure.", DictationText.fit("Well", "I'm sure.")) }
    @Test fun capitalsKeepTheirs() = assertEquals(" NASA called.", DictationText.fit("Today", "NASA called."))
    @Test fun aNewLineStartsASentence() = assertEquals("Milk.", DictationText.fit("Eggs\n", "Milk."))
    @Test fun noSpaceAfterAnOpeningBracket() = assertEquals("see below.", DictationText.fit("Note (", "See below."))
    @Test fun nothingSaidIsNothing() = assertEquals("", DictationText.fit("Hello", "   "))
    @Test fun runsOfSpaceBecomeOne() = assertEquals("One two.", DictationText.fit("", "One   two."))
    @Test fun aPrivateFieldSendsNoContext() = assertEquals("", DictationText.contextFor("my secret", learnable = false))
    @Test fun contextIsCapped() = assertEquals(DictationText.MAX_BEFORE, DictationText.contextFor("x".repeat(500), learnable = true).length)
}
