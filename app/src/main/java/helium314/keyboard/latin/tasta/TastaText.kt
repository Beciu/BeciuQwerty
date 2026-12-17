// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta

import java.text.Normalizer
import java.util.Locale

object TastaText {
    private val combiningMarks = Regex("\\p{Mn}+")

    /** lowercase, without diacritics; also maps cedilla ş/ţ and comma ș/ț to s/t */
    @JvmStatic
    fun strip(word: String): String =
        combiningMarks.replace(Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFD), "")

    /** true if [suggestion] is [typed] with diacritics added or changed (sa -> să, si -> și), case ignored */
    @JvmStatic
    fun isDiacriticVariant(typed: String, suggestion: String): Boolean {
        val t = typed.lowercase(Locale.ROOT)
        val s = suggestion.lowercase(Locale.ROOT)
        return t != s && strip(t) == strip(s)
    }

    /** true if the two words differ only in a final a / ă (Romanian: casa = the house, casă = a house) */
    @JvmStatic
    fun differsOnlyInFinalA(a: String, b: String): Boolean {
        val x = a.lowercase(Locale.ROOT)
        val y = b.lowercase(Locale.ROOT)
        if (x.length != y.length || x.length < 3 || x.dropLast(1) != y.dropLast(1)) return false // sa / să: frequency decides
        return setOf(x.last(), y.last()) == setOf('a', 'ă')
    }

    /** true if [suggestion] is the same word as [typed], spelled with other case, diacritics or apostrophes
     *  (i -> I, ill -> I'll, sa -> să), so replacing it does not change which word the user meant */
    @JvmStatic
    fun isSpellingVariant(typed: String, suggestion: String): Boolean {
        fun letters(w: String) = strip(w).replace("'", "").replace("\u2019", "")
        return typed != suggestion && letters(typed) == letters(suggestion)
    }
}
