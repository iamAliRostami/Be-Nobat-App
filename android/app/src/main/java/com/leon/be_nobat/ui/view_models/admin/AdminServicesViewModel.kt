package com.leon.be_nobat.ui.view_models.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.domain.model.ManagementBranch
import com.leon.be_nobat.domain.model.ManagementBusiness
import com.leon.be_nobat.domain.model.ManagementService
import com.leon.be_nobat.domain.repository.ManagementRepository
import com.leon.be_nobat.domain.usecase.AdminCreateServiceUseCase
import com.leon.be_nobat.domain.usecase.AdminListServicesUseCase
import com.leon.be_nobat.domain.usecase.AdminToggleServiceActiveUseCase
import com.leon.be_nobat.domain.usecase.AdminUpdateServiceUseCase
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AdminServicesUiState(
    val loading: Boolean = false,
    val items: List<ManagementService> = emptyList(),
    val filteredItems: List<ManagementService> = emptyList(),
    val businesses: List<ManagementBusiness> = emptyList(),
    val branches: List<ManagementBranch> = emptyList(),
    val businessNames: Map<String, String> = emptyMap(),
    val branchNames: Map<String, String> = emptyMap(),
    val resourceNames: Map<String, String> = emptyMap(),
    val selectedBusinessId: String? = null,
    val selectedBusinessName: String? = null,
    val selectedBranchId: String? = null,
    val selectedBranchName: String? = null,
    val total: Int = 0,
    val searchQuery: String = "",
    val error: String? = null,
    val message: String? = null,
) {
    val hasActiveFilters: Boolean
        get() = !selectedBusinessId.isNullOrBlank() || !selectedBranchId.isNullOrBlank() || searchQuery.isNotBlank()

    val filterBranches: List<ManagementBranch>
        get() = if (selectedBusinessId.isNullOrBlank()) branches else branches.filter { it.businessId == selectedBusinessId }
}

class AdminServicesViewModel(
    private val list: AdminListServicesUseCase,
    private val create: AdminCreateServiceUseCase,
    private val update: AdminUpdateServiceUseCase,
    private val toggle: AdminToggleServiceActiveUseCase,
    private val managementRepo: ManagementRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(AdminServicesUiState(loading = true))
    val state: StateFlow<AdminServicesUiState> = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        val s = _state.value
        _state.value = s.copy(loading = true, error = null)
        try {
            coroutineScope {
                val svcDeferred = async { list(q = null, includeInactive = true) }
                val bizDeferred = async { managementRepo?.listBusinesses(pageSize = 100)?.getOrNull()?.items.orEmpty() }
                val brDeferred = async { managementRepo?.listBranches(pageSize = 100)?.getOrNull()?.items.orEmpty() }
                val resDeferred = async { managementRepo?.listResources(pageSize = 200)?.getOrNull()?.items.orEmpty() }

                val svcResult = svcDeferred.await()
                val businesses = bizDeferred.await().sortedBy { it.name }
                val branches = brDeferred.await().sortedBy { it.name }
                val resources = resDeferred.await()

                svcResult.onSuccess { page: ApiPage<ManagementService> ->
                    val cur = _state.value
                    val bizMap = businesses.associate { it.id to it.name }
                    val brMap = branches.associate { it.id to it.name }
                    val resMap = resources.associate { it.id to it.name }
                    val filtered = applyFilters(
                        items = page.items,
                        query = cur.searchQuery,
                        businessId = cur.selectedBusinessId,
                        branchId = cur.selectedBranchId,
                        bizMap = bizMap,
                        brMap = brMap,
                        resMap = resMap,
                    )
                    _state.value = cur.copy(
                        loading = false,
                        items = page.items,
                        filteredItems = filtered,
                        businesses = businesses,
                        branches = branches,
                        businessNames = bizMap,
                        branchNames = brMap,
                        resourceNames = resMap,
                        total = page.total,
                    )
                }.onFailure { e ->
                    _state.value = _state.value.copy(loading = false, error = e.message)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.value = _state.value.copy(loading = false, error = e.message)
        }
    }

    fun setQuery(q: String) {
        val s = _state.value
        val filtered = applyFilters(s.items, q, s.selectedBusinessId, s.selectedBranchId, s.businessNames, s.branchNames, s.resourceNames)
        _state.value = s.copy(searchQuery = q, filteredItems = filtered)
    }

    fun setBusinessFilter(id: String?) {
        val s = _state.value
        val bizName = id?.let { bid -> s.businesses.firstOrNull { it.id == bid }?.name ?: s.businessNames[bid] }
        val keepBranch = id == null || s.branches.any { it.id == s.selectedBranchId && it.businessId == id }
        val nextBranchId = if (keepBranch) s.selectedBranchId else null
        val nextBranchName = if (keepBranch) s.selectedBranchName else null
        val filtered = applyFilters(s.items, s.searchQuery, id, nextBranchId, s.businessNames, s.branchNames, s.resourceNames)
        _state.value = s.copy(
            selectedBusinessId = id,
            selectedBusinessName = bizName,
            selectedBranchId = nextBranchId,
            selectedBranchName = nextBranchName,
            filteredItems = filtered,
        )
    }

    fun setBranchFilter(id: String?) {
        val s = _state.value
        val brName = id?.let { bid -> s.branches.firstOrNull { it.id == bid }?.name ?: s.branchNames[bid] }
        val filtered = applyFilters(s.items, s.searchQuery, s.selectedBusinessId, id, s.businessNames, s.branchNames, s.resourceNames)
        _state.value = s.copy(selectedBranchId = id, selectedBranchName = brName, filteredItems = filtered)
    }

    fun clearFilters() {
        val s = _state.value
        val filtered = applyFilters(s.items, "", null, null, s.businessNames, s.branchNames, s.resourceNames)
        _state.value = s.copy(
            selectedBusinessId = null,
            selectedBusinessName = null,
            selectedBranchId = null,
            selectedBranchName = null,
            searchQuery = "",
            filteredItems = filtered,
        )
    }

    fun toggleActive(id: String, active: Boolean) = viewModelScope.launch {
        toggle(id, active).onSuccess { updated ->
            val s = _state.value
            val items = s.items.map { if (it.id == id) updated else it }
            val filtered = applyFilters(items, s.searchQuery, s.selectedBusinessId, s.selectedBranchId, s.businessNames, s.branchNames, s.resourceNames)
            _state.value = s.copy(items = items, filteredItems = filtered, message = "updated")
        }.onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun createService(input: com.leon.be_nobat.domain.model.ManagementServiceInput) = viewModelScope.launch {
        create(input)
            .onSuccess { created ->
                val s = _state.value
                val items = listOf(created) + s.items
                val filtered = applyFilters(items, s.searchQuery, s.selectedBusinessId, s.selectedBranchId, s.businessNames, s.branchNames, s.resourceNames)
                _state.value = s.copy(items = items, filteredItems = filtered, message = "created")
            }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    fun updateService(id: String, input: com.leon.be_nobat.domain.model.ManagementServiceInput) = viewModelScope.launch {
        update(id, input)
            .onSuccess { updated ->
                val s = _state.value
                val items = s.items.map { if (it.id == id) updated else it }
                val filtered = applyFilters(items, s.searchQuery, s.selectedBusinessId, s.selectedBranchId, s.businessNames, s.branchNames, s.resourceNames)
                _state.value = s.copy(items = items, filteredItems = filtered, message = "updated")
            }
            .onFailure { e -> _state.value = _state.value.copy(error = e.message) }
    }

    private fun applyFilters(
        items: List<ManagementService>,
        query: String,
        businessId: String?,
        branchId: String?,
        bizMap: Map<String, String>,
        brMap: Map<String, String>,
        resMap: Map<String, String>,
    ): List<ManagementService> {
        var result = items
        if (!businessId.isNullOrBlank()) {
            result = result.filter { it.businessId == businessId }
        }
        if (!branchId.isNullOrBlank()) {
            result = result.filter { it.branchIds.contains(branchId) }
        }
        if (query.isNotBlank()) {
            val q = query.trim().lowercase()
            result = result.filter { svc ->
                svc.name.lowercase().contains(q) ||
                    svc.description.lowercase().contains(q) ||
                    (bizMap[svc.businessId]?.lowercase()?.contains(q) == true) ||
                    svc.branchIds.any { brMap[it]?.lowercase()?.contains(q) == true } ||
                    svc.resourceIds.any { resMap[it]?.lowercase()?.contains(q) == true }
            }
        }
        return result.sortedWith(compareBy<ManagementService> { it.sortOrder }.thenBy { it.name })
    }
}
