// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TastaTextTest {
    @Test
    fun diacriticsMayBeAdded() {
        assertTrue(TastaText.isDiacriticVariant("sa", "să"))
        assertTrue(TastaText.isDiacriticVariant("si", "și"))
        assertTrue(TastaText.isDiacriticVariant("in", "în"))
        assertTrue(TastaText.isDiacriticVariant("Maine", "mâine")) // case is ignored
    }

    @Test
    fun otherWordsAreNotVariants() {
        assertFalse(TastaText.isDiacriticVariant("e", "eu")) // the reason this keyboard exists
        assertFalse(TastaText.isDiacriticVariant("e", "e"))
        assertFalse(TastaText.isDiacriticVariant("ca", "cât")) // different letters, not just diacritics
    }

    @Test
    fun spellingVariantsKeepTheWord() {
        assertTrue(TastaText.isSpellingVariant("i", "I"))
        assertTrue(TastaText.isSpellingVariant("ill", "I'll"))
        assertTrue(TastaText.isSpellingVariant("sa", "să"))
        assertFalse(TastaText.isSpellingVariant("e", "eu"))
        assertFalse(TastaText.isSpellingVariant("e", "e"))
        assertFalse(TastaText.isSpellingVariant("sa", "s-a")) // hyphen forms stay blocked for real words
    }

    @Test
    fun cedillaAndCommaBelowStripTheSame() {
        assertEquals("s", TastaText.strip("ş")) // cedilla U+015F
        assertEquals("s", TastaText.strip("ș")) // comma below U+0219
        assertEquals("t", TastaText.strip("ţ"))
        assertEquals("t", TastaText.strip("ț"))
        assertEquals("maine", TastaText.strip("Mâine"))
    }

    @Test
    fun finalArticleAIsAmbiguous() {
        assertTrue(TastaText.differsOnlyInFinalA("rusa", "rusă"))
        assertTrue(TastaText.differsOnlyInFinalA("Casă", "casa"))
        assertFalse(TastaText.differsOnlyInFinalA("sa", "să")) // short words: frequency decides
        assertFalse(TastaText.differsOnlyInFinalA("si", "și"))
        assertFalse(TastaText.differsOnlyInFinalA("mama", "mamăă")) // different length
        assertFalse(TastaText.differsOnlyInFinalA("tara", "țară")) // more than the last letter
    }
}
