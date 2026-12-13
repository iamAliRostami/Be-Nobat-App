package com.leon.be_nobat.helpers

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.leon.be_nobat.R

object SearchablePickerDialog {

    data class PickerItem<T>(
        val value: T,
        val label: String,
        val subtitle: String? = null,
    )

    fun <T> show(
        context: Context,
        title: String,
        items: List<PickerItem<T>>,
        selectedValue: T? = null,
        searchHint: String = "جست‌وجو...",
        emptyText: String = "موردی یافت نشد.",
        onSelected: (PickerItem<T>) -> Unit,
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_searchable_picker, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvPickerTitle)
        val etSearch = view.findViewById<TextInputEditText>(R.id.etPickerSearch)
        val rvItems = view.findViewById<RecyclerView>(R.id.rvPickerItems)
        val tvEmpty = view.findViewById<TextView>(R.id.tvPickerEmpty)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnPickerClose)

        tvTitle.text = title
        etSearch.hint = searchHint
        tvEmpty.text = emptyText

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(view)
            .create()

        val adapter = PickerAdapter(
            selectedValue = selectedValue,
            onClick = { item ->
                dialog.dismiss()
                onSelected(item)
            },
        )
        rvItems.layoutManager = LinearLayoutManager(context)
        rvItems.adapter = adapter

        fun applyFilter(query: String) {
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) {
                items
            } else {
                items.filter { item ->
                    item.label.lowercase().contains(q) ||
                        (item.subtitle?.lowercase()?.contains(q) == true)
                }
            }
            adapter.submit(filtered)
            tvEmpty.isVisible = filtered.isEmpty()
            rvItems.isVisible = filtered.isNotEmpty()
        }

        applyFilter("")

        etSearch.doAfterTextChanged { text ->
            applyFilter(text?.toString().orEmpty())
        }
        etSearch.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(v.windowToken, 0)
                true
            } else {
                false
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private class PickerAdapter<T>(
        private val selectedValue: T?,
        private val onClick: (PickerItem<T>) -> Unit,
    ) : RecyclerView.Adapter<PickerAdapter.VH>() {

        private var currentItems: List<PickerItem<T>> = emptyList()

        fun submit(newItems: List<PickerItem<T>>) {
            currentItems = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_searchable_picker, parent, false)
            return VH(v)
        }

        override fun getItemCount(): Int = currentItems.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = currentItems[position]
            val isSelected = item.value == selectedValue
            val ctx = holder.itemView.context

            holder.tvLabel.text = item.label
            holder.tvLabel.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)

            if (!item.subtitle.isNullOrBlank()) {
                holder.tvSubtitle.isVisible = true
                holder.tvSubtitle.text = item.subtitle
            } else {
                holder.tvSubtitle.isVisible = false
            }

            holder.ivCheck.isVisible = isSelected

            if (isSelected) {
                holder.card.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.colorSecondaryContainer))
                holder.card.strokeColor = ContextCompat.getColor(ctx, R.color.colorPrimary)
            } else {
                holder.card.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.colorSurface))
                holder.card.strokeColor = ContextCompat.getColor(ctx, R.color.colorOutlineVariant)
            }

            holder.card.setOnClickListener { onClick(item) }
        }

        class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val card: MaterialCardView = itemView.findViewById(R.id.cardPickerItem)
            val tvLabel: TextView = itemView.findViewById(R.id.tvPickerItemLabel)
            val tvSubtitle: TextView = itemView.findViewById(R.id.tvPickerItemSubtitle)
            val ivCheck: ImageView = itemView.findViewById(R.id.ivPickerItemCheck)
        }
    }
}
