// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta

/**
 * Tuning values for Tasta's suggestion rules, in one place. The defaults are what ships; the debug
 * typing benchmark can change them at run time ([set]) to compare variants without a rebuild.
 */
object TastaTune {
    /** multilingual typing: how much a language that is not being used right now is held back (HeliBoard: 0.15;
     *  Tasta: 0.05, people switch between Romanian and English inside a sentence) */
    @JvmField var localeStep = 0.05f

    /** "name=value,name=value" (debug benchmark only) */
    fun set(spec: String) {
        for (kv in spec.split(',').filter { it.contains('=') }) {
            val (k, v) = kv.split('=', limit = 2)
            val f = TastaTune::class.java.getDeclaredField(k.trim())
            when (f.type) {
                Float::class.javaPrimitiveType -> f.setFloat(null, v.toFloat())
                Int::class.javaPrimitiveType -> f.setInt(null, v.toInt())
                Boolean::class.javaPrimitiveType -> f.setBoolean(null, v.toBoolean())
            }
        }
    }
}
