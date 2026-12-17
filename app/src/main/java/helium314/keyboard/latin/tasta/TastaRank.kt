// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta

import java.util.Locale

/**
 * Re-ranks the decoder's top corrections with what people actually get wrong on a phone keyboard.
 * Tuned on a typing benchmark (Tatoeba sentences, Romanian and English, typed with simulated thumb
 * noise; see PLAN.md), keeping false corrections at or below the old level:
 * - a doubled letter (cuu -> cu) or two swapped letters (ovr -> vor) point straight at the word,
 * - diacritics the user typed on purpose are kept (câd -> când, not cad),
 * - rare dictionary forms that only add diacritics (farte -> fârte) are never a target (foarte wins),
 * - a word capitalized by hand mid-sentence is probably a name: it needs a clearly better match,
 * - capitals the user did not type are not added: no acronyms (cnd -> CND), and a proper noun
 *   (Maine) loses to a lowercase word that fits about as well (mâine).
 */
object TastaRank {
    const val DIACRITIC_DROP_PENALTY = 0.3f
    const val JUNK_VARIANT_FREQUENCY = 60
    const val SHAPE_BONUS = 0.2f
    /** threshold factor for words capitalized by hand in the middle of a sentence (Tom, Layla) */
    const val NAME_THRESHOLD_FACTOR = 1.33f
    const val CANDIDATES = 5
    /** a capitalized candidate (proper noun) when the user typed plain lowercase */
    const val CASE_PENALTY = 0.3f

    /** an acronym: at least two letters, all of them capitals (CND, IT, OK) */
    @JvmStatic
    fun isAcronym(w: String) = w.count { it.isLetter() } >= 2 && w.none { it.isLowerCase() }

    /** [word] starts with a capital that [typed] does not have */
    @JvmStatic
    fun addsCapital(typed: String, word: String) =
        word.isNotEmpty() && typed.isNotEmpty() && word[0].isUpperCase() && !typed[0].isUpperCase()

    private val DIACRITICS = "ăâîșțşţ".toSet()

    private fun diacritics(w: String) = w.lowercase(Locale.ROOT).filter { it in DIACRITICS }.groupingBy { it }.eachCount()

    /** [word] lacks a diacritic letter that the user typed */
    @JvmStatic
    fun dropsTypedDiacritics(typed: String, word: String): Boolean {
        val have = diacritics(word)
        return diacritics(typed).any { (c, n) -> (have[c] ?: 0) < n }
    }

    /** [word] is [typed] with one letter of a doubled pair removed (cuu -> cu) */
    @JvmStatic
    fun isCollapsedDouble(typed: String, word: String): Boolean {
        val t = typed.lowercase(Locale.ROOT)
        val w = word.lowercase(Locale.ROOT)
        if (t.length != w.length + 1) return false
        for (i in 0 until t.length - 1)
            if (t[i] == t[i + 1] && t.removeRange(i, i + 1) == w) return true
        return false
    }

    /** [word] is [typed] with two neighbouring letters swapped (ovr -> vor) */
    @JvmStatic
    fun isTransposition(typed: String, word: String): Boolean {
        val t = typed.lowercase(Locale.ROOT)
        val w = word.lowercase(Locale.ROOT)
        if (t.length != w.length || t == w) return false
        val diff = t.indices.filter { t[it] != w[it] }
        return diff.size == 2 && diff[1] == diff[0] + 1 && t[diff[0]] == w[diff[1]] && t[diff[1]] == w[diff[0]]
    }

    /**
     * Score of a correction candidate, on the scale of the decoder's normalized score ([normalized]).
     * [frequency] is the main dictionary frequency of the word (0..255, -1 if unknown).
     */
    @JvmStatic
    fun score(typed: String, word: String, normalized: Float, frequency: Int, plainLowercase: Boolean = false): Float {
        if (TastaText.strip(word) == TastaText.strip(typed) && frequency in 0 until JUNK_VARIANT_FREQUENCY)
            return -9f // a rare spelling that only adds diacritics: never a correction target
        if (isAcronym(word) && !isAcronym(typed)) return -9f // only when typed in capitals
        var s = normalized
        if (plainLowercase && addsCapital(typed, word)) s -= CASE_PENALTY
        if (dropsTypedDiacritics(typed, word)) s -= DIACRITIC_DROP_PENALTY
        if (isCollapsedDouble(typed, word) || isTransposition(typed, word)) s += SHAPE_BONUS
        return s
    }
}
