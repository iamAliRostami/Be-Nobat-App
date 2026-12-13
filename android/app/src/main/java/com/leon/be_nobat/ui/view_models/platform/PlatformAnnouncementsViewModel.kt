package com.leon.be_nobat.ui.view_models.platform

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leon.be_nobat.data.remote.BeNobatApiClient
import com.leon.be_nobat.domain.model.AnnouncementTargetBranchDto
import com.leon.be_nobat.domain.model.AnnouncementTargetBusinessDto
import com.leon.be_nobat.domain.model.AnnouncementTargetUserDto
import com.leon.be_nobat.domain.model.AnnouncementTargetsResponse
import com.leon.be_nobat.domain.model.PlatformAnnouncementDto
import com.leon.be_nobat.domain.usecase.PlatformListUsersUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

data class PlatformAnnouncementsUiState(
    val loading: Boolean = false,
    val isSending: Boolean = false,
    val sentSuccess: Boolean = false,
    val items: List<PlatformAnnouncementDto> = emptyList(),
    val users: List<AnnouncementTargetUserDto> = emptyList(),
    val businesses: List<AnnouncementTargetBusinessDto> = emptyList(),
    val branches: List<AnnouncementTargetBranchDto> = emptyList(),
    val error: String? = null,
    val successMessage: String? = null,
)

class PlatformAnnouncementsViewModel(
    private val apiClient: BeNobatApiClient,
    private val listUsersUseCase: PlatformListUsersUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(PlatformAnnouncementsUiState(loading = true))
    val state: StateFlow<PlatformAnnouncementsUiState> = _state.asStateFlow()

    init {
        load()
        loadTargets()
    }

    fun load() = viewModelScope.launch {
        _state.value = _state.value.copy(loading = true, error = null)
        apiClient.platformAnnouncements<List<PlatformAnnouncementDto>>()
            .onSuccess { list ->
                _state.value = _state.value.copy(
                    loading = false,
                    items = list,
                )
            }
            .onFailure { e ->
                _state.value = _state.value.copy(
                    loading = false,
                    error = e.message ?: "خطا در دریافت اعلانات",
                )
            }
    }

    fun loadTargets() = viewModelScope.launch {
        apiClient.platformAnnouncementTargets<AnnouncementTargetsResponse>()
            .onSuccess { res ->
                _state.value = _state.value.copy(
                    users = res.users,
                    businesses = res.businesses,
                    branches = res.branches,
                )
            }
            .onFailure {
                // Fallback: filter users locally to management-panel roles only
                val managementRoles = setOf("PlatformAdmin", "Owner", "Manager", "Staff")
                listUsersUseCase(pageSize = 200)
                    .onSuccess { page ->
                        val filtered = page.items
                            .filter { u -> u.roles.any { it in managementRoles } }
                            .map { u ->
                                AnnouncementTargetUserDto(
                                    id = u.id,
                                    displayName = u.displayName,
                                    phoneNumber = u.phoneNumber,
                                    email = u.email,
                                    roles = u.roles,
                                )
                            }
                        _state.value = _state.value.copy(users = filtered)
                    }
            }
    }

    fun sendAnnouncement(
        title: String,
        content: String,
        priority: String,
        targetUserId: String? = null,
        targetUserIds: List<String>? = null,
        targetBranchId: String? = null,
        targetBusinessId: String? = null,
    ) = viewModelScope.launch {
        if (title.isBlank()) {
            _state.value = _state.value.copy(error = "عنوان پیام را وارد نمایید.")
            return@launch
        }
        if (content.isBlank()) {
            _state.value = _state.value.copy(error = "متن پیام را وارد نمایید.")
            return@launch
        }

        _state.value = _state.value.copy(isSending = true, sentSuccess = false, error = null, successMessage = null)
        apiClient.platformCreateAnnouncement<JsonObject>(
            title = title,
            content = content,
            priority = priority,
            targetUserId = targetUserId,
            targetUserIds = targetUserIds,
            targetBranchId = targetBranchId,
            targetBusinessId = targetBusinessId,
        )
            .onSuccess {
                _state.value = _state.value.copy(
                    isSending = false,
                    sentSuccess = true,
                    successMessage = "پیام با موفقیت برای کاربران ارسال شد.",
                )
                load()
            }
            .onFailure { e ->
                _state.value = _state.value.copy(
                    isSending = false,
                    error = e.message ?: "خطا در ارسال پیام. لطفاً دوباره تلاش کنید.",
                )
            }
    }

    fun clearTransientState() {
        _state.value = _state.value.copy(sentSuccess = false, error = null, successMessage = null)
    }

    fun delete(id: String) = viewModelScope.launch {
        apiClient.platformDeleteAnnouncement(id)
            .onSuccess {
                val updated = _state.value.items.filterNot { it.id == id }
                _state.value = _state.value.copy(
                    items = updated,
                    successMessage = "پیام حذف شد.",
                )
            }
            .onFailure { e ->
                _state.value = _state.value.copy(error = e.message ?: "خطا در حذف پیام")
            }
    }
}
