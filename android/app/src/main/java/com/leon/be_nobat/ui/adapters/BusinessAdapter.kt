package com.leon.be_nobat.ui.adapters

import android.content.Intent
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.leon.be_nobat.R
import com.leon.be_nobat.data.remote.BeNobatApiConfig
import com.leon.be_nobat.databinding.ItemBusinessBinding
import com.leon.be_nobat.domain.model.Business
import com.leon.be_nobat.helpers.PersianUtils
import com.leon.be_nobat.ui.activities.BookingActivity
import com.leon.be_nobat.ui.activities.BusinessDetailActivity
import java.util.Locale

class BusinessAdapter(
    private val onClick: (Business) -> Unit,
    private val onBookClick: ((Business) -> Unit)? = null,
    private val onViewReviewsClick: ((Business) -> Unit)? = null,
    private val onFavoriteToggle: (Business, Boolean) -> Unit,
    private val isFavorite: (String) -> Boolean = { false },
) : ListAdapter<Business, BusinessAdapter.VH>(DIFF) {

    companion object {
        private val FAVORITE_PAYLOAD = Any()
        val DIFF = object : DiffUtil.ItemCallback<Business>() {
            override fun areItemsTheSame(a: Business, b: Business) = a.id == b.id
            override fun areContentsTheSame(a: Business, b: Business) = a == b
        }

        private fun getCoverBackground(category: String): Int {
            return when {
                category.contains("دندان") -> R.drawable.bg_business_cover_blue
                category.contains("پزشک") || category.contains("درمان") || category.contains("کلینیک") -> R.drawable.bg_business_cover_blue
                category.contains("ماساژ") || category.contains("تندرست") || category.contains("ورزش") -> R.drawable.bg_business_cover_teal
                category.contains("زیبایی") || category.contains("پوست") || category.contains("ناخن") -> R.drawable.bg_business_cover_rose
                category.contains("پیرایش") || category.contains("مو") || category.contains("آموزش") || category.contains("زبان") -> R.drawable.bg_business_cover_purple
                else -> R.drawable.bg_business_cover_teal
            }
        }

        private fun getCoverIcon(category: String): String {
            return when {
                category.contains("دندان") -> "✚"
                category.contains("پزشک") || category.contains("درمان") -> "✚"
                category.contains("ماساژ") || category.contains("تندرست") -> "♧"
                category.contains("ورزش") -> "⚖"
                category.contains("پیرایش") || category.contains("مو") -> "✂"
                category.contains("دامپزشک") -> "🐾"
                category.contains("روان") || category.contains("مشاور") -> "⌁"
                category.contains("آموزش") || category.contains("زبان") -> "✦"
                else -> "✦"
            }
        }
    }

    inner class VH(val binding: ItemBusinessBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bindFavorite(item: Business) {
            binding.apply {
                val fav = isFavorite(item.id)
                btnFavorite.setImageResource(
                    if (fav) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline
                )
                androidx.core.widget.ImageViewCompat.setImageTintList(
                    btnFavorite,
                    android.content.res.ColorStateList.valueOf(
                        if (fav) Color.parseColor("#EF4444") else Color.WHITE
                    )
                )
                btnFavorite.contentDescription = root.context.getString(
                    if (fav) R.string.remove_favorite else R.string.add_to_favorites
                )
                btnFavorite.setOnClickListener { onFavoriteToggle(item, fav) }
            }
        }

        fun bind(item: Business) {
            binding.apply {
                val cat = item.category.trim()
                tvCategory.text = cat.ifBlank { root.context.getString(R.string.cat_all) }
                tvBusinessName.text = item.name
                val cityText = item.city.ifBlank { "ایران" }
                val distKm = item.distanceKm
                tvCity.text = if (distKm != null) {
                    val distLabel = if (distKm < 1.0) {
                        val meters = (distKm * 1000).toInt().coerceAtLeast(10)
                        root.context.getString(R.string.distance_m_format, PersianUtils.toPersianDigits(meters))
                    } else {
                        val formattedKm = PersianUtils.toPersianDigits(String.format(Locale.US, "%.1f", distKm))
                        root.context.getString(R.string.distance_km_format, formattedKm)
                    }
                    "$cityText • $distLabel"
                } else {
                    cityText
                }

                // Decorative Cover
                coverLayout.setBackgroundResource(getCoverBackground(cat))
                tvCoverIcon.text = getCoverIcon(cat)
                val resolvedHeader = BeNobatApiConfig.resolveMediaUrl(item.headerUrl)
                if (!resolvedHeader.isNullOrBlank()) {
                    ivCoverHeader.isVisible = true
                    tvCoverIcon.isVisible = false
                    ivCoverHeader.load(resolvedHeader) {
                        crossfade(true)
                        listener(
                            onError = { _, _ ->
                                ivCoverHeader.isVisible = false
                                tvCoverIcon.isVisible = true
                            }
                        )
                    }
                } else {
                    ivCoverHeader.isVisible = false
                    ivCoverHeader.setImageDrawable(null)
                    tvCoverIcon.isVisible = true
                }

                // Rating & Reviews
                if (item.rating != null && item.rating > 0) {
                    val rateFormatted = PersianUtils.toPersianDigits(String.format(Locale.US, "%.1f", item.rating))
                    tvRating.text = "★ $rateFormatted"
                    if (item.reviewCount > 0) {
                        tvReviewCount.isVisible = true
                        tvReviewCount.text = "(${root.context.getString(R.string.review_count, PersianUtils.toPersianDigits(item.reviewCount))})"
                    } else {
                        tvReviewCount.isVisible = false
                    }
                } else {
                    tvRating.text = root.context.getString(R.string.no_reviews_short)
                    tvReviewCount.isVisible = false
                }

                // Description
                tvDescription.isVisible = item.description.isNotBlank()
                tvDescription.text = item.description

                // Branch & Service Counts
                tvBranchCount.text = if (item.branchCount == 1) {
                    root.context.getString(R.string.branch_count_single)
                } else {
                    root.context.getString(R.string.branch_count, PersianUtils.toPersianDigits(item.branchCount))
                }
                tvServiceCount.text = if (item.serviceCount == 1) {
                    root.context.getString(R.string.service_count_single)
                } else {
                    root.context.getString(R.string.service_count, PersianUtils.toPersianDigits(item.serviceCount))
                }

                // Requires Approval
                tvRequiresApproval.isVisible = item.requiresApproval
                if (item.requiresApproval) {
                    tvRequiresApproval.setText(R.string.requires_approval)
                }

                bindFavorite(item)

                // Actions
                root.setOnClickListener { onClick(item) }
                btnBook.setOnClickListener {
                    if (onBookClick != null) {
                        onBookClick.invoke(item)
                    } else {
                        val intent = Intent(root.context, BookingActivity::class.java).apply {
                            putExtra("businessId", item.id)
                            putExtra("businessName", item.name)
                        }
                        root.context.startActivity(intent)
                    }
                }
                btnDetails.setOnClickListener {
                    if (onViewReviewsClick != null) {
                        onViewReviewsClick.invoke(item)
                    } else {
                        val intent = Intent(root.context, BusinessDetailActivity::class.java).apply {
                            putExtra("businessId", item.id)
                            putExtra("scrollToReviews", true)
                        }
                        root.context.startActivity(intent)
                    }
                }
            }
        }
    }

    fun refreshFavorites(changedIds: Set<String>) {
        if (changedIds.isEmpty()) return
        currentList.forEachIndexed { index, business ->
            if (business.id in changedIds) notifyItemChanged(index, FAVORITE_PAYLOAD)
        }
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it === FAVORITE_PAYLOAD }) {
            holder.bindFavorite(getItem(position))
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val inflater = LayoutInflater.from(parent.context)
        return VH(ItemBusinessBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(getItem(position))
    }
}