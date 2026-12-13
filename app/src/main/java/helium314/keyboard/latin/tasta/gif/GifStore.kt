// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta.gif

import android.content.Context
import androidx.core.content.edit
import helium314.keyboard.latin.utils.prefs
import kotlinx.serialization.json.Json

/** recently sent and favourite GIFs, kept on the phone only */
object GifStore {
    private const val PREF_RECENT = "tasta_gif_recent"
    private const val PREF_FAVOURITES = "tasta_gif_favourites"
    private const val MAX_RECENT = 60
    private val json = Json { ignoreUnknownKeys = true }

    private fun read(context: Context, key: String): MutableList<GifItem> =
        runCatching { json.decodeFromString<MutableList<GifItem>>(context.prefs().getString(key, "[]")!!) }
            .getOrDefault(mutableListOf())

    private fun write(context: Context, key: String, list: List<GifItem>) =
        context.prefs().edit { putString(key, json.encodeToString(list)) }

    fun recent(context: Context, stickers: Boolean) = read(context, PREF_RECENT).filter { it.sticker == stickers }
    fun favourites(context: Context) = read(context, PREF_FAVOURITES)

    fun addRecent(context: Context, item: GifItem) {
        val list = read(context, PREF_RECENT)
        list.removeAll { it.id == item.id && it.provider == item.provider }
        list.add(0, item)
        write(context, PREF_RECENT, list.take(MAX_RECENT))
    }

    fun isFavourite(context: Context, item: GifItem) = read(context, PREF_FAVOURITES).any { it.id == item.id && it.provider == item.provider }

    /** returns the new state */
    fun toggleFavourite(context: Context, item: GifItem): Boolean {
        val list = read(context, PREF_FAVOURITES)
        val removed = list.removeAll { it.id == item.id && it.provider == item.provider }
        if (!removed) list.add(0, item)
        write(context, PREF_FAVOURITES, list)
        return !removed
    }

    fun removeRecent(context: Context, item: GifItem) {
        val list = read(context, PREF_RECENT)
        if (list.removeAll { it.id == item.id && it.provider == item.provider }) write(context, PREF_RECENT, list)
    }
}
