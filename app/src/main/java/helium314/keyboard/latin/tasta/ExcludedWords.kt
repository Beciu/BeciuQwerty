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
 * Two lists the user controls:
 * - excluded words are never suggested, never used as an autocorrection and never predicted
 *   (removed from the suggestion bar with long-press -> bin, or added in Settings);
 * - kept words are typed words that are never autocorrected: the user undid their autocorrection
 *   (backspace right after it, or the undo chip) [threshold] times. "tik" stays "tik", while the word
 *   it was corrected to ("țin") is still offered for everything else.
 * One undo already keeps the typed word for the rest of the session.
 */
object ExcludedWords {
    private const val TAG = "ExcludedWords"
    const val PREF_EXCLUDED = "tasta_excluded_words"
    /** until 1.0.2 undos were counted per corrected word, and enough of them excluded it */
    private const val PREF_UNDO_COUNTS_OLD = "tasta_undo_counts"
    const val PREF_UNDO_COUNTS = "tasta_typed_undo_counts"
    const val PREF_KEPT = "tasta_kept_words"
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

    @Serializable
    data class Kept(val count: Int, /** the word autocorrect changed it to */ val correctedTo: String? = null,
                    val time: Long = System.currentTimeMillis())

    private val json = Json { ignoreUnknownKeys = true }
    private val excluded = ConcurrentHashMap<String, Entry>()
    private val kept = ConcurrentHashMap<String, Kept>()
    /** undone autocorrections per typed word */
    private val undoCounts = ConcurrentHashMap<String, Int>()
    /** typed words whose autocorrection was undone since the keyboard started: one undo is enough for now */
    private val keptThisSession = java.util.Collections.synchronizedSet(HashSet<String>())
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
            p.getString(PREF_KEPT, null)?.let { kept.putAll(json.decodeFromString<Map<String, Kept>>(it)) }
            p.getString(PREF_UNDO_COUNTS, null)?.let { undoCounts.putAll(json.decodeFromString<Map<String, Int>>(it)) }
        }.onFailure { Log.e(TAG, "could not read excluded words", it) }
        loaded = true
        migrate(p)
    }

    /** 1.0.2 excluded the corrected word after 3 undos; now the typed word is kept instead */
    private fun migrate(p: SharedPreferences) {
        val old = excluded.filterValues { it.reason == REASON_UNDONE }
        if (old.isEmpty() && !p.contains(PREF_UNDO_COUNTS_OLD)) return
        old.forEach { (word, entry) ->
            excluded.remove(word)
            entry.typed?.takeIf { it.isNotEmpty() }?.let { kept.putIfAbsent(it, Kept(entry.count, word, entry.time)) }
        }
        p.edit { remove(PREF_UNDO_COUNTS_OLD) } // counted per corrected word: the typed word is unknown
        save()
        Log.i(TAG, "moved ${old.size} undone words to the kept list")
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

    /** true if the user undid the autocorrection of this typed word: it is not autocorrected */
    @JvmStatic
    fun isKeptAsTyped(word: String): Boolean {
        val k = key(word)
        return keptThisSession.contains(k) || kept.containsKey(k)
    }

    fun all(): Map<String, Entry> = excluded.toSortedMap()

    fun kept(): Map<String, Kept> = kept.toSortedMap()

    /** typed words whose autocorrection was undone, but not often enough to keep them for good */
    fun pending(): Map<String, Int> = undoCounts.filterKeys { !kept.containsKey(it) }.toSortedMap()

    fun threshold(context: Context): Int =
        context.prefs().getInt(PREF_UNDO_THRESHOLD, DEFAULT_UNDO_THRESHOLD).coerceIn(1, 20)

    /**
     * An autocorrection from [typedWord] to [committedWord] was undone.
     * Returns true if this put [typedWord] on the kept list (it is never autocorrected again).
     */
    @JvmStatic
    fun recordUndo(context: Context, committedWord: String, typedWord: CharSequence): Boolean {
        init(context)
        val p = context.prefs()
        if (!p.getBoolean(PREF_LEARN_FROM_UNDO, DEFAULT_LEARN_FROM_UNDO)) return false
        val t = key(typedWord.toString())
        // a pure capitalization change is not a rejection of the correction
        if (t.isEmpty() || t == key(committedWord)) return false
        keptThisSession.add(t)
        if (kept.containsKey(t)) return false
        val count = (undoCounts[t] ?: 0) + 1
        undoCounts[t] = count
        val nowKept = count >= threshold(context)
        if (nowKept) {
            kept[t] = Kept(count, key(committedWord))
            undoCounts.remove(t)
        }
        save()
        Log.i(TAG, "undo of '$committedWord' (typed '$typedWord'): $count, kept: $nowKept")
        return nowKept
    }

    /** never autocorrect the typed [word] (from the pending list in Settings) */
    fun keep(context: Context, word: String) {
        init(context)
        val k = key(word)
        if (k.isEmpty()) return
        kept[k] = Kept(undoCounts.remove(k) ?: 0)
        save()
    }

    /** autocorrect the typed [word] again */
    fun unkeep(context: Context, word: String) {
        init(context)
        val k = key(word)
        kept.remove(k)
        undoCounts.remove(k)
        keptThisSession.remove(k)
        save()
    }

    fun add(context: Context, word: String, reason: String) {
        init(context)
        val k = key(word)
        if (k.isEmpty()) return
        excluded[k] = Entry(reason)
        save()
    }

    /** removed from the suggestion bar by the user (long-press -> bin) */
    @JvmStatic
    fun addRemoved(word: String) {
        val k = key(word)
        if (k.isEmpty() || prefs == null) return
        excluded[k] = Entry(REASON_REMOVED)
        save()
    }

    fun remove(context: Context, word: String) {
        init(context)
        val k = key(word)
        excluded.remove(k)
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
            putString(PREF_KEPT, json.encodeToString(HashMap(kept)))
            putString(PREF_UNDO_COUNTS, json.encodeToString(HashMap(undoCounts)))
        }
        synchronized(listeners) { listeners.toList() }.forEach { runCatching { it() } }
    }

    /** prefs were replaced, e.g. by restoring a backup */
    @Synchronized
    fun reload(context: Context) {
        loaded = false
        excluded.clear()
        kept.clear()
        undoCounts.clear()
        init(context)
    }
}
