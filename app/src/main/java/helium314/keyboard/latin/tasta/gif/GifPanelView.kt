// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.tasta.gif

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ResourceUtils
import java.util.concurrent.Executors

/**
 * Gboard-style GIF and sticker panel, shown in place of the keys.
 * Top: search box (tap to type with Tasta's own keys) and tabs (recent, trending, favourites, categories).
 * Middle: staggered grid. Bottom: ABC, GIFs / stickers, delete.
 */
@SuppressLint("ViewConstructor")
class GifPanelView(context: Context, private val ime: LatinIME) : LinearLayout(context) {
    private val colors = Settings.getValues().mColors
    private val textColor = colors.get(ColorType.KEY_TEXT)
    private val bgColor = colors.get(ColorType.MAIN_BACKGROUND)
    private val chipColor = ColorUtils.setAlphaComponent(textColor, 0x22)
    private val chipSelectedColor = ColorUtils.setAlphaComponent(textColor, 0x55)
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private enum class Tab { RECENT, TRENDING, FAVOURITES, SEARCH }
    private var tab = Tab.TRENDING
    private var stickers = false
    private var nextPos: String? = null
    private var loading = false
    private var loadToken = 0
    private var categoriesLoaded = false

    private val items = mutableListOf<GifItem>()
    private val searchBox: TextView
    private val tabRow: LinearLayout
    private val grid: RecyclerView
    private val message: TextView
    private val progress: ProgressBar
    private val sendingOverlay: ProgressBar
    private val gifToggle: TextView
    private val stickerToggle: TextView
    private val adapter = GifAdapter()

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    private fun pill(color: Int) = GradientDrawable().apply { cornerRadius = dp(18f).toFloat(); setColor(color) }

    init {
        orientation = VERTICAL
        setBackgroundColor(bgColor)

        // --- search row ---
        val searchRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(6f), dp(8f), dp(2f))
        }
        searchBox = TextView(context).apply {
            background = pill(chipColor)
            setTextColor(ColorUtils.setAlphaComponent(textColor, 0xAA))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            maxLines = 1
            compoundDrawablePadding = dp(8f)
            setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.sym_keyboard_search_lxx), null, null, null)
            setOnClickListener { GifSearch.startTyping(stickers) }
        }
        searchRow.addView(searchBox, LayoutParams(0, dp(38f), 1f))
        addView(searchRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // --- tabs ---
        tabRow = LinearLayout(context).apply { orientation = HORIZONTAL; setPadding(dp(6f), dp(4f), dp(6f), dp(4f)) }
        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow)
        }
        addView(tabScroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // --- grid ---
        val gridFrame = FrameLayout(context)
        grid = RecyclerView(context).apply {
            layoutManager = StaggeredGridLayoutManager(columns(), StaggeredGridLayoutManager.VERTICAL)
            adapter = this@GifPanelView.adapter
            setPadding(dp(4f), 0, dp(4f), 0)
            clipToPadding = false
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    val lm = rv.layoutManager as StaggeredGridLayoutManager
                    val last = lm.findLastVisibleItemPositions(null).maxOrNull() ?: 0
                    if (!loading && nextPos != null && last >= items.size - 8) loadMore()
                }
            })
        }
        gridFrame.addView(grid, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        message = TextView(context).apply {
            setTextColor(textColor)
            gravity = Gravity.CENTER
            setPadding(dp(24f), dp(8f), dp(24f), dp(8f))
            visibility = GONE
        }
        gridFrame.addView(message, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        progress = ProgressBar(context).apply { visibility = GONE; isIndeterminate = true }
        gridFrame.addView(progress, FrameLayout.LayoutParams(dp(36f), dp(36f), Gravity.CENTER))
        sendingOverlay = ProgressBar(context).apply { visibility = GONE; isIndeterminate = true }
        gridFrame.addView(sendingOverlay, FrameLayout.LayoutParams(dp(48f), dp(48f), Gravity.CENTER))
        addView(gridFrame, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        // --- bottom bar ---
        val bottom = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6f), dp(2f), dp(6f), dp(4f))
        }
        val abc = TextView(context).apply {
            text = "ABC"
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
            gravity = Gravity.CENTER
            background = pill(chipColor)
            setOnClickListener { ime.mKeyboardActionListener.onCodeInput(KeyCode.ALPHA, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false) }
        }
        bottom.addView(abc, LayoutParams(dp(56f), dp(36f)))
        val toggles = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
        gifToggle = toggleChip(context.getString(R.string.tasta_gif_tab_gifs)) { setStickers(false) }
        stickerToggle = toggleChip(context.getString(R.string.tasta_gif_tab_stickers)) { setStickers(true) }
        toggles.addView(gifToggle, LayoutParams(LayoutParams.WRAP_CONTENT, dp(34f)).apply { marginEnd = dp(6f) })
        toggles.addView(stickerToggle, LayoutParams(LayoutParams.WRAP_CONTENT, dp(34f)))
        bottom.addView(toggles, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val delete = ImageButton(context).apply {
            setImageDrawable(tinted(R.drawable.sym_keyboard_delete_lxx))
            background = pill(chipColor)
            contentDescription = context.getString(R.string.spoken_description_delete)
            setOnClickListener { ime.mKeyboardActionListener.onCodeInput(KeyCode.DELETE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false) }
        }
        bottom.addView(delete, LayoutParams(dp(56f), dp(36f)))
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun tinted(res: Int) = context.getDrawable(res)?.mutate()?.apply { setTint(textColor) }

    private fun toggleChip(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        setTextColor(textColor)
        gravity = Gravity.CENTER
        setPadding(dp(16f), 0, dp(16f), 0)
        setOnClickListener { onClick() }
    }

    /** height of letters keyboard + strip, set by KeyboardSwitcher; 0 = estimate */
    var referenceHeight = 0

    private fun columns() = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 4 else 2

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val sv = Settings.getValues()
        val width = ResourceUtils.getKeyboardWidth(context, sv)
        val height = if (referenceHeight > 0) referenceHeight
            else ResourceUtils.getSecondaryKeyboardHeight(resources, sv) +
                resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) + paddingBottom
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }

    // ------------------------------------------------------------------ state

    /** called each time the panel is shown */
    fun start() {
        (grid.layoutManager as StaggeredGridLayoutManager).spanCount = columns()
        stickers = GifSearch.stickers
        updateToggles()
        updateSearchBox()
        val query = GifSearch.consumeSubmitted()
        when {
            query != null -> { tab = Tab.SEARCH; load(reset = true) }
            items.isEmpty() || tab == Tab.RECENT || tab == Tab.FAVOURITES -> {
                if (tab == Tab.SEARCH && GifSearch.lastQuery.isNotEmpty()) load(reset = true)
                else {
                    tab = if (GifStore.recent(context, stickers).isNotEmpty() && tab != Tab.TRENDING) Tab.RECENT else tab
                    if (tab == Tab.SEARCH) tab = Tab.TRENDING
                    load(reset = true)
                }
            }
        }
        updateSearchBox()
        buildTabs()
        if (!categoriesLoaded && GifApi.hasKey(context)) loadCategories()
    }

    fun stop() {
        loadToken++
        for (i in 0 until grid.childCount) {
            ((grid.getChildAt(i) as? ViewGroup)?.getChildAt(0) as? ImageView)?.let { iv ->
                (iv.drawable as? android.graphics.drawable.Animatable)?.stop()
            }
        }
    }

    private fun setStickers(value: Boolean) {
        if (stickers == value) return
        stickers = value
        GifSearch.stickers = value
        updateToggles()
        updateSearchBox()
        if (tab == Tab.FAVOURITES) tab = Tab.TRENDING
        load(reset = true)
        buildTabs()
    }

    private fun updateToggles() {
        gifToggle.background = pill(if (!stickers) chipSelectedColor else chipColor)
        stickerToggle.background = pill(if (stickers) chipSelectedColor else chipColor)
    }

    private fun updateSearchBox() {
        val q = GifSearch.lastQuery
        searchBox.text = if (tab == Tab.SEARCH && q.isNotEmpty()) q
            else context.getString(GifApi.provider(context).searchHint)
    }

    private val categories = mutableListOf<GifCategory>()

    private fun buildTabs() {
        tabRow.removeAllViews()
        fun add(label: String, selected: Boolean, onClick: () -> Unit) {
            val chip = TextView(context).apply {
                text = label
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                setPadding(dp(12f), 0, dp(12f), 0)
                background = pill(if (selected) chipSelectedColor else chipColor)
                setOnClickListener { onClick() }
            }
            tabRow.addView(chip, LayoutParams(LayoutParams.WRAP_CONTENT, dp(30f)).apply { marginEnd = dp(6f) })
        }
        add("🕘", tab == Tab.RECENT) { tab = Tab.RECENT; updateSearchBox(); load(true); buildTabs() }
        add(context.getString(R.string.tasta_gif_trending), tab == Tab.TRENDING) { tab = Tab.TRENDING; updateSearchBox(); load(true); buildTabs() }
        add("★", tab == Tab.FAVOURITES) { tab = Tab.FAVOURITES; updateSearchBox(); load(true); buildTabs() }
        if (tab == Tab.SEARCH && GifSearch.lastQuery.isNotEmpty())
            add("🔍 " + GifSearch.lastQuery, true) { }
        if (!stickers) categories.forEach { c ->
            add(c.name, false) { GifSearch.lastQuery = c.searchTerm; tab = Tab.SEARCH; updateSearchBox(); load(true); buildTabs() }
        }
    }

    private fun loadCategories() {
        executor.execute {
            val list = runCatching { GifApi.categories(context) }.getOrNull() ?: return@execute
            main.post {
                categoriesLoaded = true
                categories.clear()
                categories.addAll(list.take(30))
                buildTabs()
            }
        }
    }

    private fun showMessage(text: String?) {
        message.text = text
        message.visibility = if (text == null) GONE else VISIBLE
    }

    private fun load(reset: Boolean) {
        val token = ++loadToken
        if (reset) {
            items.clear()
            nextPos = null
            adapter.notifyDataSetChanged()
            // a StaggeredGridLayoutManager keeps stale span state after a full reset and then lays out nothing
            grid.layoutManager = StaggeredGridLayoutManager(columns(), StaggeredGridLayoutManager.VERTICAL)
        }
        showMessage(null)
        when (tab) {
            Tab.RECENT -> {
                items.addAll(GifStore.recent(context, stickers))
                adapter.notifyDataSetChanged()
                if (items.isEmpty()) showMessage(context.getString(R.string.tasta_gif_no_recent))
                return
            }
            Tab.FAVOURITES -> {
                items.addAll(GifStore.favourites(context).filter { it.sticker == stickers })
                adapter.notifyDataSetChanged()
                if (items.isEmpty()) showMessage(context.getString(R.string.tasta_gif_no_favourites))
                return
            }
            else -> {}
        }
        if (!GifApi.hasKey(context)) {
            showMessage(context.getString(R.string.tasta_gif_no_key))
            message.setOnClickListener { openSettings() }
            return
        }
        message.setOnClickListener(null)
        loading = true
        progress.visibility = if (items.isEmpty()) VISIBLE else GONE
        val query = GifSearch.lastQuery
        val pos = nextPos
        val isSearch = tab == Tab.SEARCH && query.isNotEmpty()
        val st = stickers
        executor.execute {
            val result = runCatching {
                if (isSearch) GifApi.search(context, query, pos, st) else GifApi.featured(context, pos, st)
            }
            main.post {
                if (token != loadToken) return@post
                loading = false
                progress.visibility = GONE
                result.onSuccess { page ->
                    val start = items.size
                    items.addAll(page.items)
                    nextPos = page.next
                    adapter.notifyItemRangeInserted(start, page.items.size)
                    if (items.isEmpty()) showMessage(context.getString(R.string.tasta_gif_nothing_found))
                }.onFailure {
                    Log.w("GifPanel", "loading failed: $it")
                    if (items.isEmpty() && it is KeyRejectedException) {
                        showMessage(context.getString(R.string.tasta_gif_key_rejected, GifApi.provider(context).label))
                        message.setOnClickListener { openSettings() }
                    } else if (items.isEmpty()) {
                        showMessage(context.getString(R.string.tasta_gif_load_failed))
                        message.setOnClickListener { load(true) }
                    }
                }
            }
        }
    }

    private fun loadMore() {
        if (tab == Tab.RECENT || tab == Tab.FAVOURITES) return
        load(reset = false)
    }

    private fun openSettings() {
        val intent = Intent()
        intent.setClassName(context, "helium314.keyboard.settings.SettingsActivity")
        intent.putExtra("screen", "gifs")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        context.startActivity(intent)
    }

    // ------------------------------------------------------------------ sending

    private fun send(item: GifItem) {
        sendingOverlay.visibility = VISIBLE
        GifSender.send(context, ime.currentInputEditorInfo, { ime.currentInputConnection }, item,
            if (tab == Tab.SEARCH) GifSearch.lastQuery else null) { outcome ->
            sendingOverlay.visibility = GONE
            val msg = when (outcome) {
                GifSender.Outcome.SENT -> null
                GifSender.Outcome.LINK -> R.string.tasta_gif_sent_link
                GifSender.Outcome.CLIPBOARD -> R.string.tasta_gif_copied
                GifSender.Outcome.FAILED -> R.string.tasta_gif_send_failed
            }
            if (msg != null) KeyboardSwitcher.getInstance().showToast(context.getString(msg), false)
        }
    }

    private fun showItemMenu(anchor: View, item: GifItem) {
        val menu = PopupMenu(context, anchor)
        val fav = GifStore.isFavourite(context, item)
        menu.menu.add(0, 1, 0, if (fav) R.string.tasta_gif_unfavourite else R.string.tasta_gif_favourite)
        menu.menu.add(0, 2, 1, R.string.tasta_gif_send_link)
        if (tab == Tab.RECENT) menu.menu.add(0, 3, 2, R.string.tasta_gif_remove_recent)
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> {
                    GifStore.toggleFavourite(context, item)
                    if (tab == Tab.FAVOURITES) load(true)
                }
                2 -> ime.currentInputConnection?.let { ic -> ic.finishComposingText(); ic.commitText(item.full.url, 1) }
                3 -> { GifStore.removeRecent(context, item); load(true) }
            }
            true
        }
        runCatching { menu.show() }.onFailure {
            // popup menus need a window token; a toggle is a good fallback
            val nowFav = GifStore.toggleFavourite(context, item)
            KeyboardSwitcher.getInstance().showToast(context.getString(if (nowFav) R.string.tasta_gif_favourite_added else R.string.tasta_gif_favourite_removed), true)
        }
    }

    // ------------------------------------------------------------------ adapter

    private inner class GifAdapter : RecyclerView.Adapter<GifAdapter.Holder>() {
        inner class Holder(val frame: FrameLayout, val image: ImageView) : RecyclerView.ViewHolder(frame)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val frame = FrameLayout(parent.context).apply { setPadding(dp(2f), dp(2f), dp(2f), dp(2f)) }
            val image = ImageView(parent.context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = GradientDrawable().apply { cornerRadius = dp(8f).toFloat(); setColor(chipColor) }
                clipToOutline = true
            }
            frame.addView(image, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            return Holder(frame, image)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            val colWidth = (grid.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) / columns()
            val height = (colWidth * item.aspect).toInt().coerceIn(dp(60f), dp(260f))
            holder.frame.layoutParams = StaggeredGridLayoutManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
            if (item.sticker) holder.image.background = null
            holder.image.contentDescription = item.title
            GifImageLoader.load(context, item.preview.url, holder.image, colWidth)
            holder.frame.setOnClickListener { send(item) }
            holder.frame.setOnLongClickListener { showItemMenu(it, item); true }
        }

        override fun onViewRecycled(holder: Holder) {
            (holder.image.drawable as? android.graphics.drawable.Animatable)?.stop()
            holder.image.tag = null
            holder.image.setImageDrawable(null)
        }
    }
}
