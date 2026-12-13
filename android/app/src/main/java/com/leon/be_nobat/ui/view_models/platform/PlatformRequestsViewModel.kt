package com.leon.be_nobat.ui.view_models.platform

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.domain.model.BusinessRequest
import com.leon.be_nobat.domain.usecase.PlatformApproveBusinessRequestUseCase
import com.leon.be_nobat.domain.usecase.PlatformListBusinessRequestsUseCase
import com.leon.be_nobat.domain.usecase.PlatformRejectBusinessRequestUseCase
import com.leon.be_nobat.domain.model.PlatformPricing
import com.leon.be_nobat.domain.model.PlatformPricingInput
import com.leon.be_nobat.domain.usecase.PlatformGetPricingUseCase
import com.leon.be_nobat.domain.usecase.PlatformUpdatePricingUseCase
import com.leon.be_nobat.helpers.PersianUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PlatformRequestsUiState(
    val loading: Boolean = false,
    val items: List<BusinessRequest> = emptyList(),
    val total: Int = 0,
    val selectedTab: String = "",
    val searchQuery: String = "",
    val error: String? = null,
    val message: String? = null,
    val pricing: PlatformPricing = PlatformPricing(),
    val savingPricing: Boolean = false,
) {
    val allCount: Int get() = items.size
    val pendingCount: Int get() = items.count { it.status.equals("Pending", ignoreCase = true) }
    val approvedCount: Int get() = items.count { it.status.equals("Approved", ignoreCase = true) }
    val rejectedCount: Int get() = items.count { it.status.equals("Rejected", ignoreCase = true) }

    val filteredItems: List<BusinessRequest>
        get() {
            var list = items
            if (selectedTab.isNotBlank()) {
                list = list.filter { it.status.equals(selectedTab, ignoreCase = true) }
            }
            if (searchQuery.isNotBlank()) {
                val q = PersianUtils.toEnglishDigits(searchQuery).trim().lowercase()
                list = list.filter {
                    PersianUtils.toEnglishDigits(it.businessName).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.city).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.category).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.contactPhone).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.applicantName).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.applicantPhone).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.userDisplayName).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.userPhoneNumber).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.firstBranchName).lowercase().contains(q) ||
                        PersianUtils.toEnglishDigits(it.firstBranchAddress).lowercase().contains(q)
                }
            }
            return list
        }
}

class PlatformRequestsViewModel(
    private val listUseCase: PlatformListBusinessRequestsUseCase,
    private val approveUseCase: PlatformApproveBusinessRequestUseCase,
    private val rejectUseCase: PlatformRejectBusinessRequestUseCase,
    private val getPricingUseCase: PlatformGetPricingUseCase,
    private val updatePricingUseCase: PlatformUpdatePricingUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(PlatformRequestsUiState(loading = true))
    val state: StateFlow<PlatformRequestsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() = viewModelScope.launch {
        val s = _state.value
        _state.value = s.copy(loading = true, error = null)
        loadPricing()
        listUseCase(status = null, q = null, page = 1, pageSize = 200)
            .onSuccess { page: ApiPage<BusinessRequest> ->
                _state.value = _state.value.copy(
                    loading = false,
                    items = page.items,
                    total = page.total,
                )
            }
            .onFailure { e ->
                _state.value = _state.value.copy(loading = false, error = e.message)
            }
    }

    fun setSelectedTab(status: String) {
        _state.value = _state.value.copy(selectedTab = status)
    }

    fun setQuery(q: String) {
        _state.value = _state.value.copy(searchQuery = q)
    }

    fun approve(id: String, planType: String? = null) = viewModelScope.launch {
        _state.value = _state.value.copy(loading = true, error = null, message = null)
        approveUseCase(id, planType)
            .onSuccess {
                load()
                _state.value = _state.value.copy(message = "approved")
            }
            .onFailure { e ->
                _state.value = _state.value.copy(loading = false, error = e.message)
            }
    }

    fun reject(id: String, note: String?) = viewModelScope.launch {
        _state.value = _state.value.copy(loading = true, error = null, message = null)
        rejectUseCase(id, note)
            .onSuccess {
                load()
                _state.value = _state.value.copy(message = "rejected")
            }
            .onFailure { e ->
                _state.value = _state.value.copy(loading = false, error = e.message)
            }
    }

    fun loadPricing() = viewModelScope.launch {
        getPricingUseCase()
            .onSuccess { pricing -> _state.value = _state.value.copy(pricing = pricing) }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun updatePricing(input: PlatformPricingInput) = viewModelScope.launch {
        _state.value = _state.value.copy(savingPricing = true, error = null, message = null)
        updatePricingUseCase(input)
            .onSuccess { updated ->
                _state.value = _state.value.copy(savingPricing = false, pricing = updated, message = "pricing_updated")
            }
            .onFailure { e ->
                _state.value = _state.value.copy(savingPricing = false, error = e.message)
            }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null, error = null)
    }
}
