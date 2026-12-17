// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.utils.locale
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.Random
import kotlin.math.max

/**
 * Debug-only typing benchmark. It types sentences into the focused text field through the real
 * input pipeline (InputLogic, Suggest, native decoder), with touch points spread around the key
 * centres like a real thumb, and writes what came out as JSON lines.
 *
 * adb shell am broadcast -n ro.tasta.keyboard.debug/helium314.keyboard.latin.TastaBench\$Receiver \
 *   --es in ro_dev.txt --es out run.jsonl --ef sigma 0.22 --ef omit 0.01 --ef swap 0.01 --ef dbl 0.005 \
 *   --ez nodia false --ei seed 1 --ei limit 400 --ei delay 4
 * Files live in the app's external files dir (/sdcard/Android/data/<pkg>/files/bench/).
 */
object TastaBench {
    private const val TAG = "TASTA_BENCH"
    private val handler = Handler(Looper.getMainLooper())

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val dir = File(context.getExternalFilesDir(null), "bench").apply { mkdirs() }
            val p = Params(
                input = File(dir, intent.getStringExtra("in") ?: "in.txt"),
                output = File(dir, intent.getStringExtra("out") ?: "out.jsonl"),
                sigma = intent.getFloatExtra("sigma", 0.22f),
                omit = intent.getFloatExtra("omit", 0f),
                swap = intent.getFloatExtra("swap", 0f),
                dbl = intent.getFloatExtra("dbl", 0f),
                noDiacritics = intent.getBooleanExtra("nodia", false),
                seed = intent.getIntExtra("seed", 1),
                limit = intent.getIntExtra("limit", Int.MAX_VALUE),
                delay = intent.getIntExtra("delay", 4).toLong(),
                clear = intent.getBooleanExtra("clear", false),
            )
            val lang = intent.getStringExtra("lang")
            // the kept / excluded word lists must not carry over from manual tests
            helium314.keyboard.latin.utils.DeviceProtectedUtils.getSharedPreferences(context).edit()
                .remove(helium314.keyboard.latin.tasta.ExcludedWords.PREF_KEPT).remove(helium314.keyboard.latin.tasta.ExcludedWords.PREF_EXCLUDED)
                .remove(helium314.keyboard.latin.tasta.ExcludedWords.PREF_UNDO_COUNTS).commit()
            helium314.keyboard.latin.tasta.ExcludedWords.reload(context)
            intent.getStringExtra("tune")?.let { helium314.keyboard.latin.tasta.TastaTune.set(it); Log.i(TAG, "tune $it") }
            begin(p, lang, intent.getStringExtra("second"), 0)
        }

        private fun begin(p: Params, lang: String?, second: String?, attempt: Int) {
            if (latinIMEOrNull()?.mInputLogic?.mConnection?.isConnected != true) {
                // the keyboard is not shown yet (fresh process): wait for it
                if (attempt < 30) handler.postDelayed({ begin(p, lang, second, attempt + 1) }, 1000)
                else Log.e(TAG, "keyboard not running, giving up")
                return
            }
            if (lang != null) {
                val ime = latinIME()
                var subtype = helium314.keyboard.latin.utils.SubtypeSettings.getEnabledSubtypes()
                    .firstOrNull { it.locale().toLanguageTag() == lang }
                if (subtype == null) { Log.e(TAG, "no enabled subtype for $lang"); return }
                if (second != null) {
                    // multilingual typing: the same keyboard with a second dictionary ("" = none)
                    val from = subtype.toSettingsSubtype()
                    val to = if (second.isEmpty()) from.without(Constants.Subtype.ExtraValue.SECONDARY_LOCALES)
                        else from.with(Constants.Subtype.ExtraValue.SECONDARY_LOCALES, second)
                    if (to != from) helium314.keyboard.latin.utils.SubtypeUtilsAdditional.changeAdditionalSubtype(from, to, ime)
                    subtype = to.toEnabledSubtype() ?: run { Log.e(TAG, "subtype $to not enabled"); return }
                }
                Log.i(TAG, "subtype ${subtype.toSettingsSubtype()}")
                ime.switchToSubtype(subtype)
                handler.postDelayed({ start(p) }, 1500) // dictionaries load in the background
            } else start(p)
        }
    }

    data class Params(val input: File, val output: File, val sigma: Float, val omit: Float, val swap: Float,
                      val dbl: Float, val noDiacritics: Boolean, val seed: Int, val limit: Int, val delay: Long,
                      val clear: Boolean)

    private val tokenRegex = Regex("""[\p{L}]+(?:['\-][\p{L}]+)*|[.,?!]""")

    private fun latinIMEOrNull(): LatinIME? {
        val f = KeyboardSwitcher::class.java.getDeclaredField("latinIME").apply { isAccessible = true }
        return f.get(KeyboardSwitcher.getInstance()) as LatinIME?
    }
    private fun latinIME(): LatinIME = latinIMEOrNull()!!
    private fun facilitator(ime: LatinIME): DictionaryFacilitator =
        LatinIME::class.java.getDeclaredField("mDictionaryFacilitator").apply { isAccessible = true }.get(ime) as DictionaryFacilitator

    fun stripDiacritics(s: String) =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    private fun start(p: Params) {
        val ime = latinIME()
        val sentences = p.input.readLines().filter { it.isNotBlank() }.take(p.limit)
        val rnd = Random(p.seed.toLong())
        val out = p.output.bufferedWriter()
        Log.i(TAG, "start ${sentences.size} sentences from ${p.input}")
        val startTime = System.currentTimeMillis()

        // one action list per sentence, executed with small delays so the text field can catch up
        var sentenceIndex = 0
        fun runSentence() {
            if (sentenceIndex >= sentences.size) {
                out.close()
                Log.i(TAG, "done in ${System.currentTimeMillis() - startTime} ms -> ${p.output}")
                File(p.output.path + ".done").writeText("ok")
                return
            }
            val sentence = sentences[sentenceIndex]
            val tokens = tokenRegex.findAll(sentence).map { it.value }.toList()
            val record = JSONObject().put("i", sentenceIndex).put("sentence", sentence)
            val typed = JSONArray()
            val suggestions = JSONArray() // per word: strip content after the last letter, before the space
            val predictions = JSONArray() // per word: strip content before its first letter
            val autoCorrect = JSONArray()
            val details = JSONArray()
            val actions = ArrayDeque<() -> Unit>()

            for ((ti, token) in tokens.withIndex()) {
                if (token.length == 1 && token[0] in ".,?!") {
                    actions.add { ime.onEvent(Event.createSoftwareKeypressEvent(token[0].code, 0, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)) }
                    if (ti != tokens.lastIndex) actions.add { tap(ime, ' ') }
                    continue
                }
                val chars = typoChars(if (p.noDiacritics) stripDiacritics(token) else token, rnd, p)
                actions.add {
                    ime.mInputLogic.performUpdateSuggestionStripSync(Settings.getValues(), InputStyle.TYPING)
                    predictions.put(JSONArray(stripWords(ime, 5)))
                }
                val typedWord = StringBuilder()
                for (c in chars) actions.add { typedWord.append(touch(ime, c, rnd, p.sigma)) }
                actions.add {
                    typed.put(typedWord.toString())
                    ime.mInputLogic.performUpdateSuggestionStripSync(Settings.getValues(), InputStyle.TYPING)
                    suggestions.put(JSONArray(stripWords(ime, 5)))
                    val sw = ime.mInputLogic.mSuggestedWords
                    autoCorrect.put(sw.willAutoCorrect)
                    // scores, for tuning offline: [word, score, normalized score vs typed, dictionary, kind]
                    val tw = typedWord.toString()
                    details.put(JSONObject().put("valid", sw.typedWordValid).put("c", JSONArray((0 until minOf(6, sw.size)).map {
                        val info = sw.getInfo(it)
                        JSONArray().put(info.word).put(info.score)
                            .put(if (it == 0 || tw.isEmpty()) 0.0 else com.android.inputmethod.latin.utils.BinaryDictionaryUtils
                                .calcNormalizedScore(tw, info.word, info.score).toDouble())
                            .put(info.sourceDict.mDictType).put(info.kind).put(facilitator(ime).getMainDictFrequency(info.word.lowercase()))
                            .put(info.sourceDict.mLocale?.language ?: "")
                    })).put("conf", facilitator(ime).localesAndConfidences() ?: ""))
                }
                val next = tokens.getOrNull(ti + 1)
                if (next == null || next.length != 1 || next[0] !in ".,?!") actions.add { tap(ime, ' ') }
            }
            actions.add {
                val ic = ime.currentInputConnection
                val before = ic?.getTextBeforeCursor(2000, 0)?.toString().orEmpty()
                record.put("out", before.substringAfterLast('\n').trimEnd())
                record.put("typed", typed).put("sugg", suggestions).put("pred", predictions).put("ac", autoCorrect).put("d", details)
                out.write(record.toString()); out.write("\n")
                if (p.clear) { ic?.finishComposingText(); ic?.deleteSurroundingText(before.length + 10, 0) }
                else ime.onEvent(Event.createSoftwareKeypressEvent(Constants.CODE_ENTER, 0, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
            }
            fun step() {
                val a = actions.removeFirstOrNull()
                if (a == null) {
                    sentenceIndex++
                    if (sentenceIndex % 50 == 0) { out.flush(); Log.i(TAG, "$sentenceIndex / ${sentences.size}") }
                    handler.postDelayed({ runSentence() }, p.delay * 5)
                    return
                }
                try { a() } catch (e: Exception) { Log.e(TAG, "action failed in sentence $sentenceIndex", e) }
                handler.postDelayed({ step() }, p.delay)
            }
            step()
        }
        handler.postDelayed({ runSentence() }, 300)
    }

    /** words shown in the strip, typed word included (it is slot 0 when there is one) */
    private fun stripWords(ime: LatinIME, n: Int): List<String> {
        val sw = ime.mInputLogic.mSuggestedWords
        return (0 until minOf(n, sw.size)).map { sw.getWord(it) }
    }

    /** the letters the thumb aims at, with omitted, doubled and swapped letters */
    private fun typoChars(word: String, rnd: Random, p: Params): List<Char> {
        val cs = word.toMutableList()
        if (cs.size >= 3 && rnd.nextFloat() < p.swap * cs.size) {
            val i = rnd.nextInt(cs.size - 1)
            if (cs[i].isLetter() && cs[i + 1].isLetter()) { val t = cs[i]; cs[i] = cs[i + 1]; cs[i + 1] = t }
        }
        val res = ArrayList<Char>()
        for ((i, c) in cs.withIndex()) {
            if (cs.size >= 3 && i > 0 && c.isLetter() && rnd.nextFloat() < p.omit) continue
            res.add(c)
            if (c.isLetter() && rnd.nextFloat() < p.dbl) res.add(c)
        }
        return res
    }

    private fun keyFor(ime: LatinIME, c: Char): Key? {
        val kb = KeyboardSwitcher.getInstance().keyboard ?: return null
        return kb.getKey(c.lowercaseChar().code)
    }

    private fun tap(ime: LatinIME, c: Char) {
        val k = keyFor(ime, c)
        val x = k?.let { it.x + it.width / 2 } ?: Constants.NOT_A_COORDINATE
        val y = k?.let { it.y + it.height / 2 } ?: Constants.NOT_A_COORDINATE
        ime.onEvent(Event.createSoftwareKeypressEvent(c.code, 0, x, y, false))
    }

    /** touch near the key of [c]; returns the letter of the key that was actually hit */
    private fun touch(ime: LatinIME, c: Char, rnd: Random, sigma: Float): Char {
        val kb = KeyboardSwitcher.getInstance().keyboard
        val k = keyFor(ime, c)
        if (kb == null || k == null) {
            // no own key (ă, ș on QWERTY: long-press, so no touch noise) -> use the base letter's key position
            val base = keyFor(ime, stripDiacritics(c.toString()).firstOrNull() ?: c)
            val x = base?.let { it.x + it.width / 2 } ?: Constants.NOT_A_COORDINATE
            val y = base?.let { it.y + it.height / 2 } ?: Constants.NOT_A_COORDINATE
            ime.onEvent(Event.createSoftwareKeypressEvent(c.code, 0, x, y, false))
            return c
        }
        val x = (k.x + k.width / 2 + rnd.nextGaussian() * sigma * k.width).toInt()
        val y = (k.y + k.height / 2 + rnd.nextGaussian() * sigma * k.height).toInt()
        // hit test among letter keys: the key whose edge is closest (0 inside)
        var hit: Key = k
        var best = Int.MAX_VALUE
        for (key in kb.sortedKeys) {
            val code = key.code
            if (code <= 0 || !Character.isLetter(code)) continue
            val d = key.squaredDistanceToEdge(x, y)
            if (d < best) { best = d; hit = key }
        }
        // a touch that lands far outside the letter area (space bar, shift) is treated as the aimed key
        if (best > max(k.width, k.height) * max(k.width, k.height) / 4) hit = k
        var code = hit.code
        if (c.isUpperCase()) code = Character.toUpperCase(code)
        ime.onEvent(Event.createSoftwareKeypressEvent(code, 0, x, y, false))
        return code.toChar()
    }
}
