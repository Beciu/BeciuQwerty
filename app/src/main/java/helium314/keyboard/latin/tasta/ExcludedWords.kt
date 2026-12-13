// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Words the user does not want offered: they are never suggested, never used as an
 * autocorrection and never predicted. They are still accepted when typed by hand.
 *
 * Words get here three ways: an autocorrection to the word was undone (backspace right after it)
 * [threshold] times, the user removed it from the suggestion bar (long-press -> bin),
 * or the user added it in Settings.
 */
object ExcludedWords {
    private const val TAG = "ExcludedWords"
    const val PREF_EXCLUDED = "tasta_excluded_words"
    const val PREF_UNDO_COUNTS = "tasta_undo_counts"
    const val PREF_LEARN_FROM_UNDO = "tasta_learn_from_undo"
    const val PREF_UNDO_THRESHOLD = "tasta_undo_threshold"
    const val DEFAULT_LEARN_FROM_UNDO = true
    const val DEFAULT_UNDO_THRESHOLD = 3

    const val REASON_UNDONE = "undone"
    const val REASON_REMOVED = "removed"
    const val REASON_MANUAL = "manual"

    @Serializable
    data class Entry(val reason: String, val count: Int = 0, val time: Long = System.currentTimeMillis(),
                     /** what the user typed and kept when undoing (e.g. "maine" for "mâine") */
                     val typed: String? = null)

    private val json = Json { ignoreUnknownKeys = true }
    private val excluded = ConcurrentHashMap<String, Entry>()
    private val undoCounts = ConcurrentHashMap<String, Int>()
    @Volatile private var loaded = false
    @Volatile private var prefs: SharedPreferences? = null
    private val listeners = mutableListOf<() -> Unit>()

    private fun key(word: String) = word.trim().lowercase(Locale.ROOT)

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        val p = context.prefs()
        prefs = p
        runCatching {
            p.getString(PREF_EXCLUDED, null)?.let { excluded.putAll(json.decodeFromString<Map<String, Entry>>(it)) }
            p.getString(PREF_UNDO_COUNTS, null)?.let { undoCounts.putAll(json.decodeFromString<Map<String, Int>>(it)) }
        }.onFailure { Log.e(TAG, "could not read excluded words", it) }
        loaded = true
    }

    /** fast check used for every suggestion; [typedWord] is never filtered out */
    @JvmStatic
    fun isExcluded(word: String, typedWord: CharSequence?): Boolean {
        if (excluded.isEmpty()) return false
        val k = key(word)
        if (!excluded.containsKey(k)) return false
        return typedWord == null || key(typedWord.toString()) != k
    }

    @JvmStatic
    fun isExcluded(word: String): Boolean = excluded.containsKey(key(word))

    /** true if the user kept this typed word by undoing its autocorrection: it is never autocorrected again */
    @JvmStatic
    fun isKeptAsTyped(word: String): Boolean {
        if (excluded.isEmpty()) return false
        val k = key(word)
        return excluded.values.any { it.typed == k }
    }

    fun all(): Map<String, Entry> = excluded.toSortedMap()

    /** words that were undone but did not reach the threshold yet */
    fun pending(): Map<String, Int> = undoCounts.filterKeys { !excluded.containsKey(it) }.toSortedMap()

    fun threshold(context: Context): Int =
        context.prefs().getInt(PREF_UNDO_THRESHOLD, DEFAULT_UNDO_THRESHOLD).coerceIn(1, 20)

    /**
     * An autocorrection from [typedWord] to [committedWord] was undone.
     * Returns true if this made [committedWord] excluded.
     */
    @JvmStatic
    fun recordUndo(context: Context, committedWord: String, typedWord: CharSequence): Boolean {
        init(context)
        val p = context.prefs()
        if (!p.getBoolean(PREF_LEARN_FROM_UNDO, DEFAULT_LEARN_FROM_UNDO)) return false
        val k = key(committedWord)
        // a pure capitalization change is not a rejection of the word
        if (k.isEmpty() || k == key(typedWord.toString()) || excluded.containsKey(k)) return false
        val count = (undoCounts[k] ?: 0) + 1
        undoCounts[k] = count
        val nowExcluded = count >= threshold(context)
        if (nowExcluded) {
            excluded[k] = Entry(REASON_UNDONE, count, typed = key(typedWord.toString()))
            undoCounts.remove(k)
        }
        save()
        Log.i(TAG, "undo of '$committedWord' (typed '$typedWord'): $count, excluded: $nowExcluded")
        return nowExcluded
    }

    fun add(context: Context, word: String, reason: String) {
        init(context)
        val k = key(word)
        if (k.isEmpty()) return
        excluded[k] = Entry(reason, undoCounts.remove(k) ?: 0)
        save()
    }

    /** removed from the suggestion bar by the user (long-press -> bin) */
    @JvmStatic
    fun addRemoved(word: String) {
        val k = key(word)
        if (k.isEmpty() || prefs == null) return
        excluded[k] = Entry(REASON_REMOVED, undoCounts.remove(k) ?: 0)
        save()
    }

    fun remove(context: Context, word: String) {
        init(context)
        val k = key(word)
        excluded.remove(k)
        undoCounts.remove(k)
        save()
    }

    fun forgetPending(context: Context, word: String) {
        init(context)
        undoCounts.remove(key(word))
        save()
    }

    fun addListener(l: () -> Unit) = synchronized(listeners) { listeners.add(l) }
    fun removeListener(l: () -> Unit) = synchronized(listeners) { listeners.remove(l) }

    private fun save() {
        val p = prefs ?: return
        p.edit {
            putString(PREF_EXCLUDED, json.encodeToString(HashMap(excluded)))
            putString(PREF_UNDO_COUNTS, json.encodeToString(HashMap(undoCounts)))
        }
        synchronized(listeners) { listeners.toList() }.forEach { runCatching { it() } }
    }

    /** prefs were replaced, e.g. by restoring a backup */
    @Synchronized
    fun reload(context: Context) {
        loaded = false
        excluded.clear()
        undoCounts.clear()
        init(context)
    }
}
