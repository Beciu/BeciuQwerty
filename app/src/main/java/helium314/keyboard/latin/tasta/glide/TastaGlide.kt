// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta.glide

import android.content.Context
import com.android.inputmethod.latin.BinaryDictionary
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.dictionary.DictionaryInfoUtils
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestedWordInfo
import helium314.keyboard.latin.suggestions.SuggestionResults
import helium314.keyboard.latin.tasta.ExcludedWords
import helium314.keyboard.latin.tasta.TastaText
import helium314.keyboard.latin.utils.Log
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Tasta: open-source glide (gesture) typing, used when the closed Google library is not there.
 *
 * Shape + location matching in the spirit of SHARK2: the swipe is resampled to [N] points and
 * compared with the ideal path through the key centres of each candidate word. Candidates are
 * found quickly: the first and last letters must be near the start and end of the swipe, and
 * every letter's key must be near the swipe somewhere. Word frequency and next-word context
 * from the main dictionary decide between paths that look alike.
 */
object TastaGlide {
    private const val TAG = "TastaGlide"
    private const val N = 48
    private const val MAX_WORDS = 160_000
    private const val MAX_CANDIDATES = 4000
    private const val RESULTS = 18
    private const val SIGMA_LOCATION = 0.55f // in key widths
    private const val SIGMA_SHAPE = 0.11f // in normalised units
    private const val FREQUENCY_WEIGHT = 0.035f // per unit of the 0-255 dictionary scale
    private const val CONTEXT_BONUS = 2.0f
    private const val SIGMA_ENDS = 0.5f // in key widths: where the swipe starts and ends matters most

    /** offset from touch coordinates to keyboard coordinates, set by MainKeyboardView */
    @JvmField @Volatile var correctionX = 0
    @JvmField @Volatile var correctionY = 0

    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var appContext: Context? = null
    @Volatile private var words: WordList? = null
    @Volatile private var loadingLocale: Locale? = null
    private var index: KeyboardIndex? = null

    private class WordList(val locale: Locale, val words: Array<String>, val freqs: IntArray, val offensive: BooleanArray)

    /** start loading the word list for [locale] in the background, if needed */
    @JvmStatic
    fun prepare(context: Context, locale: Locale) {
        appContext = context.applicationContext
        if (words?.locale == locale || loadingLocale == locale) return
        loadingLocale = locale
        executor.execute {
            val start = System.currentTimeMillis()
            val list = runCatching { loadWords(context.applicationContext, locale) }
                .onFailure { Log.w(TAG, "could not load glide words for $locale", it) }.getOrNull()
            if (list != null && loadingLocale == locale) {
                words = list
                synchronized(this) { index = null }
                Log.i(TAG, "glide words for $locale: ${list.words.size} in ${System.currentTimeMillis() - start} ms")
            }
            if (loadingLocale == locale) loadingLocale = null
        }
    }

    private fun loadWords(context: Context, locale: Locale): WordList? {
        val dictFile = mainDictFile(context, locale) ?: return null
        val cache = File(context.noBackupFilesDir, "glide_${locale.toLanguageTag()}_${dictFile.length()}_${dictFile.lastModified()}.txt")
        if (cache.isFile) {
            val w = ArrayList<String>(MAX_WORDS)
            val f = ArrayList<Int>(MAX_WORDS)
            val o = ArrayList<Boolean>(MAX_WORDS)
            cache.forEachLine { line ->
                val parts = line.split('\t')
                if (parts.size >= 3) { w.add(parts[0]); f.add(parts[1].toInt()); o.add(parts[2] == "1") }
            }
            return WordList(locale, w.toTypedArray(), f.toIntArray(), o.toBooleanArray())
        }
        // iterate the binary dictionary once, keep the most frequent words, cache them as text
        val dict = BinaryDictionary(dictFile.absolutePath, 0, dictFile.length(), false, locale, Dictionary.TYPE_MAIN, false)
        val all = ArrayList<Triple<String, Int, Boolean>>(200_000)
        try {
            var token = 0
            do {
                val next = dict.getNextWordProperty(token)
                val p = next.mWordProperty
                if (p != null && !p.mIsNotAWord && p.probability > 0 && p.mWord.isNotEmpty()
                        && p.mWord.all { it.isLetter() || it == '-' || it == '\'' })
                    all.add(Triple(p.mWord, p.probability, p.mIsPossiblyOffensive))
                token = next.mNextToken
            } while (token != 0)
        } finally {
            dict.close()
        }
        all.sortByDescending { it.second }
        val kept = all.take(MAX_WORDS)
        context.noBackupFilesDir.listFiles { f -> f.name.startsWith("glide_${locale.toLanguageTag()}_") }?.forEach { it.delete() }
        runCatching { cache.bufferedWriter().use { out -> kept.forEach { out.write("${it.first}\t${it.second}\t${if (it.third) 1 else 0}\n") } } }
        return WordList(locale, Array(kept.size) { kept[it].first }, IntArray(kept.size) { kept[it].second },
            BooleanArray(kept.size) { kept[it].third })
    }

    private fun mainDictFile(context: Context, locale: Locale): File? {
        val (extracted, assets) = DictionaryFactory.getAvailableDictsForLocale(locale, context, false)
        extracted.filter { it.name.startsWith(Dictionary.TYPE_MAIN) }
            .sortedBy { !it.name.endsWith(DictionaryInfoUtils.USER_DICTIONARY_SUFFIX) }
            .firstOrNull()?.let { return it }
        val asset = assets.firstOrNull { it.startsWith(Dictionary.TYPE_MAIN + "_") } ?: return null
        return DictionaryInfoUtils.extractAssetsDictionary(asset, locale, context)
    }

    // ------------------------------------------------------------------ keyboard

    /** letter keys of one keyboard layout, plus each word's key sequence, grouped by first and last key */
    private class KeyboardIndex(val keyboard: Keyboard, val list: WordList) {
        val keyChars = CharArray(64)
        val keyX = FloatArray(64)
        val keyY = FloatArray(64)
        var keyCount = 0
        val keyWidth: Float
        /** word index -> key indices (consecutive duplicates removed) */
        val wordKeys = arrayOfNulls<ByteArray>(list.words.size)
        /** (first key * 64 + last key) -> word indices */
        val buckets = HashMap<Int, IntArray>()
        val paths = HashMap<Int, FloatArray>()

        init {
            for (key in keyboard.sortedKeys) {
                val code = key.code
                if (code <= 0 || !Character.isLetter(code) || keyCount >= 64) continue
                val c = Character.toLowerCase(code).toChar()
                if (keyChars.take(keyCount).contains(c)) continue
                keyChars[keyCount] = c
                keyX[keyCount] = key.x + key.width / 2f
                keyY[keyCount] = key.y + key.height / 2f
                keyCount++
            }
            keyWidth = max(1, keyboard.mMostCommonKeyWidth).toFloat()
            val tmp = HashMap<Int, ArrayList<Int>>()
            val seq = ByteArray(64)
            for (i in list.words.indices) {
                val w = list.words[i].lowercase(list.locale)
                var n = 0
                var ok = true
                for (ch in w) {
                    if (ch == '-' || ch == '\'') continue
                    val k = keyFor(ch)
                    if (k < 0 || n >= 64) { ok = false; break }
                    if (n == 0 || seq[n - 1].toInt() != k) seq[n++] = k.toByte()
                }
                if (!ok || n == 0) continue
                wordKeys[i] = seq.copyOf(n)
                tmp.getOrPut(seq[0] * 64 + seq[n - 1]) { ArrayList() }.add(i)
            }
            tmp.forEach { (k, v) -> buckets[k] = v.toIntArray() }
        }

        fun keyFor(ch: Char): Int {
            for (i in 0 until keyCount) if (keyChars[i] == ch) return i
            val base = TastaText.strip(ch.toString()).firstOrNull() ?: return -1
            if (base == ch) return -1
            for (i in 0 until keyCount) if (keyChars[i] == base) return i
            return -1
        }

        fun idealPath(word: Int): FloatArray = synchronized(paths) {
            paths.getOrPut(word) {
                val keys = wordKeys[word]!!
                val xs = FloatArray(keys.size) { keyX[keys[it].toInt()] }
                val ys = FloatArray(keys.size) { keyY[keys[it].toInt()] }
                resample(xs, ys, keys.size)
            }
        }
    }

    // ------------------------------------------------------------------ decoding

    /**
     * Suggestions for the swipe in [pointers], or an empty result while the word list is loading.
     * [nextWords] are the dictionary's predictions for the previous word, used as a context bonus.
     */
    @JvmStatic
    fun suggest(pointers: InputPointers, ngramContext: NgramContext, keyboard: Keyboard,
                locale: Locale, nextWords: Collection<SuggestedWordInfo>?): SuggestionResults {
        val results = SuggestionResults(RESULTS, ngramContext, false)
        val list = words
        if (list == null || list.locale != locale) {
            appContext?.let { prepare(it, locale) }
            return results
        }
        val idx = synchronized(this) {
            index?.takeIf { it.keyboard === keyboard && it.list === list }
                ?: KeyboardIndex(keyboard, list).also { index = it }
        }
        val count = pointers.pointerSize
        if (count < 2 || idx.keyCount == 0) return results
        val xs = FloatArray(count) { (pointers.xCoordinates[it] + correctionX).toFloat() }
        val ys = FloatArray(count) { (pointers.yCoordinates[it] + correctionY).toFloat() }
        val g = resample(xs, ys, count)
        val kw = idx.keyWidth
        val gestureLength = pathLength(xs, ys, count)

        // how close the swipe gets to every key
        val minDist = FloatArray(idx.keyCount) { k ->
            var best = Float.MAX_VALUE
            for (i in 0 until N) best = min(best, hypot(g[2 * i] - idx.keyX[k], g[2 * i + 1] - idx.keyY[k]))
            best
        }
        val startKeys = nearKeys(idx, g[0], g[1], 1.3f * kw)
        val endKeys = nearKeys(idx, g[2 * N - 2], g[2 * N - 1], 1.3f * kw)
        val gShape = normalise(g)

        val contextBonus = HashMap<String, Float>()
        nextWords?.forEachIndexed { rank, info -> contextBonus.putIfAbsent(info.word.lowercase(locale), CONTEXT_BONUS / (1 + rank * 0.15f)) }

        val blockOffensive = Settings.getValues()?.mBlockPotentiallyOffensive == true
        var checked = 0
        val scored = ArrayList<Pair<Int, Float>>()
        loop@ for (s in startKeys) for (e in endKeys) {
            val bucket = idx.buckets[s * 64 + e] ?: continue
            for (w in bucket) {
                val keys = idx.wordKeys[w] ?: continue
                // single-key words are taps, not swipes
                if (keys.size < 2) continue
                var near = true
                for (k in keys) if (minDist[k.toInt()] > 1.1f * kw) { near = false; break }
                if (!near) continue
                if (++checked > MAX_CANDIDATES) break@loop
                val path = idx.idealPath(w)
                val idealLength = pathLength(path)
                if (idealLength > 0 && (gestureLength / idealLength < 0.45f || gestureLength / idealLength > 2.6f)) continue
                var loc = 0f
                for (i in 0 until N) loc += hypot(g[2 * i] - path[2 * i], g[2 * i + 1] - path[2 * i + 1])
                loc /= N * kw
                val wShape = normalise(path)
                var shape = 0f
                for (i in 0 until N) shape += hypot(gShape[2 * i] - wShape[2 * i], gShape[2 * i + 1] - wShape[2 * i + 1])
                shape /= N
                val dStart = hypot(g[0] - path[0], g[1] - path[1]) / kw
                val dEnd = hypot(g[2 * N - 2] - path[2 * N - 2], g[2 * N - 1] - path[2 * N - 1]) / kw
                val word = list.words[w]
                var logp = -(loc * loc) / (2 * SIGMA_LOCATION * SIGMA_LOCATION) -
                        (dStart * dStart + dEnd * dEnd) / (2 * SIGMA_ENDS * SIGMA_ENDS) -
                        (shape * shape) / (2 * SIGMA_SHAPE * SIGMA_SHAPE) +
                        FREQUENCY_WEIGHT * list.freqs[w]
                contextBonus[word.lowercase(locale)]?.let { logp += it }
                scored.add(w to logp)
            }
        }
        scored.sortByDescending { it.second }
        var added = 0
        for ((w, logp) in scored) {
            val word = list.words[w]
            if (ExcludedWords.isExcluded(word)) continue
            if (blockOffensive && list.offensive[w]) continue
            val score = (1_000_000 + logp * 1000).toInt()
            results.add(SuggestedWordInfo(word, "", score, SuggestedWordInfo.KIND_CORRECTION,
                Dictionary.DICTIONARY_HARDCODED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
            if (++added >= RESULTS) break
        }
        if (helium314.keyboard.latin.BuildConfig.DEBUG)
            Log.d(TAG, "swipe ${count}pt start=${startKeys.map { idx.keyChars[it] }} end=${endKeys.map { idx.keyChars[it] }} " +
                    "checked=$checked top=${scored.take(5).joinToString { list.words[it.first] + "%.1f".format(it.second) }}")
        return results
    }

    private fun nearKeys(idx: KeyboardIndex, x: Float, y: Float, radius: Float): List<Int> {
        val d = FloatArray(idx.keyCount) { hypot(x - idx.keyX[it], y - idx.keyY[it]) }
        val nearest = d.indices.minByOrNull { d[it] } ?: return emptyList()
        return d.indices.filter { it == nearest || d[it] <= radius }
    }

    private fun pathLength(xs: FloatArray, ys: FloatArray, n: Int): Float {
        var len = 0f
        for (i in 1 until n) len += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        return len
    }

    private fun pathLength(p: FloatArray): Float {
        var len = 0f
        for (i in 1 until N) len += hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1])
        return len
    }

    /** [N] points evenly spaced along the polyline, as x0,y0,x1,y1,… */
    private fun resample(xs: FloatArray, ys: FloatArray, n: Int): FloatArray {
        val out = FloatArray(2 * N)
        val total = pathLength(xs, ys, n)
        if (n == 1 || total <= 0f) {
            for (i in 0 until N) { out[2 * i] = xs[0]; out[2 * i + 1] = ys[0] }
            return out
        }
        val step = total / (N - 1)
        var seg = 1
        var segStart = 0f // distance at xs[seg-1]
        for (i in 0 until N) {
            val target = min(i * step, total)
            while (seg < n - 1 && segStart + hypot(xs[seg] - xs[seg - 1], ys[seg] - ys[seg - 1]) < target) {
                segStart += hypot(xs[seg] - xs[seg - 1], ys[seg] - ys[seg - 1])
                seg++
            }
            val segLen = hypot(xs[seg] - xs[seg - 1], ys[seg] - ys[seg - 1])
            val t = if (segLen > 0f) ((target - segStart) / segLen).coerceIn(0f, 1f) else 0f
            out[2 * i] = xs[seg - 1] + t * (xs[seg] - xs[seg - 1])
            out[2 * i + 1] = ys[seg - 1] + t * (ys[seg] - ys[seg - 1])
        }
        return out
    }

    /** centre on the centroid and scale so the larger side of the bounding box is 1 */
    private fun normalise(p: FloatArray): FloatArray {
        var cx = 0f; var cy = 0f
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (i in 0 until N) {
            val x = p[2 * i]; val y = p[2 * i + 1]
            cx += x; cy += y
            minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
        }
        cx /= N; cy /= N
        val scale = max(max(maxX - minX, maxY - minY), 1f)
        return FloatArray(2 * N) { if (it % 2 == 0) (p[it] - cx) / scale else (p[it] - cy) / scale }
    }
}
