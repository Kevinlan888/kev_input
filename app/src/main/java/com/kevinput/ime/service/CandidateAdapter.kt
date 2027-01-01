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

class CandidateAdapter(
    private val onCandidateClick: (Int) -> Unit,
    private val onNeedMoreCandidates: () -> Unit
) : RecyclerView.Adapter<CandidateAdapter.ViewHolder>() {

    private var candidates: List<String> = emptyList()
    private var quickSelectCount: Int = 7
    private var useTopRowLetterLabels: Boolean = true
    private var selectedIndex: Int = 0
    private var fontSizeSp: Float = 20f
    private var textColor: Int = Color.WHITE
    private var indexColor: Int = Color.LTGRAY

    fun submitCandidates(
        items: List<String>,
        quickSelectCount: Int,
        selectedIndex: Int = 0,
        useTopRowLetterLabels: Boolean = this.useTopRowLetterLabels
    ) {
        this.candidates = items
        this.quickSelectCount = quickSelectCount
        this.useTopRowLetterLabels = useTopRowLetterLabels
        this.selectedIndex = if (items.isEmpty()) 0 else selectedIndex.coerceIn(0, items.lastIndex)
        notifyDataSetChanged()
    }

    fun appendCandidates(
        allItems: List<String>,
        quickSelectCount: Int,
        useTopRowLetterLabels: Boolean = this.useTopRowLetterLabels
    ) {
        val oldSize = this.candidates.size
        this.candidates = allItems
        this.quickSelectCount = quickSelectCount
        this.useTopRowLetterLabels = useTopRowLetterLabels
        if (allItems.size > oldSize) {
            notifyItemRangeInserted(oldSize, allItems.size - oldSize)
        } else {
            notifyDataSetChanged()
        }
    }

    fun setSelectedIndex(newIndex: Int) {
        if (candidates.isEmpty()) return
        val clamped = newIndex.coerceIn(0, candidates.lastIndex)
        if (clamped == selectedIndex) return
        val previous = selectedIndex
        selectedIndex = clamped
        notifyItemChanged(previous)
        notifyItemChanged(clamped)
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
        val word = candidates[position]
        holder.bind(word, position, position == selectedIndex)
        if (position >= candidates.size - 5 && candidates.isNotEmpty()) {
            holder.itemView.post { onNeedMoreCandidates() }
        }
    }

    override fun getItemCount(): Int = candidates.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val textView: TextView = itemView.findViewById(R.id.tv_candidate_text)

        fun bind(word: String, position: Int, isSelected: Boolean) {
            textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
            val activeTextColor = if (isSelected) Color.WHITE else textColor
            val activeIndexColor = if (isSelected) Color.parseColor("#DBEAFE") else indexColor
            textView.setTextColor(activeTextColor)

            if (isSelected) {
                textView.setBackgroundResource(R.drawable.bg_candidate_selected)
                textView.setPadding(12, 4, 12, 4)
            } else {
                textView.background = null
                textView.setPadding(4, 4, 4, 4)
            }

            if (position < quickSelectCount) {
                val prefix = if (useTopRowLetterLabels && position in TOP_ROW_LABELS.indices) {
                    "${TOP_ROW_LABELS[position]}."
                } else {
                    "${position + 1}."
                }
                val ssb = SpannableStringBuilder(prefix).append(word)
                ssb.setSpan(
                    ForegroundColorSpan(activeIndexColor),
                    0,
                    prefix.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                textView.text = ssb
            } else {
                textView.text = word
            }

            itemView.setOnClickListener {
                val adapterPos = bindingAdapterPosition
                if (adapterPos != RecyclerView.NO_POSITION) {
                    onCandidateClick(adapterPos)
                }
            }
        }
    }

    companion object {
        val TOP_ROW_LABELS = arrayOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O")
    }
}
