package com.leon.be_nobat.domain.repository

import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.data.remote.ApiItems
import com.leon.be_nobat.domain.model.ManagementAnalyticsSummary
import com.leon.be_nobat.domain.model.ManagementAppointment
import com.leon.be_nobat.domain.model.ManagementAvailability
import com.leon.be_nobat.domain.model.ManagementBranch
import com.leon.be_nobat.domain.model.ManagementBranchService
import com.leon.be_nobat.domain.model.ManagementBusiness
import com.leon.be_nobat.domain.model.ManagementContext
import com.leon.be_nobat.domain.model.ManagementCustomerReview
import com.leon.be_nobat.domain.model.ManagementDashboard
import com.leon.be_nobat.domain.model.ManagementMembership
import com.leon.be_nobat.domain.model.ManagementPerson
import com.leon.be_nobat.domain.model.ManagementResource
import com.leon.be_nobat.domain.model.ManagementReview
import com.leon.be_nobat.domain.model.ManagementService
import com.leon.be_nobat.domain.model.ManagementStatusInput
import com.leon.be_nobat.domain.model.ManagementAvailabilityInput
import com.leon.be_nobat.domain.model.ManagementBranchInput
import com.leon.be_nobat.domain.model.ManagementBusinessInput
import com.leon.be_nobat.domain.model.ManagementMembershipInput
import com.leon.be_nobat.domain.model.ManagementResourceInput
import com.leon.be_nobat.domain.model.ManagementServiceInput
import com.leon.be_nobat.domain.model.ManagementModerationInput
import com.leon.be_nobat.domain.model.ManagementReplyInput
import com.leon.be_nobat.domain.model.ManagementCustomerReviewInput
import com.leon.be_nobat.domain.model.ManagementResourceServicesInput
import com.leon.be_nobat.domain.model.ManagementBranchServiceInput
import com.leon.be_nobat.domain.model.ManagementTeamMemberInput
import com.leon.be_nobat.domain.model.ManagementCustomerInput

/**
 * Admin/business-management endpoints (`api v1 admin`). Visible to
 * PlatformAdmin + Owner + Manager + Staff (Staff only for appointment reads
 * and status changes on their own assignments).
 */
interface ManagementRepository {
    // overview
    suspend fun dashboard(): Result<ManagementDashboard>
    suspend fun analytics(
        businessId: String? = null,
        branchId: String? = null,
        resourceId: String? = null,
        from: String? = null,
        to: String? = null,
    ): Result<ManagementAnalyticsSummary>
    suspend fun context(): Result<ManagementContext>

    // businesses (PUT only — creation is Platform-only)
    suspend fun listBusinesses(q: String? = null, page: Int = 1, pageSize: Int = 25): Result<ApiPage<ManagementBusiness>>
    suspend fun getBusiness(id: String): Result<ManagementBusiness>
    suspend fun updateBusiness(id: String, input: ManagementBusinessInput): Result<ManagementBusiness>
    suspend fun renewBusinessPlan(businessId: String, input: com.leon.be_nobat.domain.model.BusinessRenewInput): Result<Unit> =
        Result.failure(UnsupportedOperationException())
    suspend fun uploadBusinessAvatar(businessId: String, base64Data: String, contentType: String = "image/jpeg"): Result<String?> =
        Result.failure(UnsupportedOperationException())
    suspend fun uploadBusinessHeader(businessId: String, base64Data: String, contentType: String = "image/jpeg"): Result<String?> =
        Result.failure(UnsupportedOperationException())
    suspend fun listBusinessGallery(businessId: String): Result<List<com.leon.be_nobat.domain.model.GalleryItem>> =
        Result.failure(UnsupportedOperationException())
    suspend fun addBusinessGalleryItem(businessId: String, input: com.leon.be_nobat.domain.model.AddGalleryItemInput): Result<com.leon.be_nobat.domain.model.GalleryItem> =
        Result.failure(UnsupportedOperationException())
    suspend fun deleteBusinessGalleryItem(itemId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException())

    // branches
    suspend fun listBranches(
        businessId: String? = null,
        q: String? = null,
        includeInactive: Boolean? = null,
        page: Int = 1,
        pageSize: Int = 25,
    ): Result<ApiPage<ManagementBranch>>

    suspend fun createBranch(input: ManagementBranchInput): Result<ManagementBranch>
    suspend fun getBranch(id: String): Result<ManagementBranch>
    suspend fun updateBranch(id: String, input: ManagementBranchInput): Result<ManagementBranch>
    suspend fun setBranchActive(id: String, active: Boolean): Result<ManagementBranch>
    suspend fun deleteBranch(id: String): Result<Unit>
    suspend fun approveBranch(id: String): Result<ManagementBranch>
    suspend fun uploadBranchReceipt(branchId: String, input: com.leon.be_nobat.domain.model.ReceiptUploadInput): Result<ManagementBranch>
    suspend fun uploadBranchAvatar(branchId: String, base64Data: String, contentType: String = "image/jpeg"): Result<String?> =
        Result.failure(UnsupportedOperationException())
    suspend fun uploadBranchHeader(branchId: String, base64Data: String, contentType: String = "image/jpeg"): Result<String?> =
        Result.failure(UnsupportedOperationException())
    suspend fun listBranchGallery(branchId: String): Result<List<com.leon.be_nobat.domain.model.GalleryItem>> =
        Result.failure(UnsupportedOperationException())
    suspend fun addBranchGalleryItem(branchId: String, input: com.leon.be_nobat.domain.model.AddGalleryItemInput): Result<com.leon.be_nobat.domain.model.GalleryItem> =
        Result.failure(UnsupportedOperationException())
    suspend fun deleteBranchGalleryItem(itemId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException())
    suspend fun getPlatformPricing(): Result<com.leon.be_nobat.domain.model.PlatformPricing>

    // resources
    suspend fun listResources(
        branchId: String? = null,
        businessId: String? = null,
        includeInactive: Boolean? = null,
        page: Int = 1,
        pageSize: Int = 25,
    ): Result<ApiPage<ManagementResource>>

    suspend fun createResource(input: ManagementResourceInput): Result<ManagementResource>
    suspend fun updateResource(id: String, input: ManagementResourceInput): Result<ManagementResource>
    suspend fun setResourceActive(id: String, active: Boolean): Result<ManagementResource>
    suspend fun deleteResource(id: String): Result<Unit>
    suspend fun uploadResourceAvatar(resourceId: String, base64Data: String, contentType: String = "image/jpeg"): Result<String?> =
        Result.failure(UnsupportedOperationException())
    suspend fun listResourceGallery(resourceId: String): Result<List<com.leon.be_nobat.domain.model.GalleryItem>> =
        Result.failure(UnsupportedOperationException())
    suspend fun addResourceGalleryItem(resourceId: String, input: com.leon.be_nobat.domain.model.AddGalleryItemInput): Result<com.leon.be_nobat.domain.model.GalleryItem> =
        Result.failure(UnsupportedOperationException())
    suspend fun deleteResourceGalleryItem(itemId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException())

    // memberships
    suspend fun listMemberships(
        branchId: String? = null,
        userId: String? = null,
        page: Int = 1,
        pageSize: Int = 25,
    ): Result<ApiPage<ManagementMembership>>

    suspend fun createMembership(input: ManagementMembershipInput): Result<ManagementMembership>
    suspend fun updateMembership(id: String, input: ManagementMembershipInput): Result<ManagementMembership>
    suspend fun deleteMembership(id: String): Result<Unit>

    // people
    suspend fun listTeam(q: String? = null, branchId: String? = null, page: Int = 1, pageSize: Int = 25): Result<ApiPage<ManagementPerson>>
    suspend fun listCustomers(q: String? = null, branchId: String? = null, page: Int = 1, pageSize: Int = 25): Result<ApiPage<ManagementPerson>>
    suspend fun createTeamMember(input: ManagementTeamMemberInput): Result<ManagementPerson>
    suspend fun updateTeamMemberRole(userId: String, branchId: String, role: String): Result<ManagementPerson>
    suspend fun createCustomer(input: ManagementCustomerInput): Result<ManagementPerson>
    suspend fun setPersonActive(id: String, active: Boolean): Result<ManagementPerson>

    // services
    suspend fun listServices(
        businessId: String? = null,
        branchId: String? = null,
        q: String? = null,
        includeInactive: Boolean? = null,
        page: Int = 1,
        pageSize: Int = 25,
    ): Result<ApiPage<ManagementService>>

    suspend fun getService(id: String): Result<ManagementService>
    suspend fun createService(input: ManagementServiceInput): Result<ManagementService>
    suspend fun updateService(id: String, input: ManagementServiceInput): Result<ManagementService>
    suspend fun setServiceActive(id: String, active: Boolean): Result<ManagementService>
    suspend fun deleteService(id: String): Result<Unit>

    // branch-service links
    suspend fun listBranchServices(branchId: String, page: Int = 1, pageSize: Int = 25): Result<ApiPage<ManagementBranchService>>
    suspend fun upsertBranchService(branchId: String, serviceId: String, input: ManagementBranchServiceInput): Result<ManagementBranchService>
    suspend fun deleteBranchService(branchId: String, serviceId: String): Result<Unit>

    // resource-service qualifications
    suspend fun listResourceServices(resourceId: String): Result<ManagementResourceServicesInput>
    suspend fun setResourceServices(resourceId: String, input: ManagementResourceServicesInput): Result<ManagementResourceServicesInput>

    // availability
    suspend fun listAvailability(
        businessId: String? = null,
        branchId: String? = null,
        resourceId: String? = null,
        from: String? = null,
        to: String? = null,
        page: Int = 1,
        pageSize: Int = 25,
    ): Result<ApiPage<ManagementAvailability>>

    suspend fun createAvailability(input: ManagementAvailabilityInput): Result<ManagementAvailability>
    suspend fun updateAvailability(id: String, input: ManagementAvailabilityInput): Result<ManagementAvailability>
    suspend fun deleteAvailability(id: String): Result<Unit>

    // appointments
    suspend fun listAppointments(
        businessId: String? = null,
        branchId: String? = null,
        resourceId: String? = null,
        customerId: String? = null,
        date: String? = null,
        status: String? = null,
        page: Int = 1,
        pageSize: Int = 25,
    ): Result<ApiPage<ManagementAppointment>>

    suspend fun getAppointment(id: String): Result<ManagementAppointment>
    suspend fun setAppointmentStatus(id: String, input: ManagementStatusInput): Result<ManagementAppointment>
    suspend fun moveAppointment(id: String, input: com.leon.be_nobat.domain.model.ManagementMoveAppointmentInput): Result<ManagementAppointment>
    suspend fun createWalkInAppointment(input: com.leon.be_nobat.domain.model.ManagementWalkInInput): Result<ManagementAppointment>

    // reviews
    suspend fun listReviews(
        businessId: String? = null,
        branchId: String? = null,
        customerId: String? = null,
        status: String? = null,
        rating: Int? = null,
        includeInactive: Boolean? = null,
        page: Int = 1,
        pageSize: Int = 25,
    ): Result<ApiPage<ManagementReview>>

    suspend fun moderateReview(id: String, input: ManagementModerationInput): Result<ManagementReview>
    suspend fun replyReview(id: String, input: ManagementReplyInput): Result<ManagementReview>
    suspend fun setReviewActive(id: String, active: Boolean): Result<ManagementReview>
    suspend fun deleteReview(id: String): Result<Unit>

    // customer reviews (private ratings of customers)
    suspend fun listCustomerReviews(
        businessId: String? = null,
        branchId: String? = null,
        customerId: String? = null,
        page: Int = 1,
        pageSize: Int = 25,
    ): Result<ApiPage<ManagementCustomerReview>>

    suspend fun listPendingCustomerReviews(page: Int = 1, pageSize: Int = 25): Result<ApiPage<ManagementAppointment>>
    suspend fun createCustomerReview(input: ManagementCustomerReviewInput): Result<ManagementCustomerReview>
    suspend fun updateCustomerReview(id: String, input: ManagementCustomerReviewInput): Result<ManagementCustomerReview>
    suspend fun deleteCustomerReview(id: String): Result<Unit>
}
