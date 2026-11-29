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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AdminBranchesUiState(
    val loading: Boolean = false,
    val items: List<ManagementBranch> = emptyList(),
    val filteredItems: List<ManagementBranch> = emptyList(),
    val searchQuery: String = "",
    val total: Int = 0,
    val error: String? = null,
    val message: String? = null,
)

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
                    filteredItems = applySearch(page.items, cur.searchQuery),
                    total = page.total,
                )
            }
            .onFailure { e -> _state.value = _state.value.copy(loading = false, error = e.message) }
    }

    fun setSearchQuery(query: String) {
        val cur = _state.value
        _state.value = cur.copy(
            searchQuery = query,
            filteredItems = applySearch(cur.items, query),
        )
    }

    private fun applySearch(items: List<ManagementBranch>, query: String): List<ManagementBranch> {
        if (query.isBlank()) return items
        val q = query.trim().lowercase()
        return items.filter { b ->
            b.name.lowercase().contains(q) ||
                (b.businessName?.lowercase()?.contains(q) == true) ||
                b.address.lowercase().contains(q)
        }
    }

    fun toggleActive(id: String, active: Boolean) = viewModelScope.launch {
        toggleUseCase(id, active).onSuccess { updated ->
            val cur = _state.value
            val items = cur.items.map { if (it.id == id) updated else it }
            _state.value = cur.copy(items = items, filteredItems = applySearch(items, cur.searchQuery), message = "updated")
        }.onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun create(input: com.leon.be_nobat.domain.model.ManagementBranchInput) = viewModelScope.launch {
        createUseCase(input)
            .onSuccess { created ->
                val cur = _state.value
                val items = listOf(created) + cur.items
                _state.value = cur.copy(items = items, filteredItems = applySearch(items, cur.searchQuery), message = "created")
            }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun update(id: String, input: com.leon.be_nobat.domain.model.ManagementBranchInput) = viewModelScope.launch {
        updateUseCase(id, input)
            .onSuccess { updated ->
                val cur = _state.value
                val items = cur.items.map { if (it.id == id) updated else it }
                _state.value = cur.copy(items = items, filteredItems = applySearch(items, cur.searchQuery), message = "updated")
            }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun delete(id: String) = viewModelScope.launch {
        deleteUseCase(id).onSuccess {
            val cur = _state.value
            val items = cur.items.filterNot { it.id == id }
            _state.value = cur.copy(items = items, filteredItems = applySearch(items, cur.searchQuery), message = "deleted")
        }.onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun approveBranch(id: String) = viewModelScope.launch {
        _state.value = _state.value.copy(loading = true, error = null, message = null)
        approveBranchUseCase(id).onSuccess { updated ->
            val cur = _state.value
            val items = cur.items.map { if (it.id == id) updated else it }
            _state.value = cur.copy(loading = false, items = items, filteredItems = applySearch(items, cur.searchQuery), message = "branch_approved")
        }.onFailure { e ->
            _state.value = _state.value.copy(loading = false, error = e.message)
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null, error = null)
    }
}
