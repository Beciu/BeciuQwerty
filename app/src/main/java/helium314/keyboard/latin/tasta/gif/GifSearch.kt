// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta.gif

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings

/**
 * Typing into the GIF search box with Tasta's own keys (as Gboard does): while [typing] is true,
 * LatinIME hands key events to [onEvent] / [onText] instead of the app's text field.
 */
object GifSearch {
    @JvmStatic var typing = false
        private set
    var stickers = false
    var lastQuery = ""
    private val buffer = StringBuilder()
    private var submitted: String? = null
    private var strip: SearchStrip? = null

    fun startTyping(stickers: Boolean) {
        this.stickers = stickers
        buffer.setLength(0)
        typing = true
        KeyboardSwitcher.getInstance().resetKeyboardStateToAlphabet()
        refresh()
    }

    /** the GIF panel takes the submitted query once */
    fun consumeSubmitted(): String? = submitted.also { submitted = null }

    /** returns true if the event was used for the search box */
    @JvmStatic
    fun onEvent(event: Event): Boolean {
        if (!typing) return false
        val code = event.keyCode
        val cp = event.codePoint
        when {
            code == KeyCode.DELETE -> {
                if (buffer.isNotEmpty()) buffer.setLength(buffer.length - Character.charCount(buffer.codePointBefore(buffer.length)))
                refresh()
                return true
            }
            cp == Constants.CODE_ENTER || code == KeyCode.SHIFT_ENTER -> { submit(); return true }
            code == KeyCode.MULTIPLE_CODE_POINTS && event.text != null -> { buffer.append(event.text); refresh(); return true }
            cp > 0 && code == Event.NOT_A_KEY_CODE -> {
                buffer.appendCodePoint(cp)
                refresh()
                return true
            }
        }
        return false // shift, symbols, language switch, GIF key… are handled normally
    }

    @JvmStatic
    fun onText(text: String?): Boolean {
        if (!typing || text == null) return false
        buffer.append(text)
        refresh()
        return true
    }

    fun submit() {
        val q = buffer.toString().trim()
        typing = false
        if (q.isNotEmpty()) {
            lastQuery = q
            submitted = q
        }
        refresh()
        KeyboardSwitcher.getInstance().setGifKeyboard()
    }

    /** back arrow in the strip: go back to the panel without searching */
    fun cancelTyping() {
        if (!typing) return
        typing = false
        refresh()
        KeyboardSwitcher.getInstance().setGifKeyboard()
    }

    /** input field changed or keyboard closed */
    @JvmStatic
    fun reset() {
        if (!typing) return
        typing = false
        buffer.setLength(0)
        refresh()
    }

    private fun refresh() {
        strip?.update(buffer.toString(), typing)
        KeyboardSwitcher.getInstance().updateGifSearchStrip()
    }

    fun getStrip(context: Context): SearchStrip =
        strip?.takeIf { it.context == context } ?: SearchStrip(context).also { strip = it }

    @SuppressLint("ViewConstructor")
    class SearchStrip(context: Context) : LinearLayout(context) {
        private val colors = Settings.getValues().mColors
        private val textColor = colors.get(ColorType.KEY_TEXT)
        private val text: TextView

        private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colors.get(ColorType.STRIP_BACKGROUND))
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            val back = ImageButton(context).apply {
                setImageDrawable(context.getDrawable(R.drawable.ic_arrow_back)?.mutate()?.apply { setTint(textColor) })
                background = null
                contentDescription = context.getString(R.string.spoken_description_action_previous)
                setOnClickListener { cancelTyping() }
            }
            addView(back, LayoutParams(dp(44f), LayoutParams.MATCH_PARENT))
            text = TextView(context).apply {
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), 0, dp(12f), 0)
                maxLines = 1
                background = GradientDrawable().apply { cornerRadius = dp(16f).toFloat(); setColor(ColorUtils.setAlphaComponent(textColor, 0x22)) }
            }
            addView(text, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            val go = ImageButton(context).apply {
                setImageDrawable(context.getDrawable(R.drawable.sym_keyboard_search_lxx)?.mutate()?.apply { setTint(textColor) })
                background = null
                contentDescription = context.getString(R.string.tasta_gif_search)
                setOnClickListener { submit() }
            }
            addView(go, LayoutParams(dp(44f), LayoutParams.MATCH_PARENT))
        }

        fun update(query: String, typing: Boolean) {
            if (query.isEmpty()) {
                text.text = context.getString(if (GifApi.provider(context) == GifApi.Provider.KLIPY) R.string.tasta_gif_search_klipy else R.string.tasta_gif_search_giphy)
                text.setTextColor(ColorUtils.setAlphaComponent(textColor, 0x99))
                text.setTypeface(null, Typeface.NORMAL)
            } else {
                text.text = "$query▏"
                text.setTextColor(textColor)
            }
            if (!typing) text.text = query
        }
    }
}
