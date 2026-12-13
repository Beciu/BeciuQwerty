// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta.gif

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import helium314.keyboard.latin.utils.Log
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** downloads GIF previews to a small disk cache and shows them (animated on Android 9+) */
object GifImageLoader {
    private const val TAG = "GifImageLoader"
    private const val CACHE_LIMIT = 40L * 1024 * 1024
    private val executor: ExecutorService = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    private fun hash(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
        .joinToString("") { "%02x".format(it) }

    fun cacheDir(context: Context, sub: String) = File(context.cacheDir, sub).apply { mkdirs() }

    /** downloads [url] into [dir], reusing an earlier download; runs on the calling thread */
    @Throws(IOException::class)
    fun download(url: String, dir: File, ext: String = ""): File {
        val file = File(dir, hash(url) + ext)
        if (file.isFile && file.length() > 0) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }
        val tmp = File(dir, file.name + ".part")
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 15000
            conn.setRequestProperty("User-Agent", "Tasta-Keyboard/1.0 (Android; FOSS)")
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode} for $url")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
        if (!tmp.renameTo(file)) throw IOException("rename failed")
        return file
    }

    private fun trim(dir: File) {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= CACHE_LIMIT) break
            total -= f.length()
            f.delete()
        }
    }

    /** loads [url] into [view]; the view's tag guards against recycled views */
    fun load(context: Context, url: String, view: ImageView, targetWidth: Int) {
        view.tag = url
        (view.drawable as? AnimatedImageDrawable)?.stop()
        view.setImageDrawable(null)
        val dir = cacheDir(context, "gif_previews")
        executor.execute {
            val drawable = try {
                decode(context, download(url, dir), targetWidth)
            } catch (e: Exception) {
                Log.w(TAG, "could not load $url: $e")
                null
            }
            main.post {
                if (view.tag != url || drawable == null) return@post
                view.setImageDrawable(drawable)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && drawable is AnimatedImageDrawable) drawable.start()
            }
            if (Math.random() < 0.05) trim(dir)
        }
    }

    private fun decode(context: Context, file: File, targetWidth: Int): Drawable? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(file)
            return ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                val w = info.size.width
                if (targetWidth in 1 until w) {
                    val scale = targetWidth.toFloat() / w
                    decoder.setTargetSize(targetWidth, (info.size.height * scale).toInt().coerceAtLeast(1))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val opts = BitmapFactory.Options()
        val bitmap = BitmapFactory.decodeFile(file.path, opts) ?: return null
        return BitmapDrawable(context.resources, bitmap)
    }
}
