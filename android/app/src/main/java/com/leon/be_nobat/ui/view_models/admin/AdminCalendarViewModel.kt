package com.leon.be_nobat.ui.view_models.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.domain.model.ManagementAppointment
import com.leon.be_nobat.domain.model.ManagementBranch
import com.leon.be_nobat.domain.model.ManagementBusiness
import com.leon.be_nobat.domain.model.ManagementResource
import com.leon.be_nobat.domain.usecase.AdminListAppointmentsUseCase
import com.leon.be_nobat.domain.usecase.AdminSetAppointmentStatusUseCase
import com.leon.be_nobat.helpers.JalaliDateHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class CalendarGridSlot(
    val time: String,
    val isActive: Boolean,
)

data class AdminCalendarUiState(
    val loading: Boolean = false,
    val items: List<ManagementAppointment> = emptyList(),
    val activeSlots: List<CalendarGridSlot>? = null,
    val businesses: List<ManagementBusiness> = emptyList(),
    val branches: List<ManagementBranch> = emptyList(),
    val resources: List<ManagementResource> = emptyList(),
    val selectedBusinessId: String? = null,
    val selectedBusinessName: String? = null,
    val selectedBranchId: String? = null,
    val selectedBranchName: String? = null,
    val selectedResourceId: String? = null,
    val selectedResourceName: String? = null,
    val total: Int = 0,
    val statusFilter: String? = null,
    val dateFilter: String = JalaliDateHelper.getTodayIso(),
    val allDates: Boolean = false,
    val customerId: String? = null,
    val customerName: String? = null,
    val searchQuery: String = "",
    val error: String? = null,
) {
    val hasActiveFilters: Boolean
        get() = !selectedBusinessId.isNullOrBlank() || !selectedBranchId.isNullOrBlank() || !selectedResourceId.isNullOrBlank()

    val filterBranches: List<ManagementBranch>
        get() = if (selectedBusinessId.isNullOrBlank()) branches else branches.filter { it.businessId == selectedBusinessId }

    val filterResources: List<ManagementResource>
        get() {
            val allowedBranches = filterBranches.map { it.id }.toSet()
            return resources.filter { r ->
                (selectedBranchId != null && r.branchId == selectedBranchId) ||
                    (selectedBranchId == null && r.branchId in allowedBranches)
            }
        }
}

class AdminCalendarViewModel(
    private val listAppointments: AdminListAppointmentsUseCase,
    private val setStatus: AdminSetAppointmentStatusUseCase,
    private val managementRepo: com.leon.be_nobat.domain.repository.ManagementRepository? = null,
    private val authRepo: com.leon.be_nobat.domain.repository.AuthRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(AdminCalendarUiState(loading = true))
    val state: StateFlow<AdminCalendarUiState> = _state.asStateFlow()

    private val changingIds = mutableSetOf<String>()
    private val rescheduledSmsIds = mutableSetOf<String>()
    private val _smsQueue = MutableStateFlow<List<ManagementAppointment>>(emptyList())
    val smsQueue = _smsQueue.asStateFlow()
    var smsPermissionPending = false
    fun isRescheduleSms(id: String): Boolean = id in rescheduledSmsIds
    fun acknowledgeSms(id: String) {
        if (_smsQueue.value.firstOrNull()?.id == id) {
            _smsQueue.value = _smsQueue.value.drop(1)
            rescheduledSmsIds.remove(id)
        }
    }

    private var loadJob: Job? = null
    private var isInitialized = false
    private var cachedUserId: String? = null

    private suspend fun currentUserId(): String? {
        cachedUserId?.let { return it }
        val id = authRepo?.cachedSession?.user?.id
            ?: authRepo?.getMe()?.getOrNull()?.id
        if (!id.isNullOrBlank()) cachedUserId = id
        return id
    }

    private fun pickDefaultBranch(
        branches: List<ManagementBranch>,
        resources: List<ManagementResource>,
        businessId: String?,
        userId: String?,
    ): ManagementBranch? {
        val candidates = branches.filter { businessId == null || it.businessId == businessId }
        if (!userId.isNullOrBlank()) {
            candidates.firstOrNull { b -> resources.any { r -> r.branchId == b.id && r.userId == userId } }?.let { return it }
        }
        return candidates.firstOrNull()
    }

    private fun pickDefaultResource(
        resources: List<ManagementResource>,
        branchId: String?,
        userId: String?,
    ): ManagementResource? {
        val candidates = resources.filter { branchId == null || it.branchId == branchId }
        if (!userId.isNullOrBlank()) {
            candidates.firstOrNull { it.userId == userId }?.let { return it }
        }
        return candidates.firstOrNull()
    }

    fun initFilters(initialStatus: String?, initialDate: String?, customerId: String? = null, customerName: String? = null) {
        val hasCustomer = !customerId.isNullOrBlank()
        val resolvedDate = if (!initialDate.isNullOrBlank()) initialDate else JalaliDateHelper.getTodayIso()
        val resolvedStatus = initialStatus?.ifBlank { null }
        _state.value = _state.value.copy(
            statusFilter = resolvedStatus,
            dateFilter = resolvedDate,
            allDates = hasCustomer, // show all dates for customer by default
            customerId = customerId?.ifBlank { null },
            customerName = customerName?.ifBlank { null },
        )
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val s = _state.value
            _state.value = s.copy(loading = true, error = null)
            val queryDate = if (s.allDates) null else s.dateFilter.ifBlank { null }

            val businesses = if (s.businesses.isNotEmpty()) s.businesses
            else managementRepo?.listBusinesses(pageSize = 100)?.getOrNull()?.items.orEmpty().sortedBy { it.name }
            val branches = if (s.branches.isNotEmpty()) s.branches
            else managementRepo?.listBranches(pageSize = 100)?.getOrNull()?.items.orEmpty().sortedBy { it.name }
            val resources = if (s.resources.isNotEmpty()) s.resources
            else managementRepo?.listResources(pageSize = 200)?.getOrNull()?.items.orEmpty().sortedBy { it.name }

            val userId = currentUserId()
            val effBiz = businesses.firstOrNull { it.id == s.selectedBusinessId } ?: businesses.firstOrNull()
            val effBranch = branches.firstOrNull { it.id == s.selectedBranchId && (effBiz == null || it.businessId == effBiz.id) }
                ?: pickDefaultBranch(branches, resources, effBiz?.id, userId)
            val effRes = resources.firstOrNull { it.id == s.selectedResourceId && (effBranch == null || it.branchId == effBranch.id) }
                ?: pickDefaultResource(resources, effBranch?.id, userId)

            listAppointments(
                businessId = effBiz?.id,
                branchId = effBranch?.id,
                resourceId = effRes?.id,
                date = queryDate,
                status = s.statusFilter,
                customerId = s.customerId,
                pageSize = 200,
            ).onSuccess { page: ApiPage<ManagementAppointment> ->
                val computedSlots = if (!s.allDates && s.statusFilter == null && queryDate != null) {
                    computeActiveSlots(
                        dateIso = queryDate,
                        businessIdFilter = effBiz?.id,
                        branchIdFilter = effBranch?.id,
                        resourceIdFilter = effRes?.id,
                        knownBranches = branches,
                        knownResources = resources,
                    )
                } else {
                    null
                }
                ensureActive()
                _state.value = _state.value.copy(
                    loading = false,
                    items = page.items,
                    activeSlots = computedSlots,
                    businesses = businesses,
                    branches = branches,
                    resources = resources,
                    selectedBusinessId = effBiz?.id,
                    selectedBusinessName = effBiz?.name,
                    selectedBranchId = effBranch?.id,
                    selectedBranchName = effBranch?.name,
                    selectedResourceId = effRes?.id,
                    selectedResourceName = effRes?.name,
                    total = page.total,
                    error = null,
                )
            }.onFailure { e ->
                ensureActive()
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = _state.value.copy(loading = false, error = e.message)
            }
        }
    }

    fun setStatusFilter(status: String?) {
        if (_state.value.statusFilter == status) return
        _state.value = _state.value.copy(statusFilter = status)
        load()
    }

    fun setDateFilter(date: String) {
        _state.value = _state.value.copy(dateFilter = date, allDates = false)
        load()
    }

    fun setAllDates(all: Boolean) {
        if (_state.value.allDates == all) return
        _state.value = _state.value.copy(allDates = all)
        load()
    }

    fun changeDay(offsetDays: Int) {
        if (offsetDays == 0) {
            _state.value = _state.value.copy(dateFilter = JalaliDateHelper.getTodayIso(), allDates = false)
        } else {
            val currentIso = _state.value.dateFilter.ifBlank { JalaliDateHelper.getTodayIso() }
            val cal = Calendar.getInstance()
            try {
                val parts = currentIso.split("-").mapNotNull { it.toIntOrNull() }
                if (parts.size == 3) {
                    cal.set(parts[0], parts[1] - 1, parts[2])
                }
            } catch (_: Exception) {}
            cal.add(Calendar.DAY_OF_YEAR, offsetDays)
            val newIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
            _state.value = _state.value.copy(dateFilter = newIso, allDates = false)
        }
        load()
    }

    fun setSearchQuery(q: String) { _state.value = _state.value.copy(searchQuery = q) }

    fun setBusinessFilter(id: String?) {
        val s = _state.value
        val biz = s.businesses.firstOrNull { it.id == id } ?: return
        val userId = cachedUserId ?: authRepo?.cachedSession?.user?.id
        val nextBranch = s.branches.firstOrNull { it.id == s.selectedBranchId && it.businessId == biz.id }
            ?: pickDefaultBranch(s.branches, s.resources, biz.id, userId)
        val nextRes = s.resources.firstOrNull { it.id == s.selectedResourceId && (nextBranch == null || it.branchId == nextBranch.id) }
            ?: pickDefaultResource(s.resources, nextBranch?.id, userId)
        _state.value = s.copy(
            selectedBusinessId = biz.id,
            selectedBusinessName = biz.name,
            selectedBranchId = nextBranch?.id,
            selectedBranchName = nextBranch?.name,
            selectedResourceId = nextRes?.id,
            selectedResourceName = nextRes?.name,
        )
        load()
    }

    fun setBranchFilter(id: String?) {
        val s = _state.value
        val branch = s.branches.firstOrNull { it.id == id } ?: return
        val userId = cachedUserId ?: authRepo?.cachedSession?.user?.id
        val nextRes = s.resources.firstOrNull { it.id == s.selectedResourceId && it.branchId == branch.id }
            ?: pickDefaultResource(s.resources, branch.id, userId)
        _state.value = s.copy(
            selectedBranchId = branch.id,
            selectedBranchName = branch.name,
            selectedResourceId = nextRes?.id,
            selectedResourceName = nextRes?.name,
        )
        load()
    }

    fun setResourceFilter(id: String?) {
        val s = _state.value
        val res = s.resources.firstOrNull { it.id == id } ?: return
        _state.value = s.copy(selectedResourceId = res.id, selectedResourceName = res.name)
        load()
    }

    fun clearFilters() {
        _state.value = _state.value.copy(
            selectedBusinessId = null,
            selectedBusinessName = null,
            selectedBranchId = null,
            selectedBranchName = null,
            selectedResourceId = null,
            selectedResourceName = null,
        )
        load()
    }

    fun changeStatus(id: String, newStatus: String) = viewModelScope.launch {
        val previous = _state.value.items.firstOrNull { it.id == id } ?: return@launch
        if (previous.status == newStatus || !changingIds.add(id)) return@launch
        try {
            setStatus(id, newStatus).onSuccess { updated ->
                if (updated.status != previous.status) _smsQueue.value = _smsQueue.value + updated
                _state.value = _state.value.copy(items = _state.value.items.map { if (it.id == id) updated else it })
                load()
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = _state.value.copy(error = e.message)
            }
        } finally { changingIds.remove(id) }
    }

    fun confirmAppointment(id: String, newStartsAt: String? = null, onResult: ((Boolean, String?) -> Unit)? = null) = viewModelScope.launch {
        val previous = _state.value.items.firstOrNull { it.id == id } ?: return@launch
        if (!changingIds.add(id)) return@launch
        try {
            setStatus(id, "Confirmed", newStartsAt).onSuccess { updated ->
                _smsQueue.value = _smsQueue.value + updated
                _state.value = _state.value.copy(items = _state.value.items.map { if (it.id == id) updated else it })
                load()
                onResult?.invoke(true, null)
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = _state.value.copy(error = e.message)
                onResult?.invoke(false, e.message)
            }
        } finally { changingIds.remove(id) }
    }

    suspend fun loadRescheduleSlots(appt: ManagementAppointment, dateIso: String): List<String> {
        val allSlots = computeActiveSlots(dateIso, branchIdFilter = appt.branchId, resourceIdFilter = appt.resourceId)
            ?.filter { it.isActive }?.map { it.time }
            ?: defaultHalfHourSlots()
        val relevantAppointments = _state.value.items.filter { other ->
            other.id != appt.id && other.branchId == appt.branchId && other.status != "Cancelled" &&
                (appt.resourceId == null || other.resourceId == appt.resourceId)
        }
        val occupiedTimes = relevantAppointments.mapNotNull { appointment ->
            val start = JalaliDateHelper.parseIsoToCalendar(appointment.startsAt)?.timeInMillis
            val end = JalaliDateHelper.parseIsoToCalendar(appointment.endsAt)?.timeInMillis
            if (start != null && end != null) start to end else null
        }
        if (occupiedTimes.isEmpty()) return allSlots
        return allSlots.filter { slot ->
            val slotIso = JalaliDateHelper.parseTimeToIso(dateIso, slot)
            val slotTime = JalaliDateHelper.parseIsoToCalendar(slotIso)?.timeInMillis ?: return@filter false
            val slotEnd = slotTime + 30 * 60 * 1000L
            occupiedTimes.none { (start, end) -> slotTime < end && slotEnd > start }
        }
    }

    suspend fun getBranches() = managementRepo?.listBranches(pageSize = 100)?.getOrNull()?.items ?: emptyList()
    suspend fun getServices(businessId: String? = null, branchId: String? = null) =
        managementRepo?.listServices(businessId = businessId, branchId = branchId, includeInactive = false, pageSize = 100)?.getOrNull()?.items ?: emptyList()
    suspend fun getResources(branchId: String? = null, businessId: String? = null) =
        managementRepo?.listResources(branchId = branchId, businessId = businessId, includeInactive = false, pageSize = 100)?.getOrNull()?.items ?: emptyList()

    fun moveAppointment(
        appointmentId: String,
        targetStartsAt: String,
        swapWithAppointmentId: String?,
        allowOverlap: Boolean,
        onResult: (Boolean, String?) -> Unit,
    ) = viewModelScope.launch {
        if (managementRepo == null) {
            onResult(false, "سرویس در دسترس نیست")
            return@launch
        }
        val input = com.leon.be_nobat.domain.model.ManagementMoveAppointmentInput(
            targetStartsAt = targetStartsAt,
            swapWithAppointmentId = swapWithAppointmentId,
            allowOverlap = allowOverlap,
        )
        managementRepo.moveAppointment(appointmentId, input).onSuccess { updated ->
            val queued = mutableListOf(updated)
            rescheduledSmsIds.add(updated.id)
            if (!swapWithAppointmentId.isNullOrBlank()) {
                managementRepo.getAppointment(swapWithAppointmentId).onSuccess { otherUpdated ->
                    queued.add(otherUpdated)
                    rescheduledSmsIds.add(otherUpdated.id)
                }
            }
            _smsQueue.value = _smsQueue.value + queued
            load()
            onResult(true, null)
        }.onFailure { e ->
            onResult(false, e.message)
        }
    }

    suspend fun getMoveDayData(
        branchId: String,
        businessId: String,
        resourceId: String?,
        dateIso: String,
        excludeAppointmentId: String,
    ): Pair<List<ManagementAppointment>, List<CalendarGridSlot>> {
        val repo = managementRepo ?: return emptyList<ManagementAppointment>() to emptyList()
        val appts = repo.listAppointments(
            branchId = branchId,
            date = dateIso,
            pageSize = 200,
        ).getOrNull()?.items.orEmpty()
            .filter {
                it.id != excludeAppointmentId &&
                    (it.status.equals("Pending", ignoreCase = true) || it.status.equals("Confirmed", ignoreCase = true)) &&
                    it.resourceId == resourceId
            }
        val slots = computeActiveSlots(
            dateIso = dateIso,
            businessIdFilter = businessId,
            branchIdFilter = branchId,
            resourceIdFilter = resourceId,
        ) ?: emptyList()
        return appts to slots
    }

    fun createWalkInAppointment(
        branchId: String,
        serviceIds: List<String>,
        resourceId: String?,
        startsAt: String,
        customerName: String?,
        phoneNumber: String?,
        note: String?,
        onResult: (Boolean, String?) -> Unit,
    ) = viewModelScope.launch {
        if (managementRepo == null) {
            onResult(false, "سرویس در دسترس نیست")
            return@launch
        }
        val cleanIds = serviceIds.filter { it.isNotBlank() }.distinct()
        val input = com.leon.be_nobat.domain.model.ManagementWalkInInput(
            branchId = branchId,
            serviceId = cleanIds.firstOrNull(),
            serviceIds = cleanIds,
            resourceId = resourceId,
            startsAt = startsAt,
            customerName = customerName,
            phoneNumber = phoneNumber,
            note = note,
        )
        managementRepo.createWalkInAppointment(input).onSuccess {
            load()
            onResult(true, null)
        }.onFailure { e ->
            onResult(false, e.message)
        }
    }

    private suspend fun computeActiveSlots(
        dateIso: String,
        businessIdFilter: String? = null,
        branchIdFilter: String? = null,
        resourceIdFilter: String? = null,
        knownBranches: List<ManagementBranch>? = null,
        knownResources: List<ManagementResource>? = null,
    ): List<CalendarGridSlot>? {
        val repo = managementRepo ?: return null
        val branches = (knownBranches ?: repo.listBranches(pageSize = 100).getOrNull()?.items.orEmpty())
            .filter { (businessIdFilter == null || it.businessId == businessIdFilter) && (branchIdFilter == null || it.id == branchIdFilter) }
        if (branches.isEmpty()) return null

        val availabilities = repo.listAvailability(pageSize = 500).getOrNull()?.items.orEmpty()
        val resources = knownResources ?: repo.listResources(pageSize = 200).getOrNull()?.items.orEmpty()
        val (dayOfWeekIndex, dayOfWeekName) = dayOfWeekForIso(dateIso) ?: return null

        val activeRanges = mutableListOf<Pair<Int, Int>>()
        for (branch in branches) {
            val branchResources = resources
                .filter { it.branchId == branch.id && it.active && (resourceIdFilter == null || it.id == resourceIdFilter) }
                .map { it.id }
            val targetResourceIds = if (resourceIdFilter != null) {
                branchResources.ifEmpty { listOf(resourceIdFilter) }
            } else {
                branchResources.ifEmpty { listOf("") }
            }

            for (resId in targetResourceIds) {
                val scoped = availabilities.filter { r ->
                    r.businessId == branch.businessId &&
                        (r.branchId == null || r.branchId == branch.id) &&
                        (r.resourceId == null || (resId.isNotEmpty() && r.resourceId == resId))
                }
                val applicable = scoped.filter { r ->
                    if (!r.effectiveDate.isNullOrBlank()) r.effectiveDate == dateIso
                    else r.dayOfWeek.equals(dayOfWeekName, ignoreCase = true)
                }

                var open = mutableListOf<Pair<Int, Int>>()
                var hasSchedule = false
                for (level in 0..2) {
                    fun levelOf(r: com.leon.be_nobat.domain.model.ManagementAvailability) =
                        if (resId.isNotEmpty() && r.resourceId == resId) 0 else if (r.branchId != null) 1 else 2

                    val atLevel = applicable.filter { it.isAvailable && levelOf(it) == level }
                    val dated = atLevel.filter { !it.effectiveDate.isNullOrBlank() }
                    val recurring = scoped.any { it.isAvailable && it.effectiveDate.isNullOrBlank() && levelOf(it) == level }
                    if (atLevel.isEmpty() && !recurring) continue
                    hasSchedule = true
                    val chosen = if (dated.isNotEmpty()) dated else atLevel.filter { it.effectiveDate.isNullOrBlank() }
                    chosen.forEach { r ->
                        val s = parseTimeMinutes(r.startsAt)
                        val e = parseTimeMinutes(r.endsAt, isEnd = true)
                        if (s < e) open.add(s to e)
                    }
                    break
                }

                if (!hasSchedule) {
                    val weekly = branch.weeklyHours?.filter { it.dayOfWeek == dayOfWeekIndex }.orEmpty()
                    if (branch.weeklyHours != null) {
                        weekly.forEach { w ->
                            val s = parseTimeMinutes(w.startsAt)
                            val e = parseTimeMinutes(w.endsAt, isEnd = true)
                            if (s < e) open.add(s to e)
                        }
                    } else {
                        val s = branch.openHour.coerceIn(0, 23) * 60
                        val e = if (branch.closeHour >= 24) 1440 else branch.closeHour.coerceIn(1, 23) * 60
                        if (s < e) open.add(s to e)
                    }
                }

                val blocks = applicable.filter { !it.isAvailable }.mapNotNull { r ->
                    val s = parseTimeMinutes(r.startsAt)
                    val e = parseTimeMinutes(r.endsAt, isEnd = true)
                    if (s < e) s to e else null
                }
                open = subtractIntervals(mergeIntervals(open), blocks)
                activeRanges.addAll(open)
            }
        }

        val merged = mergeIntervals(activeRanges)
        if (merged.isEmpty()) return emptyList()
        val minStart = (merged.first().first / 30) * 30
        val maxEnd = merged.last().second
        val slots = mutableListOf<CalendarGridSlot>()
        for (startMin in minStart until 1440 step 30) {
            val endMin = minOf(1440, startMin + 30)
            if (startMin >= maxEnd) break
            val inActive = merged.any { (s, e) -> startMin < e && endMin > s }
            slots.add(CalendarGridSlot("%02d:%02d".format(Locale.US, startMin / 60, startMin % 60), inActive))
        }
        return slots
    }

    private fun defaultHalfHourSlots(): List<String> {
        val slots = mutableListOf<String>()
        for (startMin in 600..1110 step 30) {
            slots.add("%02d:%02d".format(Locale.US, startMin / 60, startMin % 60))
        }
        return slots
    }

    private fun dayOfWeekForIso(dateIso: String): Pair<Int, String>? {
        val parts = dateIso.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return null
        val cal = Calendar.getInstance().apply {
            set(parts[0], parts[1] - 1, parts[2], 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> 0 to "Sunday"
            Calendar.MONDAY -> 1 to "Monday"
            Calendar.TUESDAY -> 2 to "Tuesday"
            Calendar.WEDNESDAY -> 3 to "Wednesday"
            Calendar.THURSDAY -> 4 to "Thursday"
            Calendar.FRIDAY -> 5 to "Friday"
            Calendar.SATURDAY -> 6 to "Saturday"
            else -> null
        }
    }

    private fun parseTimeMinutes(value: String, isEnd: Boolean = false): Int {
        val parts = value.trim().split(":").mapNotNull { it.toIntOrNull() }
        val h = parts.getOrElse(0) { 0 }.coerceIn(0, 24)
        val m = parts.getOrElse(1) { 0 }.coerceIn(0, 59)
        val s = parts.getOrElse(2) { 0 }.coerceIn(0, 59)
        if (isEnd && (h >= 24 || (h == 23 && m == 59 && s >= 59))) return 1440
        return h * 60 + m + if (isEnd && s > 0) 1 else 0
    }

    private fun mergeIntervals(intervals: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val sorted = intervals.filter { it.first < it.second }.sortedBy { it.first }
        val result = mutableListOf<Pair<Int, Int>>()
        for (item in sorted) {
            if (result.isEmpty() || result.last().second < item.first) result.add(item)
            else if (item.second > result.last().second) result[result.lastIndex] = result.last().first to item.second
        }
        return result
    }

    private fun subtractIntervals(source: List<Pair<Int, Int>>, blocks: List<Pair<Int, Int>>): MutableList<Pair<Int, Int>> {
        var current = source.toMutableList()
        for ((bs, be) in blocks) {
            val next = mutableListOf<Pair<Int, Int>>()
            for ((s, e) in current) {
                if (e <= bs || be <= s) {
                    next.add(s to e)
                } else {
                    if (s < bs) next.add(s to bs)
                    if (be < e) next.add(be to e)
                }
            }
            current = next
        }
        return current
    }
}
