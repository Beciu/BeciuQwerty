// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta.gif

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import java.util.concurrent.Executors

/**
 * Sends a GIF or sticker to the app being typed in.
 * 1. Commit Content API (image/gif, image/webp): WhatsApp, Telegram, Signal, X, Discord, Instagram, Messages, Slack…
 * 2. if the app does not accept images: the setting decides between pasting the GIF's link
 *    (Discord, Element, TeamSpeak and most chats embed it) and copying the GIF to the clipboard.
 */
object GifSender {
    private const val TAG = "GifSender"
    const val PREF_FALLBACK = "tasta_gif_fallback"
    const val FALLBACK_LINK = "link"
    const val FALLBACK_CLIPBOARD = "clipboard"
    const val DEFAULT_FALLBACK = FALLBACK_LINK

    enum class Outcome { SENT, LINK, CLIPBOARD, FAILED }

    /** apps known to show image links nicely; they always get the link if they don't take the image */
    private val linkFriendly = setOf(
        "com.discord", "im.vector.app", "io.element.android.x", "com.teamspeak.ts3client", "com.teamspeak.ts",
        "com.valvesoftware.android.steam.community", "chat.revolt", "com.guilded.gg",
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun authority(context: Context) = context.packageName + ".gifprovider"

    fun send(
        context: Context,
        editorInfo: EditorInfo?,
        connection: () -> InputConnection?,
        item: GifItem,
        query: String?,
        onDone: (Outcome) -> Unit,
    ) {
        executor.execute {
            val file = try {
                GifImageLoader.download(item.full.url, GifImageLoader.cacheDir(context, "gif_send"),
                    if (item.full.mime == "image/webp") ".webp" else if (item.full.mime == "image/png") ".png" else ".gif")
            } catch (e: Exception) {
                Log.w(TAG, "download failed: $e")
                main.post { onDone(Outcome.FAILED) }
                return@execute
            }
            main.post {
                val outcome = deliver(context, editorInfo, connection(), item, FileProvider.getUriForFile(context, authority(context), file))
                if (outcome != Outcome.FAILED) {
                    GifStore.addRecent(context, item)
                    executor.execute { GifApi.registerShare(context, item, query) }
                }
                onDone(outcome)
            }
        }
    }

    private fun deliver(context: Context, editorInfo: EditorInfo?, ic: InputConnection?, item: GifItem, uri: Uri): Outcome {
        if (editorInfo == null || ic == null) return Outcome.FAILED
        val mime = item.full.mime
        val accepted = EditorInfoCompat.getContentMimeTypes(editorInfo)
        Log.i(TAG, "editor ${editorInfo.packageName} accepts ${accepted.joinToString()}; sending $mime")
        if (accepted.any { ClipDescription.compareMimeTypes(mime, it) }) {
            var flags = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                flags = flags or InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION
            } else {
                runCatching { context.grantUriPermission(editorInfo.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            val info = InputContentInfoCompat(uri, ClipDescription(item.title.ifEmpty { "GIF" }, arrayOf(mime)), null)
            ic.finishComposingText()
            if (InputConnectionCompat.commitContent(ic, editorInfo, info, flags, null)) return Outcome.SENT
            Log.w(TAG, "commitContent was refused")
        }
        val fallback = if (editorInfo.packageName in linkFriendly) FALLBACK_LINK
            else context.prefs().getString(PREF_FALLBACK, DEFAULT_FALLBACK)
        return if (fallback == FALLBACK_CLIPBOARD) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newUri(context.contentResolver, "GIF", uri))
            Outcome.CLIPBOARD
        } else {
            ic.finishComposingText()
            ic.commitText(item.full.url, 1)
            Outcome.LINK
        }
    }
}
