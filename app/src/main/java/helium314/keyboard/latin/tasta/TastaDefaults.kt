// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta

import android.content.Context
import androidx.core.content.edit
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.prefs

/**
 * Romanian messages mix in English all the time, so the Romanian keyboard types both languages
 * (multilingual typing with English as the second language), like Gboard with both selected.
 * Done once, the first time a Romanian keyboard is enabled; the user can change it afterwards
 * (Languages & Layouts -> Română -> Languages with dictionaries).
 */
object TastaDefaults {
    private const val PREF_RO_EN_DONE = "tasta_ro_en_default_done"

    fun apply(context: Context) {
        val prefs = context.prefs()
        if (prefs.getBoolean(PREF_RO_EN_DONE, false)) return
        val romanian = SubtypeSettings.getEnabledSubtypes(true).filter { it.locale().language == "ro" }
        if (romanian.isEmpty()) return // try again when Romanian is enabled
        for (subtype in romanian) {
            val from = subtype.toSettingsSubtype()
            if (from.hasExtraValueOf(ExtraValue.SECONDARY_LOCALES)) continue
            val to = from.with(ExtraValue.SECONDARY_LOCALES, "en-US") // plain "en" picks the British dictionary
            SubtypeUtilsAdditional.changeAdditionalSubtype(from, to, context)
            // a keyboard enabled by default (from the system language) is not stored yet: enable the new one
            if (to.toEnabledSubtype() == null) SubtypeSettings.addEnabledSubtype(prefs, to.toAdditionalSubtype())
            Log.i("TastaDefaults", "Romanian keyboard now types English too: $to")
        }
        prefs.edit { putBoolean(PREF_RO_EN_DONE, true) }
    }
}
