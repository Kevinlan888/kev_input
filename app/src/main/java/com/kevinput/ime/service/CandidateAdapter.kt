package com.kevinput.ime.service

import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.kevinput.ime.R

/**
 * Renders ONLY the exact [CandidatePageSlice] computed by [CandidatePaginator].
 * Each page re-numbers from Q./1., caps ultra-long words at [maxItemWidthPx] with END ellipsis,
 * and guarantees zero half-cut candidates on the right edge.
 */
class CandidateAdapter(
    private val onCandidateClick: (Int) -> Unit
) : RecyclerView.Adapter<CandidateAdapter.ViewHolder>() {

    private var pageItems: List<String> = emptyList()
    private var pageStartIndex: Int = 0
    private var maxItemWidthPx: Int = Int.MAX_VALUE
    private var useTopRowLetterLabels: Boolean = true
    private var selectedGlobalIndex: Int = 0
    private var fontSizeSp: Float = 20f
    private var textColor: Int = Color.WHITE
    private var indexColor: Int = Color.LTGRAY

    fun submitPage(
        slice: CandidatePageSlice,
        selectedGlobalIndex: Int,
        useTopRowLetterLabels: Boolean
    ) {
        this.pageItems = slice.items
        this.pageStartIndex = slice.startIndex
        this.maxItemWidthPx = slice.maxItemWidthPx.toInt().coerceAtLeast(1)
        this.selectedGlobalIndex = selectedGlobalIndex
        this.useTopRowLetterLabels = useTopRowLetterLabels
        notifyDataSetChanged()
    }

    fun setSelectedIndex(newGlobalIndex: Int) {
        if (pageItems.isEmpty()) return
        val prevLocal = selectedGlobalIndex - pageStartIndex
        val nextLocal = newGlobalIndex - pageStartIndex
        if (newGlobalIndex == selectedGlobalIndex) return
        selectedGlobalIndex = newGlobalIndex
        if (prevLocal in pageItems.indices) notifyItemChanged(prevLocal)
        if (nextLocal in pageItems.indices) notifyItemChanged(nextLocal)
    }

    fun updateAppearance(fontSizeSp: Float, textColor: Int, indexColor: Int) {
        if (this.fontSizeSp == fontSizeSp && this.textColor == textColor && this.indexColor == indexColor) {
            return
        }
        this.fontSizeSp = fontSizeSp
        this.textColor = textColor
        this.indexColor = indexColor
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_candidate, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val word = pageItems[position]
        val globalIndex = pageStartIndex + position
        holder.bind(word, position, globalIndex == selectedGlobalIndex)
    }

    override fun getItemCount(): Int = pageItems.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val textView: TextView = itemView.findViewById(R.id.tv_candidate_text)

        fun bind(word: String, localIndex: Int, isSelected: Boolean) {
            textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
            textView.maxWidth = maxItemWidthPx

            val activeTextColor = if (isSelected) Color.WHITE else textColor
            val activeIndexColor = if (isSelected) Color.parseColor("#DBEAFE") else indexColor
            textView.setTextColor(activeTextColor)

            val padH = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                if (isSelected) 6f else 3f,
                itemView.resources.displayMetrics
            ).toInt()
            val padV = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                2f,
                itemView.resources.displayMetrics
            ).toInt()

            if (isSelected) {
                textView.setBackgroundResource(R.drawable.bg_candidate_selected)
            } else {
                textView.background = null
            }
            textView.setPadding(padH, padV, padH, padV)

            val prefix = prefixFor(localIndex, useTopRowLetterLabels)
            val ssb = SpannableStringBuilder(prefix).append(word)
            ssb.setSpan(
                ForegroundColorSpan(activeIndexColor),
                0,
                prefix.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            textView.text = ssb

            itemView.setOnClickListener {
                val adapterPos = bindingAdapterPosition
                if (adapterPos != RecyclerView.NO_POSITION) {
                    onCandidateClick(pageStartIndex + adapterPos)
                }
            }
        }
    }

    companion object {
        val TOP_ROW_LABELS = arrayOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O")

        fun prefixFor(localIndex: Int, useTopRowLetterLabels: Boolean): String =
            if (useTopRowLetterLabels && localIndex in TOP_ROW_LABELS.indices) {
                "${TOP_ROW_LABELS[localIndex]}."
            } else {
                "${localIndex + 1}."
            }
    }
}
