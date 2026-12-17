// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TastaRankTest {
    @Test
    fun typoShapes() {
        assertTrue(TastaRank.isCollapsedDouble("cuu", "cu"))
        assertTrue(TastaRank.isCollapsedDouble("Nuu", "nu"))
        assertFalse(TastaRank.isCollapsedDouble("cui", "cu"))
        assertTrue(TastaRank.isTransposition("ovr", "vor"))
        assertTrue(TastaRank.isTransposition("dcue", "duce"))
        assertFalse(TastaRank.isTransposition("vor", "vor"))
        assertFalse(TastaRank.isTransposition("abcd", "badc"))
    }

    @Test
    fun typedDiacriticsAreKept() {
        assertTrue(TastaRank.dropsTypedDiacritics("câd", "cad"))
        assertFalse(TastaRank.dropsTypedDiacritics("câd", "când"))
        assertFalse(TastaRank.dropsTypedDiacritics("cad", "câd"))
    }

    @Test
    fun scoring() {
        // farte: the rare variant fârte must lose to foarte even with a higher decoder score
        assertTrue(TastaRank.score("farte", "fârte", 1.37f, 1) < TastaRank.score("farte", "foarte", 0.37f, 164))
        // câd: când (keeps â) beats cad (drops it)
        assertTrue(TastaRank.score("câd", "când", 0.24f, 164) > TastaRank.score("câd", "cad", 0.53f, 117))
        // cuu: cu (doubled letter) beats cui
        assertTrue(TastaRank.score("cuu", "cu", 0.18f, 191) > TastaRank.score("cuu", "cui", 0.22f, 130))
    }

    @Test
    fun capitalsTheUserDidNotType() {
        assertTrue(TastaRank.isAcronym("CND"))
        assertTrue(TastaRank.isAcronym("IT"))
        assertFalse(TastaRank.isAcronym("It"))
        assertFalse(TastaRank.isAcronym("I"))
        assertTrue(TastaRank.score("cnd", "CND", 1.01f, -1) < 0f)
        assertTrue(TastaRank.score("CND", "CND", 1.01f, -1) > 0f)
        // maine: mâine beats the proper noun Maine when typed in lowercase
        assertTrue(TastaRank.score("maine", "mâine", 1.40f, 150, true) > TastaRank.score("maine", "Maine", 1.60f, -1, true))
        // without the plain-lowercase flag (shift was on) the capital is not penalized
        assertTrue(TastaRank.score("maine", "Maine", 1.60f, -1) > TastaRank.score("maine", "mâine", 1.40f, 150))
    }
}
