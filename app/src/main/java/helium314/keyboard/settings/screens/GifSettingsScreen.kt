// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.tasta.gif.GifApi
import helium314.keyboard.latin.tasta.gif.GifSender
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.TextInputDialog
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.preferences.Preference

private const val KEY_GET_KLIPY_KEY = "tasta_gif_get_key"

@Composable
fun GifSettingsScreen(onClickBack: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0) Log.v("irrelevant", "trigger recomposition on preference change")
    val provider = prefs.getString(GifApi.PREF_PROVIDER, GifApi.Provider.KLIPY.name)
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.gif),
        settings = listOf(
            R.string.tasta_gif_settings_about,
            GifApi.PREF_PROVIDER,
            if (provider == GifApi.Provider.GIPHY.name) GifApi.PREF_GIPHY_KEY else GifApi.PREF_KLIPY_KEY,
            KEY_GET_KLIPY_KEY,
            GifApi.PREF_CONTENT_FILTER,
            GifSender.PREF_FALLBACK,
        )
    )
}

@Composable
private fun ApiKeyPreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val prefs = LocalContext.current.prefs()
    val value = prefs.getString(setting.key, "")!!
    Preference(
        name = setting.title,
        description = if (value.isEmpty()) stringResource(R.string.tasta_gif_key_missing)
            else value.take(4) + "•".repeat((value.length - 4).coerceIn(0, 16)),
        onClick = { showDialog = true },
    )
    if (showDialog) {
        TextInputDialog(
            onDismissRequest = { showDialog = false },
            onConfirmed = { prefs.edit { putString(setting.key, it.trim()) } },
            title = { Text(setting.title) },
            initialText = value,
            checkTextValid = { true },
            neutralButtonText = stringResource(R.string.delete),
            onNeutral = { prefs.edit { remove(setting.key) }; showDialog = false },
        )
    }
}

fun createGifSettings(context: Context) = listOf(
    Setting(context, GifApi.PREF_PROVIDER, R.string.tasta_gif_provider) {
        ListPreference(it, GifApi.Provider.entries.map { p -> p.label to p.name }, GifApi.Provider.KLIPY.name)
    },
    Setting(context, GifApi.PREF_KLIPY_KEY, R.string.tasta_gif_klipy_key) { ApiKeyPreference(it) },
    Setting(context, GifApi.PREF_GIPHY_KEY, R.string.tasta_gif_giphy_key) { ApiKeyPreference(it) },
    Setting(context, KEY_GET_KLIPY_KEY, R.string.tasta_gif_get_key, R.string.tasta_gif_get_key_summary) {
        val ctx = LocalContext.current
        Preference(name = it.title, description = it.description, onClick = {
            val provider = ctx.prefs().getString(GifApi.PREF_PROVIDER, GifApi.Provider.KLIPY.name)
            val url = if (provider == GifApi.Provider.GIPHY.name) "https://developers.giphy.com/dashboard/" else "https://partner.klipy.com/"
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
    },
    Setting(context, GifApi.PREF_CONTENT_FILTER, R.string.tasta_gif_content_filter) {
        ListPreference(it, listOf(
            ctxString(context, R.string.tasta_gif_filter_high) to "high",
            ctxString(context, R.string.tasta_gif_filter_medium) to "medium",
            ctxString(context, R.string.tasta_gif_filter_low) to "low",
            ctxString(context, R.string.tasta_gif_filter_off) to "off",
        ), "medium")
    },
    Setting(context, GifSender.PREF_FALLBACK, R.string.tasta_gif_fallback, R.string.tasta_gif_fallback_summary) {
        ListPreference(it, listOf(
            ctxString(context, R.string.tasta_gif_fallback_link) to GifSender.FALLBACK_LINK,
            ctxString(context, R.string.tasta_gif_fallback_clipboard) to GifSender.FALLBACK_CLIPBOARD,
        ), GifSender.DEFAULT_FALLBACK, description = it.description)
    },
)

private fun ctxString(context: Context, id: Int) = context.getString(id)
