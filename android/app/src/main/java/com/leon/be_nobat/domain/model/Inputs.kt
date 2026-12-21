package com.leon.be_nobat.domain.model

import kotlinx.serialization.Serializable

/**
 * Request payloads (input DTOs) sent to `api v1`.
 */

@Serializable
data class LoginInput(
    val email: String? = null,
    val password: String? = null,
    val phoneNumber: String? = null,
    val identifier: String? = null,
)

@Serializable
data class RegisterInput(
    val displayName: String? = null,
    val email: String? = null,
    val phoneNumber: String? = null,
    val password: String? = null,
    val inviteCode: String? = null,
)

@Serializable
data class ProfileInput(
    val displayName: String? = null,
    val phoneNumber: String? = null,
)

@Serializable
data class PasswordInput(
    val currentPassword: String? = null,
    val newPassword: String? = null,
)

@Serializable
data class EmailInput(
    val email: String? = null,
    val currentPassword: String? = null,
)

@Serializable
data class AvatarInput(
    val contentType: String? = null,
    val dataBase64: String? = null,
)

@Serializable
data class ReviewInput(
    val rating: Int,
    val comment: String? = null,
)

// ---- Management input DTOs ----

@Serializable
data class ManagementActiveInput(val active: Boolean)

@Serializable
data class ManagementBusinessInput(
    val name: String,
    val slug: String = "",
    val category: String = "عمومی",
    val city: String = "تهران",
    val description: String = "",
    val requiresApproval: Boolean = true,
    val firstBranchName: String = "شعبه مرکزی",
    val ownerId: String? = null,
    val firstBranchAddress: String? = null,
    val firstBranchWeeklyHours: List<WeeklyTimeRange>? = null,
    val cancellationNoticeMinutes: Int? = null,
    val depositPercentage: Double? = null,
    val depositCardNumber: String? = null,
    val depositIban: String? = null,
    val depositAccountHolder: String? = null,
    val avatarBase64: String? = null,
    val headerBase64: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val telegram: String? = null,
    val instagram: String? = null,
    val whatsApp: String? = null,
    val eitaa: String? = null,
    val bale: String? = null,
    val rubika: String? = null,
    val linkedIn: String? = null,
    val twitter: String? = null,
    val aparat: String? = null,
    val website: String? = null,
    val planType: String? = null,
    val planExpiresAt: String? = null,
    val maxAdvanceDays: Int? = null,
)

@Serializable
data class ManagementBranchInput(
    val businessId: String,
    val name: String,
    val address: String = "",
    val timeZoneId: String = "Asia/Tehran",
    val openHour: Int = 8,
    val closeHour: Int = 20,
    val weeklyHours: List<WeeklyTimeRange>? = null,
    val cancellationNoticeMinutes: Int? = null,
    val depositPercentage: Double? = null,
    val depositCardNumber: String? = null,
    val depositIban: String? = null,
    val depositAccountHolder: String? = null,
    val avatarBase64: String? = null,
    val headerBase64: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val telegram: String? = null,
    val instagram: String? = null,
    val whatsApp: String? = null,
    val eitaa: String? = null,
    val bale: String? = null,
    val rubika: String? = null,
    val linkedIn: String? = null,
    val twitter: String? = null,
    val aparat: String? = null,
    val website: String? = null,
    val phone: String? = null,
    val maxAdvanceDays: Int? = null,
)

@Serializable
data class ManagementResourceInput(
    val branchId: String,
    val name: String,
    val kind: String = "staff",
    val userId: String? = null,
)

@Serializable
data class ManagementMembershipInput(
    val branchId: String,
    val userId: String,
    val role: String = "Staff",
)

@Serializable
data class ManagementServiceInput(
    val businessId: String,
    val name: String,
    val description: String = "",
    val durationMinutes: Int = 30,
    val price: Double = 0.0,
    val currency: String = "IRR",
    val catalogItemId: String? = null,
    val branchId: String? = null,
    val resourceIds: List<String>? = null,
    val cancellationNoticeMinutes: Int? = null,
    val sortOrder: Int = 0,
)

@Serializable
data class ManagementBranchServiceInput(val price: Double? = null,
    val cancellationNoticeMinutes: Int? = null,
)

@Serializable
data class ManagementAvailabilityInput(
    val businessId: String,
    val effectiveDate: String,
    val startsAt: String,
    val endsAt: String,
    val branchId: String? = null,
    val resourceId: String? = null,
    val isAvailable: Boolean = true,
)

@Serializable
data class ManagementStatusInput(val status: String, val newStartsAt: String? = null)

@Serializable
data class ManagementMoveAppointmentInput(
    val targetStartsAt: String,
    val swapWithAppointmentId: String? = null,
    val allowOverlap: Boolean = false,
)

@Serializable
data class ManagementWalkInInput(
    val branchId: String,
    val serviceId: String? = null,
    val serviceIds: List<String> = emptyList(),
    val resourceId: String? = null,
    val startsAt: String,
    val customerName: String? = null,
    val phoneNumber: String? = null,
    val note: String? = null,
)

@Serializable
data class ManagementModerationInput(
    val status: String,
    val managerReply: String? = null,
)

@Serializable
data class ManagementReplyInput(val managerReply: String?)

@Serializable
data class ManagementCustomerReviewInput(
    val appointmentId: String,
    val rating: Int,
    val comment: String = "",
)

@Serializable
data class ManagementCatalogInput(
    val name: String,
    val slug: String,
    val category: String = "عمومی",
    val description: String = "",
    val suggestedDurationMinutes: Int = 30,
    val isPublished: Boolean = true,
)

@Serializable
data class ManagementCategoryInput(
    val name: String,
    val kind: String = "Business",
    val sortOrder: Int = 0,
    val isActive: Boolean = true,
)

@Serializable
data class ManagementUserInput(
    val displayName: String,
    val email: String,
    val phoneNumber: String,
    val role: String = "Customer",
)

@Serializable
data class ManagementRolesInput(val roles: List<String>)

@Serializable
data class ManagementTeamMemberInput(
    val name: String,
    val email: String? = null,
    val phone: String? = null,
    val branchId: String,
    val role: String = "Staff",
)

@Serializable
data class ManagementCustomerInput(
    val name: String,
    val email: String? = null,
    val phone: String? = null,
)

@Serializable
data class ManagementResourceServicesInput(val serviceIds: List<String>)

@Serializable
data class RequestedBranchInput(
    val name: String,
    val address: String = "",
)

@Serializable
data class BusinessRequestInput(
    val businessName: String,
    val category: String = "عمومی",
    val city: String = "تهران",
    val description: String = "",
    val contactPhone: String = "",
    val firstBranchName: String = "شعبه مرکزی",
    val firstBranchAddress: String = "",
    val additionalBranches: List<RequestedBranch> = emptyList(),
    val planType: String = "Trial7Days",
    val planDurationMonths: Int = 0,
    val discountPercent: Int = 0,
)

@Serializable
data class PlatformPricingInput(
    val baseBusinessPrice: Double = 500_000.0,
    val extraBranchPrice: Double = 200_000.0,
    val discountPercent3Months: Int = 10,
    val discountPercent6Months: Int = 15,
    val discountPercent12Months: Int = 20,
    val cardNumber: String = "",
    val iban: String = "",
    val accountHolder: String = "",
    val paymentInstructions: String = "",
    val address: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val phone: String = "",
    val supportPhone: String = "",
    val mobile: String = "",
    val email: String = "",
    val infoEmail: String = "",
    val bankName: String = "",
    val accountNumber: String = "",
    val workingHoursWeekdays: String = "",
    val workingHoursThursdays: String = "",
    val workingHoursHolidays: String = "",
    val telegram: String = "",
    val instagram: String = "",
    val eitaa: String = "",
    val twitter: String = "",
    val bale: String = "",
    val rubika: String = "",
    val whatsApp: String = "",
    val linkedIn: String = "",
    val aparat: String = "",
    val cafeBazaarUrl: String = "",
    val myketUrl: String = "",
    val directApkUrl: String = "",
) {
    val bankCardNumber: String get() = cardNumber
    val bankIban: String get() = iban
    val bankAccountHolder: String get() = accountHolder
}

@Serializable
data class ReceiptUploadInput(
    val imageBase64: String = "",
    val dataBase64: String = imageBase64,
    val contentType: String = "image/jpeg",
    val trackingCode: String? = null,
    val planType: String? = null,
    val planDurationMonths: Int? = null,
)

@Serializable
data class ImageUploadInput(
    val data: String = "",
    val contentType: String = "image/jpeg",
)

@Serializable
data class AddGalleryItemInput(
    val imageBase64: String,
    val contentType: String = "image/jpeg",
    val caption: String? = null,
    val sortOrder: Int = 0,
)

@Serializable
data class BusinessRenewInput(
    val planType: String = "Monthly",
    val planDurationMonths: Int = 1,
    val trackingCode: String? = null,
    val contentType: String = "image/jpeg",
    val imageBase64: String = "",
    val dataBase64: String = imageBase64,
)

@Serializable
data class ReviewBusinessRequestInput(
    val note: String? = null,
)

@Serializable
data class ApproveBusinessRequestInput(
    val planType: String? = null,
)

@Serializable
data class PlatformPlanAdjustInput(
    val planType: String? = null,
    val mode: String = "set",
    val planStartedAt: String? = null,
    val planExpiresAt: String? = null,
    val deltaMonths: Int = 0,
    val deltaDays: Int = 0,
)
