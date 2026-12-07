package com.leon.be_nobat.ui.adapters

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

/** A single retained section; business rows in the adjacent adapter remain recyclable. */
class HomeSectionAdapter(private val view: View) : RecyclerView.Adapter<HomeSectionAdapter.Holder>() {
    class Holder(view: View) : RecyclerView.ViewHolder(view)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(view).apply {
        setIsRecyclable(false)
    }
    override fun onBindViewHolder(holder: Holder, position: Int) = Unit
    override fun getItemCount() = 1
}
