package com.leon.be_nobat.ui.view_models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.domain.model.Business
import com.leon.be_nobat.domain.model.Category
import com.leon.be_nobat.domain.model.TodaySlotItem
import com.leon.be_nobat.domain.usecase.GetCategoriesUseCase
import com.leon.be_nobat.domain.usecase.GetSlotsUseCase
import com.leon.be_nobat.domain.usecase.ListBranchesUseCase
import com.leon.be_nobat.domain.usecase.ListBranchServicesUseCase
import com.leon.be_nobat.domain.usecase.ListBusinessesUseCase
import com.leon.be_nobat.domain.usecase.ListFavoritesUseCase
import com.leon.be_nobat.domain.usecase.ToggleFavoriteUseCase
import com.leon.be_nobat.helpers.JalaliDateHelper
import com.leon.be_nobat.helpers.PersianUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class BusinessSortOption {
    DEFAULT,
    RATING,
    BRANCHES,
    SERVICES,
    NAME
}

data class HomeUiState(
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val rawItems: List<Business> = emptyList(),
    val items: List<Business> = emptyList(),
    val page: Int = 1,
    val total: Int = 0,
    val hasMore: Boolean = false,
    val query: String = "",
    val city: String = "",
    val category: String = "",
    val categories: List<Category> = emptyList(),
    val sortOption: BusinessSortOption = BusinessSortOption.DEFAULT,
    val filterInstantOnly: Boolean = false,
    val locationLat: Double? = null,
    val locationLng: Double? = null,
    val locationLabel: String? = null,
    val maxDistanceKm: Double? = null,
    val error: String? = null,
    val favoriteSnapshot: Map<String, Boolean> = emptyMap(),
    val loadingTodaySlots: Boolean = false,
    val todaySlotsRaw: List<TodaySlotItem> = emptyList(),
    val todaySlots: List<TodaySlotItem> = emptyList(),
    val todaySlotsCategoryFilter: String? = null,
    val todaySlotsCityFilter: String? = null,
    val todaySlotsError: String? = null,
    val todaySlotsDate: String = "",
    val todaySlotsForTomorrow: Boolean = false,
)

class HomeViewModel(
    private val listBusinesses: ListBusinessesUseCase,
    private val toggleFavorite: ToggleFavoriteUseCase,
    private val listFavorites: ListFavoritesUseCase? = null,
    private val getCategoriesUseCase: GetCategoriesUseCase? = null,
    private val listBranchesUseCase: ListBranchesUseCase? = null,
    private val listBranchServicesUseCase: ListBranchServicesUseCase? = null,
    private val getSlotsUseCase: GetSlotsUseCase? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var businessesJob: Job? = null
    private var categoriesJob: Job? = null
    private var todaySlotsJob: Job? = null
    private val slotsSemaphore = Semaphore(3)

    init {
        refresh(initial = true)
    }

    fun loadCategories() {
        val useCase = getCategoriesUseCase ?: return
        if (categoriesJob?.isActive == true) return
        categoriesJob = viewModelScope.launch {
            useCase.invoke().onSuccess { result ->
                val list = result.items.filter { it.kind.equals("Business", ignoreCase = true) }
                    .sortedBy { it.sortOrder }
                _state.value = _state.value.copy(
                    categories = if (list.isNotEmpty()) list else result.items
                )
            }
        }
    }

    fun refresh(initial: Boolean) {
        loadCategories()
        businessesJob?.cancel()
        businessesJob = viewModelScope.launch {
            _state.value = _state.value.copy(loading = initial, refreshing = !initial, error = null)
            val s = _state.value
            val favoritesRequest = async { listFavorites?.invoke() }
            val businessesResult = listBusinesses(
                q = s.query.ifBlank { null },
                city = s.city.ifBlank { null },
                category = s.category.ifBlank { null },
                page = 1,
                lat = s.locationLat,
                lng = s.locationLng,
                maxDistanceKm = s.maxDistanceKm,
            )
            val favMap = favoritesRequest.await()?.getOrNull()?.items
                ?.associate { it.id to true } ?: _state.value.favoriteSnapshot
            // Repositories may wrap cancellation in Result; do not publish obsolete responses.
            ensureActive()
            _state.value = _state.value.copy(favoriteSnapshot = favMap)
            businessesResult.onSuccess { page: ApiPage<Business> ->
                    val current = _state.value
                    val filtered = applyFilterAndSort(page.items, current.sortOption, current.filterInstantOnly, favMap)
                    _state.value = _state.value.copy(
                        loading = false, refreshing = false,
                        rawItems = page.items,
                        items = filtered,
                        favoriteSnapshot = favMap,
                        page = 1, total = page.total,
                        hasMore = page.items.size < page.total,
                        error = null,
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(loading = false, refreshing = false, error = e.message)
                }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (businessesJob?.isActive == true || s.loading || s.refreshing || !s.hasMore) return
        businessesJob = viewModelScope.launch {
            _state.value = s.copy(loading = true)
            val result = listBusinesses(
                q = s.query.ifBlank { null },
                city = s.city.ifBlank { null },
                category = s.category.ifBlank { null },
                page = s.page + 1,
                lat = s.locationLat,
                lng = s.locationLng,
                maxDistanceKm = s.maxDistanceKm,
            )
            ensureActive()
            result.onSuccess { page ->
                    val current = _state.value
                    val newRaw = current.rawItems + page.items
                    val filtered = applyFilterAndSort(newRaw, current.sortOption, current.filterInstantOnly, current.favoriteSnapshot)
                    _state.value = current.copy(
                        loading = false,
                        rawItems = newRaw,
                        items = filtered,
                        page = current.page + 1,
                        hasMore = newRaw.size < page.total,
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(loading = false, error = e.message)
                }
        }
    }

    fun updateQuery(q: String) {
        _state.value = _state.value.copy(query = q)
    }

    fun updateCity(city: String) {
        _state.value = _state.value.copy(city = city)
    }

    fun updateCategory(cat: String) {
        _state.value = _state.value.copy(category = cat)
    }

    fun setLocationFilter(lat: Double?, lng: Double?, label: String?, maxDistanceKm: Double?) {
        _state.value = _state.value.copy(
            locationLat = lat,
            locationLng = lng,
            locationLabel = label,
            maxDistanceKm = maxDistanceKm,
        )
        refresh(initial = true)
    }

    fun clearLocationFilter() {
        setLocationFilter(null, null, null, null)
    }

    fun setSortAndFilter(sortOption: BusinessSortOption, instantOnly: Boolean) {
        val s = _state.value
        val filtered = applyFilterAndSort(s.rawItems, sortOption, instantOnly, s.favoriteSnapshot)
        _state.value = s.copy(sortOption = sortOption, filterInstantOnly = instantOnly, items = filtered)
    }

    private fun applyFilterAndSort(
        source: List<Business>,
        sortOption: BusinessSortOption,
        instantOnly: Boolean,
        favorites: Map<String, Boolean> = _state.value.favoriteSnapshot,
    ): List<Business> {
        var result = if (instantOnly) source.filter { !it.requiresApproval } else source
        result = when (sortOption) {
            BusinessSortOption.DEFAULT -> result
            BusinessSortOption.RATING -> result.sortedByDescending { it.rating ?: 0.0 }
            BusinessSortOption.BRANCHES -> result.sortedByDescending { it.branchCount }
            BusinessSortOption.SERVICES -> result.sortedByDescending { it.serviceCount }
            BusinessSortOption.NAME -> result.sortedBy { it.name }
        }
        if (favorites.isNotEmpty() && _state.value.locationLat == null) {
            result = result.sortedByDescending { favorites[it.id] == true }
        }
        return result
    }

    fun loadTodaySlots(forTomorrow: Boolean = false) {
        val targetDate = if (forTomorrow) getTomorrowIso() else JalaliDateHelper.getTodayIso()
        todaySlotsJob?.cancel()
        todaySlotsJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                loadingTodaySlots = true,
                todaySlotsError = null,
                todaySlotsDate = targetDate,
                todaySlotsForTomorrow = forTomorrow,
            )
            try {
                var businesses = _state.value.rawItems
                if (businesses.isEmpty()) {
                    val pageRes = listBusinesses(null, null, null, page = 1)
                    businesses = pageRes.getOrNull()?.items.orEmpty()
                }

                val nowMillis = System.currentTimeMillis()

                // Check up to top 10 businesses
                val sampleBusinesses = businesses.take(10)
                val results = sampleBusinesses.map { biz ->
                    async {
                        slotsSemaphore.withPermit {
                            val businessSlots = mutableListOf<Pair<Long, TodaySlotItem>>()
                            ensureActive()
                            val branches = listBranchesUseCase?.invoke(biz.id)?.getOrNull()?.items.orEmpty()
                            val targetBranches = branches.take(2)
                            if (targetBranches.isEmpty()) return@withPermit businessSlots
                            for (branch in targetBranches) {
                                ensureActive()
                                val services = listBranchServicesUseCase?.invoke(biz.id, branch.id)?.getOrNull()?.items.orEmpty()
                                val selectedServices = services.take(3)
                                for (srv in selectedServices) {
                                    ensureActive()
                                    val slotsResp = getSlotsUseCase?.invoke(biz.id, branch.id, srv.id, targetDate, null)?.getOrNull()
                                    val rawSlots = slotsResp?.slots.orEmpty()
                                    for (slot in rawSlots) {
                                        if (!slot.isAvailable) {
                                            continue
                                        }
                                        val startMillis = JalaliDateHelper.parseIsoToCalendar(slot.startsAt)?.timeInMillis
                                        if (!forTomorrow && startMillis != null && startMillis <= nowMillis) {
                                            continue
                                        }
                                        val persianTime = JalaliDateHelper.formatIsoTime(slot.startsAt)
                                        businessSlots.add(
                                            (startMillis ?: Long.MAX_VALUE) to TodaySlotItem(
                                                businessId = biz.id,
                                                businessName = biz.name,
                                                city = biz.city,
                                                category = biz.category,
                                                branchId = branch.id,
                                                branchName = branch.name,
                                                serviceId = srv.id,
                                                serviceName = srv.name,
                                                serviceDurationMinutes = srv.durationMinutes,
                                                price = srv.price,
                                                currency = srv.currency,
                                                resourceId = slot.resourceId,
                                                resourceName = slot.resourceName,
                                                startsAt = slot.startsAt,
                                                endsAt = slot.endsAt,
                                                timeLabel = persianTime,
                                                requiresApproval = biz.requiresApproval,
                                            )
                                        )
                                    }
                                }
                            }
                            businessSlots
                        }
                    }
                }.awaitAll().flatten().sortedBy { it.first }.map { it.second }
                ensureActive()
                val cat = _state.value.todaySlotsCategoryFilter
                val cty = _state.value.todaySlotsCityFilter
                val filtered = results.filter { item ->
                    (cat.isNullOrBlank() || item.category.equals(cat, ignoreCase = true)) &&
                    (cty.isNullOrBlank() || item.city.equals(cty, ignoreCase = true))
                }
                _state.value = _state.value.copy(
                    loadingTodaySlots = false,
                    todaySlotsRaw = results,
                    todaySlots = filtered,
                    todaySlotsError = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loadingTodaySlots = false,
                    todaySlotsError = e.message,
                )
            }
        }
    }

    private fun getTomorrowIso(): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, 1)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    fun toggleFavoriteFor(businessId: String, isFav: Boolean) {
        viewModelScope.launch {
            toggleFavorite(businessId, isFav).onSuccess {
                val snap = _state.value.favoriteSnapshot.toMutableMap()
                val newFav = !isFav
                if (newFav) snap[businessId] = true else snap.remove(businessId)
                val reordered = applyFilterAndSort(_state.value.rawItems, _state.value.sortOption, _state.value.filterInstantOnly, snap)
                _state.value = _state.value.copy(favoriteSnapshot = snap, items = reordered)
            }
        }
    }

    fun refreshFavoritesOnly() {
        val useCase = listFavorites ?: return
        if (businessesJob?.isActive == true && _state.value.rawItems.isEmpty()) return
        viewModelScope.launch {
            useCase.invoke().onSuccess { favPage ->
                val favMap = favPage.items.associate { it.id to true }
                if (favMap != _state.value.favoriteSnapshot) {
                    val reordered = applyFilterAndSort(_state.value.rawItems, _state.value.sortOption, _state.value.filterInstantOnly, favMap)
                    _state.value = _state.value.copy(favoriteSnapshot = favMap, items = reordered)
                }
            }
        }
    }

    fun setTodaySlotsFilter(category: String?, city: String?) {
        val s = _state.value
        val cat = category?.takeIf { it.isNotBlank() && it != "all" }
        val cty = city?.takeIf { it.isNotBlank() && it != "all" }
        val filtered = s.todaySlotsRaw.filter { item ->
            (cat == null || item.category.equals(cat, ignoreCase = true)) &&
            (cty == null || item.city.equals(cty, ignoreCase = true))
        }
        _state.value = s.copy(
            todaySlotsCategoryFilter = cat,
            todaySlotsCityFilter = cty,
            todaySlots = filtered,
        )
    }

    fun clearTodaySlotsFilter() {
        setTodaySlotsFilter(null, null)
    }
}
