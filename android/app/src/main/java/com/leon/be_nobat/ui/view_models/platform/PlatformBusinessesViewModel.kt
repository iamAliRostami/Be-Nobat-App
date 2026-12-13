package com.leon.be_nobat.ui.view_models.platform

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.domain.model.ManagementBusiness
import com.leon.be_nobat.domain.model.PlatformPlanAdjustInput
import com.leon.be_nobat.domain.usecase.PlatformAdjustBusinessPlanUseCase
import com.leon.be_nobat.domain.usecase.PlatformCreateBusinessUseCase
import com.leon.be_nobat.domain.usecase.PlatformDeleteBusinessUseCase
import com.leon.be_nobat.domain.usecase.PlatformListBusinessesUseCase
import com.leon.be_nobat.domain.usecase.PlatformToggleBusinessActiveUseCase
import com.leon.be_nobat.domain.usecase.PlatformUpdateBusinessUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PlatformBusinessesUiState(
    val loading: Boolean = false,
    val items: List<ManagementBusiness> = emptyList(),
    val filteredItems: List<ManagementBusiness> = emptyList(),
    val total: Int = 0,
    val searchQuery: String = "",
    val error: String? = null,
    val message: String? = null,
)

class PlatformBusinessesViewModel(
    private val list: PlatformListBusinessesUseCase,
    private val createUseCase: PlatformCreateBusinessUseCase,
    private val updateUseCase: PlatformUpdateBusinessUseCase,
    private val adjustPlanUseCase: PlatformAdjustBusinessPlanUseCase,
    private val toggle: PlatformToggleBusinessActiveUseCase,
    private val deleteUseCase: PlatformDeleteBusinessUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(PlatformBusinessesUiState(loading = true))
    val state: StateFlow<PlatformBusinessesUiState> = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        val s = _state.value
        _state.value = s.copy(loading = true, error = null)
        list(q = null, includeInactive = true)
            .onSuccess { page: ApiPage<ManagementBusiness> ->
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

    fun setSearchQuery(q: String) {
        val cur = _state.value
        _state.value = cur.copy(
            searchQuery = q,
            filteredItems = applySearch(cur.items, q),
        )
    }

    private fun applySearch(items: List<ManagementBusiness>, query: String): List<ManagementBusiness> {
        if (query.isBlank()) return items
        val q = query.trim().lowercase()
        return items.filter { b ->
            b.name.lowercase().contains(q) ||
                b.category.lowercase().contains(q) ||
                b.city.lowercase().contains(q) ||
                b.description.lowercase().contains(q) ||
                com.leon.be_nobat.helpers.PlatformPlanAdjustDialog.formatPlanName(b.planType).lowercase().contains(q)
        }
    }

    fun toggleActive(id: String, active: Boolean) = viewModelScope.launch {
        toggle(id, active).onSuccess { updated ->
            val cur = _state.value
            val items = cur.items.map { if (it.id == id) updated else it }
            _state.value = cur.copy(items = items, filteredItems = applySearch(items, cur.searchQuery), message = "updated")
        }.onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun create(input: com.leon.be_nobat.domain.model.ManagementBusinessInput) = viewModelScope.launch {
        createUseCase(input)
            .onSuccess { created ->
                val cur = _state.value
                val items = listOf(created) + cur.items
                _state.value = cur.copy(items = items, filteredItems = applySearch(items, cur.searchQuery), message = "created")
            }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun update(id: String, input: com.leon.be_nobat.domain.model.ManagementBusinessInput) = viewModelScope.launch {
        updateUseCase(id, input)
            .onSuccess { updated ->
                val cur = _state.value
                val items = cur.items.map { if (it.id == id) updated else it }
                _state.value = cur.copy(items = items, filteredItems = applySearch(items, cur.searchQuery), message = "updated")
            }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun adjustPlan(id: String, input: PlatformPlanAdjustInput) = viewModelScope.launch {
        adjustPlanUseCase(id, input)
            .onSuccess { updated ->
                val cur = _state.value
                val items = cur.items.map { if (it.id == id) updated else it }
                _state.value = cur.copy(items = items, filteredItems = applySearch(items, cur.searchQuery), message = "plan_updated")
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
}
