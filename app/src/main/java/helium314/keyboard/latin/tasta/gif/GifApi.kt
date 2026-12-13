// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta.gif

import android.content.Context
import android.net.Uri
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@Serializable
data class GifMedia(val url: String, val w: Int = 0, val h: Int = 0, val size: Long = 0, val mime: String = "image/gif")

@Serializable
data class GifItem(
    val id: String,
    val title: String = "",
    val preview: GifMedia,
    val full: GifMedia,
    val sticker: Boolean = false,
    val provider: String = "",
) {
    val aspect: Float get() = if (preview.w > 0 && preview.h > 0) preview.h.toFloat() / preview.w else 1f
}

/** the provider refused the API key (wrong, expired or shut down) */
class KeyRejectedException(message: String) : IOException(message)

data class GifPage(val items: List<GifItem>, val next: String?)

data class GifCategory(val name: String, val searchTerm: String, val image: String?)

/**
 * Client for the Tenor v2 protocol. Gboard still uses Tenor through Google's own access; Tenor's
 * public API closed on 30 June 2026, so KLIPY (default) and GIPHY speak the same protocol, and
 * Tenor stays as a choice for people whose existing key still works.
 */
object GifApi {
    private const val TAG = "GifApi"
    const val PREF_PROVIDER = "tasta_gif_provider"
    const val PREF_KLIPY_KEY = "tasta_gif_klipy_key"
    const val PREF_GIPHY_KEY = "tasta_gif_giphy_key"
    const val PREF_TENOR_KEY = "tasta_gif_tenor_key"
    const val PREF_CONTENT_FILTER = "tasta_gif_content_filter"

    enum class Provider(val base: String, val label: String, val keyPref: String, val keyUrl: String, val searchHint: Int) {
        KLIPY("https://api.klipy.com/v2", "KLIPY", PREF_KLIPY_KEY, "https://partner.klipy.com/", R.string.tasta_gif_search_klipy),
        GIPHY("https://api.giphy.com/v2", "GIPHY", PREF_GIPHY_KEY, "https://developers.giphy.com/dashboard/", R.string.tasta_gif_search_giphy),
        TENOR("https://tenor.googleapis.com/v2", "Tenor", PREF_TENOR_KEY, "https://console.cloud.google.com/apis/credentials", R.string.tasta_gif_search_tenor),
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun provider(context: Context): Provider =
        runCatching { Provider.valueOf(context.prefs().getString(PREF_PROVIDER, Provider.KLIPY.name)!!) }.getOrDefault(Provider.KLIPY)

    fun apiKey(context: Context, provider: Provider = provider(context)): String =
        context.prefs().getString(provider.keyPref, "")!!.trim()

    fun hasKey(context: Context) = apiKey(context).isNotEmpty()

    private fun commonParams(context: Context, provider: Provider): Map<String, String> {
        val locale = Locale.getDefault()
        return mapOf(
            "key" to apiKey(context, provider),
            "client_key" to "tasta_keyboard",
            "locale" to "${locale.language}_${locale.country.ifEmpty { "RO" }}",
            "country" to locale.country.ifEmpty { "RO" },
            "contentfilter" to (context.prefs().getString(PREF_CONTENT_FILTER, "medium") ?: "medium"),
            "media_filter" to "gif,tinygif,nanogif,mediumgif,webp,tinywebp,gif_transparent,tinygif_transparent,webp_transparent,tinywebp_transparent",
        )
    }

    private fun get(context: Context, path: String, params: Map<String, String?>): JsonObject {
        val provider = provider(context)
        // debug builds can point to a local test server
        val base = if (helium314.keyboard.latin.BuildConfig.DEBUG)
            context.prefs().getString("tasta_gif_base_override", null)?.takeIf { it.isNotBlank() } ?: provider.base
        else provider.base
        val builder = Uri.parse(base + path).buildUpon()
        (commonParams(context, provider) + params).forEach { (k, v) -> if (v != null) builder.appendQueryParameter(k, v) }
        val url = URL(builder.build().toString())
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "Tasta-Keyboard/1.0 (Android; FOSS)")
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code != 200) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }?.take(300)
                // GIPHY answers a bad key with a bare 401; KLIPY (404) and Tenor (400) say "key" in the body
                if (code == 401 || code == 403 || (code in 400..404 && err?.contains("key", ignoreCase = true) == true))
                    throw KeyRejectedException("HTTP $code from ${provider.label}: $err")
                throw IOException("HTTP $code from ${provider.label}: $err")
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            return json.parseToJsonElement(text).jsonObject
        } finally {
            conn.disconnect()
        }
    }

    fun featured(context: Context, pos: String?, stickers: Boolean): GifPage =
        parsePage(get(context, "/featured", mapOf("limit" to "30", "pos" to pos,
            "searchfilter" to if (stickers) "sticker" else null)), stickers, provider(context))

    fun search(context: Context, query: String, pos: String?, stickers: Boolean): GifPage =
        parsePage(get(context, "/search", mapOf("q" to query, "limit" to "30", "pos" to pos,
            "searchfilter" to if (stickers) "sticker" else null)), stickers, provider(context))

    fun categories(context: Context): List<GifCategory> {
        val o = get(context, "/categories", mapOf("type" to "featured"))
        return (o["tags"] as? JsonArray)?.mapNotNull {
            val t = it.jsonObject
            val term = t["searchterm"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            GifCategory(t["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("#") ?: term, term,
                t["image"]?.jsonPrimitive?.contentOrNull)
        } ?: emptyList()
    }

    fun autocomplete(context: Context, query: String): List<String> {
        val o = get(context, "/autocomplete", mapOf("q" to query, "limit" to "8"))
        return (o["results"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
    }

    /** tells the provider which item was sent (KLIPY/Tenor protocol), best effort */
    fun registerShare(context: Context, item: GifItem, query: String?) {
        if (provider(context) == Provider.GIPHY) return
        runCatching { get(context, "/registershare", mapOf("id" to item.id, "q" to query)) }
            .onFailure { Log.w(TAG, "registershare failed: $it") }
    }

    private fun parsePage(o: JsonObject, stickers: Boolean, provider: Provider): GifPage {
        val items = (o["results"] as? JsonArray)?.mapNotNull { parseItem(it.jsonObject, stickers, provider) } ?: emptyList()
        val next = o["next"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() && it != "0" }
        return GifPage(items, next)
    }

    private fun parseItem(o: JsonObject, sticker: Boolean, provider: Provider): GifItem? {
        val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val formats = (o["media_formats"] ?: o["media"]?.jsonArray?.firstOrNull())?.jsonObject ?: return null
        fun media(name: String): GifMedia? {
            val m = formats[name]?.jsonObject ?: return null
            val url = m["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") } ?: return null
            val dims = (m["dims"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.intOrNull }
            val mime = when {
                name.contains("webp") -> "image/webp"
                name.contains("png") -> "image/png"
                else -> "image/gif"
            }
            return GifMedia(url, dims?.getOrNull(0) ?: 0, dims?.getOrNull(1) ?: 0,
                m["size"]?.jsonPrimitive?.longOrNull ?: 0, mime)
        }
        val previewOrder = if (sticker)
            listOf("tinygif_transparent", "tinywebp_transparent", "gif_transparent", "webp_transparent", "tinygif", "gif")
        else listOf("tinygif", "nanogif", "tinywebp", "mediumgif", "gif", "webp")
        // GIFs are sent as gif (widely accepted); big files fall back to a smaller rendition
        val fullOrder = if (sticker)
            listOf("gif_transparent", "webp_transparent", "tinygif_transparent", "gif", "tinygif")
        else listOf("gif", "mediumgif", "tinygif", "webp")
        val preview = previewOrder.firstNotNullOfOrNull { media(it) } ?: return null
        var full = fullOrder.firstNotNullOfOrNull { media(it) } ?: preview
        if (full.size > MAX_SEND_BYTES) {
            full = listOf("mediumgif", "tinygif").firstNotNullOfOrNull { media(it) } ?: full
        }
        val title = o["content_description"]?.jsonPrimitive?.contentOrNull
            ?: o["title"]?.jsonPrimitive?.contentOrNull ?: ""
        return GifItem(id, title, preview, full, sticker, provider.name)
    }

    private const val MAX_SEND_BYTES = 12L * 1024 * 1024
}
