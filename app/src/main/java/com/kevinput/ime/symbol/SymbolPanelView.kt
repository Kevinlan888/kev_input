package com.kevinput.ime.symbol

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kevinput.ime.R

/**
 * Embedded SYM symbol drawer positioned directly above the candidate bar.
 * Renders category tabs, page indicator, close button, and a configurable
 * 3xN (5/7/10 columns) rounded symbol grid with top-left key hints and D-pad focus border.
 */
class SymbolPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    var onSymbolSelected: ((String) -> Unit)? = null
    var onPageSelected: ((Int) -> Unit)? = null
    var onCloseRequested: (() -> Unit)? = null

    private val panelContainer: LinearLayout
    private val tabsContainer: LinearLayout
    private val pageTextView: TextView
    private val closeButton: TextView
    private val recyclerView: RecyclerView

    private var isDarkTheme: Boolean = true
    private var spanCount: Int = 5
    private val gridAdapter = SymbolGridAdapter()

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(R.layout.view_symbol_panel, this, true)

        panelContainer = findViewById(R.id.symbol_panel_container)
        tabsContainer = findViewById(R.id.symbol_tabs_container)
        pageTextView = findViewById(R.id.tv_symbol_page)
        closeButton = findViewById(R.id.btn_symbol_close)
        recyclerView = findViewById(R.id.rv_symbols)

        recyclerView.layoutManager = GridLayoutManager(context, spanCount)
        recyclerView.adapter = gridAdapter
        recyclerView.itemAnimator = null

        closeButton.setOnClickListener {
            onCloseRequested?.invoke()
        }
    }

    fun applyTheme(dark: Boolean) {
        isDarkTheme = dark
        panelContainer.setBackgroundResource(
            if (dark) R.drawable.bg_symbol_panel_dark else R.drawable.bg_symbol_panel_light
        )
        val mutedColor = if (dark) Color.parseColor("#9CA3AF") else Color.parseColor("#6B7280")
        pageTextView.setTextColor(mutedColor)
        closeButton.setTextColor(mutedColor)
        gridAdapter.notifyDataSetChanged()
    }

    fun render(state: SymbolPanelState) {
        if (!state.isVisible) {
            visibility = View.GONE
            return
        }
        visibility = View.VISIBLE

        if (spanCount != state.columns) {
            spanCount = state.columns
            (recyclerView.layoutManager as? GridLayoutManager)?.spanCount = spanCount
        }

        renderTabs(state.pages, state.pageIndex)
        pageTextView.text = "${state.pageIndex + 1}/${state.pages.size.coerceAtLeast(1)}"

        val items = state.currentPage()?.items ?: emptyList()
        gridAdapter.submit(items, state.focusedIndex)
    }

    private fun renderTabs(pages: List<SymbolPage>, activeIndex: Int) {
        tabsContainer.removeAllViews()
        val activeColor = if (isDarkTheme) Color.parseColor("#60A5FA") else Color.parseColor("#2563EB")
        val inactiveColor = if (isDarkTheme) Color.parseColor("#9CA3AF") else Color.parseColor("#6B7280")

        pages.forEachIndexed { index, page ->
            val tab = TextView(context).apply {
                text = page.category
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(16, 4, 16, 4)
                setTextColor(if (index == activeIndex) activeColor else inactiveColor)
                setTypeface(null, if (index == activeIndex) Typeface.BOLD else Typeface.NORMAL)
                setOnClickListener { onPageSelected?.invoke(index) }
            }
            tabsContainer.addView(tab)
        }
    }

    private inner class SymbolGridAdapter : RecyclerView.Adapter<SymbolGridAdapter.CellViewHolder>() {

        private var items: List<SymbolItem> = emptyList()
        private var focusedIndex: Int = 0

        fun submit(newItems: List<SymbolItem>, newFocusedIndex: Int) {
            items = newItems
            focusedIndex = newFocusedIndex
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CellViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_symbol_cell, parent, false)
            return CellViewHolder(view)
        }

        override fun onBindViewHolder(holder: CellViewHolder, position: Int) {
            holder.bind(items[position], position == focusedIndex)
        }

        override fun getItemCount(): Int = items.size

        inner class CellViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val cellRoot: View = itemView.findViewById(R.id.symbol_cell_root)
            private val keyHint: TextView = itemView.findViewById(R.id.tv_key_hint)
            private val symbolText: TextView = itemView.findViewById(R.id.tv_symbol)

            fun bind(item: SymbolItem, focused: Boolean) {
                keyHint.text = item.keyLabel
                symbolText.text = item.symbol

                val bgRes = when {
                    focused && isDarkTheme -> R.drawable.bg_symbol_cell_focused_dark
                    focused && !isDarkTheme -> R.drawable.bg_symbol_cell_focused_light
                    isDarkTheme -> R.drawable.bg_symbol_cell_dark
                    else -> R.drawable.bg_symbol_cell_light
                }
                cellRoot.setBackgroundResource(bgRes)

                val mainTextColor = if (isDarkTheme) Color.parseColor("#F3F4F6") else Color.parseColor("#111827")
                val hintColor = if (isDarkTheme) Color.parseColor("#9CA3AF") else Color.parseColor("#6B7280")
                symbolText.setTextColor(mainTextColor)
                keyHint.setTextColor(hintColor)

                cellRoot.setOnClickListener {
                    onSymbolSelected?.invoke(item.symbol)
                }
            }
        }
    }
}
