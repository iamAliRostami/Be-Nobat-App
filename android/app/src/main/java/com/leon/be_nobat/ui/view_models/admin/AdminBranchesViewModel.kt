package com.leon.be_nobat.ui.view_models.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.domain.model.ManagementBranch
import com.leon.be_nobat.domain.usecase.AdminApproveBranchUseCase
import com.leon.be_nobat.domain.usecase.AdminCreateBranchUseCase
import com.leon.be_nobat.domain.usecase.AdminDeleteBranchUseCase
import com.leon.be_nobat.domain.usecase.AdminListBranchesUseCase
import com.leon.be_nobat.domain.usecase.AdminToggleBranchActiveUseCase
import com.leon.be_nobat.domain.usecase.AdminUpdateBranchUseCase
import com.leon.be_nobat.helpers.PersianUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AdminBranchesUiState(
    val loading: Boolean = false,
    val items: List<ManagementBranch> = emptyList(),
    val filteredItems: List<ManagementBranch> = emptyList(),
    val selectedTab: String = "",
    val searchQuery: String = "",
    val total: Int = 0,
    val error: String? = null,
    val message: String? = null,
) {
    val allCount: Int get() = items.size
    val pendingCount: Int get() = items.count { !it.isApproved }
    val activeCount: Int get() = items.count { it.isApproved && it.active }
    val disabledCount: Int get() = items.count { it.isApproved && !it.active }
}

class AdminBranchesViewModel(
    private val listUseCase: AdminListBranchesUseCase,
    private val createUseCase: AdminCreateBranchUseCase,
    private val updateUseCase: AdminUpdateBranchUseCase,
    private val toggleUseCase: AdminToggleBranchActiveUseCase,
    private val deleteUseCase: AdminDeleteBranchUseCase,
    private val approveBranchUseCase: AdminApproveBranchUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(AdminBranchesUiState(loading = true))
    val state: StateFlow<AdminBranchesUiState> = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = _state.value.copy(loading = true, error = null)
        listUseCase(includeInactive = true)
            .onSuccess { page: ApiPage<ManagementBranch> ->
                val cur = _state.value
                _state.value = cur.copy(
                    loading = false,
                    items = page.items,
                    filteredItems = applyFilters(page.items, cur.selectedTab, cur.searchQuery),
                    total = page.total,
                )
            }
            .onFailure { e -> _state.value = _state.value.copy(loading = false, error = e.message) }
    }

    fun setSelectedTab(tab: String) {
        val cur = _state.value
        _state.value = cur.copy(
            selectedTab = tab,
            filteredItems = applyFilters(cur.items, tab, cur.searchQuery),
        )
    }

    fun setSearchQuery(query: String) {
        val cur = _state.value
        _state.value = cur.copy(
            searchQuery = query,
            filteredItems = applyFilters(cur.items, cur.selectedTab, query),
        )
    }

    private fun applyFilters(
        items: List<ManagementBranch>,
        selectedTab: String,
        query: String,
    ): List<ManagementBranch> {
        var list = when (selectedTab) {
            "pending" -> items.filter { !it.isApproved }
            "active" -> items.filter { it.isApproved && it.active }
            "disabled" -> items.filter { it.isApproved && !it.active }
            else -> items
        }
        if (query.isNotBlank()) {
            val q = PersianUtils.toEnglishDigits(query).trim().lowercase()
            list = list.filter { b ->
                PersianUtils.toEnglishDigits(b.name).lowercase().contains(q) ||
                    PersianUtils.toEnglishDigits(b.businessName).lowercase().contains(q) ||
                    PersianUtils.toEnglishDigits(b.address).lowercase().contains(q) ||
                    PersianUtils.toEnglishDigits(b.phone).lowercase().contains(q)
            }
        }
        return list
    }

    fun toggleActive(id: String, active: Boolean) = viewModelScope.launch {
        toggleUseCase(id, active).onSuccess { updated ->
            val cur = _state.value
            val items = cur.items.map { if (it.id == id) updated else it }
            _state.value = cur.copy(items = items, filteredItems = applyFilters(items, cur.selectedTab, cur.searchQuery), message = "updated")
        }.onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun create(input: com.leon.be_nobat.domain.model.ManagementBranchInput) = viewModelScope.launch {
        createUseCase(input)
            .onSuccess { created ->
                val cur = _state.value
                val items = listOf(created) + cur.items
                _state.value = cur.copy(items = items, filteredItems = applyFilters(items, cur.selectedTab, cur.searchQuery), message = "created")
            }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun update(id: String, input: com.leon.be_nobat.domain.model.ManagementBranchInput) = viewModelScope.launch {
        updateUseCase(id, input)
            .onSuccess { updated ->
                val cur = _state.value
                val items = cur.items.map { if (it.id == id) updated else it }
                _state.value = cur.copy(items = items, filteredItems = applyFilters(items, cur.selectedTab, cur.searchQuery), message = "updated")
            }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun delete(id: String) = viewModelScope.launch {
        deleteUseCase(id).onSuccess {
            val cur = _state.value
            val items = cur.items.filterNot { it.id == id }
            _state.value = cur.copy(items = items, filteredItems = applyFilters(items, cur.selectedTab, cur.searchQuery), message = "deleted")
        }.onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun approveBranch(id: String) = viewModelScope.launch {
        _state.value = _state.value.copy(loading = true, error = null, message = null)
        approveBranchUseCase(id).onSuccess { updated ->
            val cur = _state.value
            val items = cur.items.map { if (it.id == id) updated else it }
            _state.value = cur.copy(loading = false, items = items, filteredItems = applyFilters(items, cur.selectedTab, cur.searchQuery), message = "branch_approved")
        }.onFailure { e ->
            _state.value = _state.value.copy(loading = false, error = e.message)
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null, error = null)
    }
}
