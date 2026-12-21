package com.leon.be_nobat.ui.view_models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leon.be_nobat.domain.model.Appointment
import com.leon.be_nobat.domain.model.BookingInput
import com.leon.be_nobat.domain.model.Branch
import com.leon.be_nobat.domain.model.Provider
import com.leon.be_nobat.domain.model.Service
import com.leon.be_nobat.domain.model.Slot
import com.leon.be_nobat.domain.model.SlotsResponse
import com.leon.be_nobat.domain.usecase.CreateAppointmentUseCase
import com.leon.be_nobat.domain.usecase.GetSlotsUseCase
import com.leon.be_nobat.domain.usecase.ListBranchesUseCase
import com.leon.be_nobat.domain.usecase.ListBranchServicesUseCase
import com.leon.be_nobat.domain.usecase.ListProvidersUseCase
import com.leon.be_nobat.helpers.JalaliDateHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BookingUiState(
    val currentStep: Int = 1,
    val businessId: String = "",
    val branchId: String = "",
    val branches: List<Branch> = emptyList(),
    val services: List<Service> = emptyList(),
    val selectedServices: List<Service> = emptyList(),
    val providers: List<Provider> = emptyList(),
    val selectedProviderId: String? = null,
    val date: String = "",
    val slots: SlotsResponse? = null,
    val selectedSlot: Slot? = null,
    val phoneNumber: String = "",
    val note: String = "",
    val termsAccepted: Boolean = false,
    val loadingBranches: Boolean = false,
    val loadingServices: Boolean = false,
    val loadingProviders: Boolean = false,
    val loadingSlots: Boolean = false,
    val booking: Boolean = false,
    val bookedTrackingCode: String? = null,
    val bookedAppointment: Appointment? = null,
    val error: String? = null,
    val depositTrackingCode: String = "",
    val depositReceiptBase64: String? = null,
    val depositReceiptContentType: String? = null,
    val depositReceiptFileName: String? = null,
) {
    val selectedServiceIds: List<String> get() = selectedServices.map { it.id }
    val totalPrice: Double get() = slots?.totalPrice ?: selectedServices.sumOf { it.price }
    val totalDuration: Int get() = slots?.totalDurationMinutes ?: selectedServices.sumOf { it.durationMinutes }
    val selectedBranch: Branch? get() = branches.firstOrNull { it.id == branchId }
    val depositPercentage: Double get() = slots?.depositPercentage ?: selectedBranch?.depositPercentage ?: 0.0
    val isDepositRequired: Boolean get() = depositPercentage > 0.0
    val depositAmount: Double get() = slots?.depositAmount ?: if (isDepositRequired) Math.round(totalPrice * depositPercentage / 100.0).toDouble() else 0.0
    val depositCardNumber: String? get() = slots?.depositCardNumber ?: selectedBranch?.depositCardNumber
    val depositIban: String? get() = slots?.depositIban ?: selectedBranch?.depositIban
    val depositAccountHolder: String? get() = slots?.depositAccountHolder ?: selectedBranch?.depositAccountHolder
}

class BookingViewModel(
    private val listBranches: ListBranchesUseCase,
    private val listBranchServices: ListBranchServicesUseCase,
    private val listProviders: ListProvidersUseCase,
    private val getSlots: GetSlotsUseCase,
    private val createAppointment: CreateAppointmentUseCase,
) : ViewModel() {

    private var branchesJob: Job? = null
    private var servicesJob: Job? = null
    private var providersJob: Job? = null
    private var slotsJob: Job? = null

    private val _state = MutableStateFlow(BookingUiState(date = JalaliDateHelper.getTodayIso()))
    val state: StateFlow<BookingUiState> = _state.asStateFlow()

    fun setBusinessId(
        id: String,
        initialBranchId: String? = null,
        initialServiceId: String? = null,
        initialDate: String? = null,
        initialSlotStartsAt: String? = null,
        initialResourceId: String? = null,
    ) {
        val current = _state.value
        if (id.isBlank() || (id == current.businessId &&
                (current.branches.isNotEmpty() || branchesJob?.isActive == true))) return
        branchesJob?.cancel()
        servicesJob?.cancel()
        providersJob?.cancel()
        slotsJob?.cancel()
        val dateToUse = initialDate ?: JalaliDateHelper.getTodayIso()
        _state.value = BookingUiState(businessId = id, date = dateToUse, loadingBranches = true)
        branchesJob = loadBranches(id, initialBranchId, initialServiceId, dateToUse, initialSlotStartsAt, initialResourceId)
    }

    private fun loadBranches(
        businessId: String,
        initialBranchId: String? = null,
        initialServiceId: String? = null,
        initialDate: String? = null,
        initialSlotStartsAt: String? = null,
        initialResourceId: String? = null,
    ) = viewModelScope.launch {
        val result = listBranches(businessId)
        ensureActive()
        result.onSuccess { res ->
                val list = res.items
                val selected = if (!initialBranchId.isNullOrBlank()) {
                    list.firstOrNull { it.id == initialBranchId } ?: list.firstOrNull()
                } else {
                    list.firstOrNull()
                }
                _state.value = _state.value.copy(branches = list, branchId = selected?.id ?: "", loadingBranches = false)
                if (selected != null) {
                    servicesJob = loadServices(selected.id, initialServiceId, initialDate, initialSlotStartsAt, initialResourceId)
                }
            }
            .onFailure { e ->
                _state.value = _state.value.copy(loadingBranches = false, error = e.message)
            }
    }

    fun selectBranch(id: String) {
        val current = _state.value
        if (id == current.branchId && (current.services.isNotEmpty() || current.loadingServices)) return
        servicesJob?.cancel()
        providersJob?.cancel()
        slotsJob?.cancel()
        _state.value = current.copy(
            branchId = id,
            services = emptyList(),
            selectedServices = emptyList(),
            providers = emptyList(),
            selectedProviderId = null,
            slots = null,
            selectedSlot = null,
            loadingProviders = false,
            loadingSlots = false,
            depositTrackingCode = "",
            depositReceiptBase64 = null,
            depositReceiptContentType = null,
            depositReceiptFileName = null,
        )
        servicesJob = loadServices(id)
    }

    private fun loadServices(
        branchId: String,
        initialServiceId: String? = null,
        initialDate: String? = null,
        initialSlotStartsAt: String? = null,
        initialResourceId: String? = null,
    ) = viewModelScope.launch {
        _state.value = _state.value.copy(loadingServices = true)
        val result = listBranchServices(_state.value.businessId, branchId)
        ensureActive()
        result.onSuccess { res ->
                val services = res.items
                val matched = if (!initialServiceId.isNullOrBlank()) {
                    services.filter { it.id == initialServiceId }
                } else emptyList()
                val selected = if (matched.isNotEmpty()) {
                    matched
                } else {
                    val first = services.firstOrNull()
                    if (first != null && _state.value.selectedServices.isEmpty()) listOf(first) else _state.value.selectedServices
                }
                val dateToUse = initialDate ?: _state.value.date
                val stepToUse = if (matched.isNotEmpty()) 2 else _state.value.currentStep
                _state.value = _state.value.copy(
                    services = services,
                    selectedServices = selected,
                    loadingServices = false,
                    date = dateToUse,
                    currentStep = stepToUse,
                    selectedProviderId = initialResourceId ?: _state.value.selectedProviderId,
                )
                if (selected.isNotEmpty()) {
                    providersJob = loadProviders(initialSlotStartsAt)
                }
            }
            .onFailure { e ->
                _state.value = _state.value.copy(loadingServices = false, error = e.message)
            }
    }

    fun toggleService(service: Service) {
        if (_state.value.services.none { it.id == service.id }) return
        providersJob?.cancel()
        slotsJob?.cancel()
        val current = _state.value.selectedServices.toMutableList()
        if (current.any { it.id == service.id }) current.removeAll { it.id == service.id }
        else current.add(service)
        _state.value = _state.value.copy(
            selectedServices = current,
            loadingProviders = false,
            loadingSlots = false,
            providers = emptyList(),
            selectedProviderId = null,
            slots = null,
            selectedSlot = null,
        )
        if (current.isNotEmpty()) {
            providersJob = loadProviders()
        }
    }

    private fun loadProviders(initialSlotStartsAt: String? = null) = viewModelScope.launch {
        val s = _state.value
        if (s.selectedServiceIds.isEmpty()) return@launch
        _state.value = s.copy(loadingProviders = true)
        val result = listProviders(s.businessId, s.branchId, s.selectedServiceIds.joinToString(","))
        ensureActive()
        result.onSuccess { res ->
                val providers = res.items
                val autoSelectedProvider = if (s.selectedProviderId != null && providers.any { it.id == s.selectedProviderId }) {
                    s.selectedProviderId
                } else if (providers.size == 1) {
                    providers[0].id
                } else null
                _state.value = _state.value.copy(
                    providers = providers,
                    selectedProviderId = autoSelectedProvider,
                    loadingProviders = false
                )
                if (_state.value.date.isNotBlank()) {
                    loadSlots(initialSlotStartsAt)
                }
            }
            .onFailure { e ->
                _state.value = _state.value.copy(loadingProviders = false, error = e.message)
            }
    }

    fun selectProvider(id: String?) {
        val current = _state.value
        if (id == current.selectedProviderId && (current.loadingSlots || current.slots != null)) return
        _state.value = current.copy(selectedProviderId = id, slots = null, selectedSlot = null)
        loadSlots()
    }

    fun setDate(date: String) {
        val current = _state.value
        if (date == current.date && (current.loadingSlots || current.slots != null)) return
        _state.value = current.copy(date = date, slots = null, selectedSlot = null)
        loadSlots()
    }

    fun loadSlots(initialSlotStartsAt: String? = null) {
        val s = _state.value
        if (s.date.isBlank() || s.selectedServices.isEmpty() || s.loadingProviders) return
        slotsJob?.cancel()
        _state.value = s.copy(loadingSlots = true, slots = null, selectedSlot = null)
        slotsJob = viewModelScope.launch {
            val result = getSlots(s.businessId, s.branchId, s.selectedServiceIds.joinToString(","), s.date, s.selectedProviderId)
            ensureActive()
            result.onSuccess { response ->
                val autoSlot = response.slots.firstOrNull {
                    it.isAvailable && it.startsAt == initialSlotStartsAt &&
                        (s.selectedProviderId == null || it.resourceId == s.selectedProviderId)
                }
                _state.value = _state.value.copy(
                    slots = response,
                    selectedSlot = autoSlot,
                    loadingSlots = false,
                )
            }.onFailure { error ->
                _state.value = _state.value.copy(loadingSlots = false, error = error.message)
            }
        }
    }

    fun selectSlot(slot: Slot) {
        val current = _state.value
        if (slot.isAvailable && !current.loadingSlots && current.slots?.slots?.contains(slot) == true) {
            _state.value = current.copy(selectedSlot = slot)
        }
    }

    fun setStep(step: Int) {
        _state.value = _state.value.copy(currentStep = step)
    }

    fun setPhone(v: String) { _state.value = _state.value.copy(phoneNumber = v) }
    fun setNote(v: String) { _state.value = _state.value.copy(note = v) }
    fun setTerms(v: Boolean) { _state.value = _state.value.copy(termsAccepted = v) }
    fun setDepositTrackingCode(v: String) { _state.value = _state.value.copy(depositTrackingCode = v) }
    fun setDepositReceipt(base64: String?, contentType: String?, fileName: String?) {
        _state.value = _state.value.copy(
            depositReceiptBase64 = base64,
            depositReceiptContentType = contentType,
            depositReceiptFileName = fileName
        )
    }

    fun book() = viewModelScope.launch {
        val s = _state.value
        val slot = s.selectedSlot ?: return@launch
        if (s.booking || s.bookedTrackingCode != null) return@launch
        if (!s.termsAccepted) {
            _state.value = s.copy(error = "terms_required")
            return@launch
        }
        if (s.isDepositRequired && s.depositTrackingCode.isBlank() && s.depositReceiptBase64.isNullOrBlank()) {
            _state.value = s.copy(error = "deposit_required")
            return@launch
        }
        _state.value = s.copy(booking = true, error = null)
        val input = BookingInput(
            businessId = s.businessId,
            branchId = s.branchId,
            serviceIds = s.selectedServiceIds,
            resourceId = s.selectedProviderId ?: slot.resourceId,
            startsAt = slot.startsAt,
            phoneNumber = s.phoneNumber.ifBlank { null },
            customerNote = s.note.ifBlank { null },
            termsAccepted = s.termsAccepted,
            expectedPrice = s.slots?.totalPrice,
            expectedDurationMinutes = s.slots?.totalDurationMinutes,
            depositTrackingCode = s.depositTrackingCode.ifBlank { null },
            depositReceiptBase64 = s.depositReceiptBase64,
            depositReceiptContentType = s.depositReceiptContentType,
        )
        createAppointment(input)
            .onSuccess { appt ->
                _state.value = _state.value.copy(
                    booking = false,
                    bookedTrackingCode = appt.trackingCode,
                    bookedAppointment = appt
                )
            }
            .onFailure { e -> _state.value = _state.value.copy(booking = false, error = e.message) }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }
}
