package com.leon.be_nobat.domain.model

import kotlinx.serialization.Serializable

/**
 * Public discovery DTOs.
 *
 * These mirror the wire shapes returned by `/api/v1/businesses`,
 * `/businesses/{id}`, `/businesses/{id}/branches`,
 * `/businesses/{id}/branches/{branchId}/services`,
 * `/businesses/{id}/branches/{branchId}/providers`, `/businesses/{id}/reviews`,
 * `/categories`, and `/catalog`.
 */

@Serializable
data class GalleryItem(
    val id: String = "",
    val imageUrl: String = "",
    val caption: String? = null,
    val sortOrder: Int = 0,
)

@Serializable
data class Business(
    val id: String = "",
    val name: String = "",
    val slug: String = "",
    val category: String = "",
    val city: String = "",
    val description: String = "",
    val requiresApproval: Boolean = false,
    val branchCount: Int = 0,
    val serviceCount: Int = 0,
    val rating: Double? = null,
    val reviewCount: Int = 0,
    val avatarUrl: String? = null,
    val headerUrl: String? = null,
    val depositPercentage: Double? = null,
    val depositCardNumber: String? = null,
    val depositIban: String? = null,
    val depositAccountHolder: String? = null,
    val gallery: List<GalleryItem> = emptyList(),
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
    val isPlanExpired: Boolean = false,
    val maxAdvanceDays: Int = 90,
    val distanceKm: Double? = null,
)

@Serializable
data class BusinessDetail(
    val id: String = "",
    val name: String = "",
    val slug: String = "",
    val category: String = "",
    val city: String = "",
    val description: String = "",
    val requiresApproval: Boolean = false,
    val branchCount: Int = 0,
    val serviceCount: Int = 0,
    val rating: Double? = null,
    val reviewCount: Int = 0,
    val avatarUrl: String? = null,
    val headerUrl: String? = null,
    val depositPercentage: Double? = null,
    val depositCardNumber: String? = null,
    val depositIban: String? = null,
    val depositAccountHolder: String? = null,
    val gallery: List<GalleryItem> = emptyList(),
    val branches: List<Branch> = emptyList(),
    val services: List<Service> = emptyList(),
    val reviews: List<PublicReview> = emptyList(),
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
    val isPlanExpired: Boolean = false,
    val maxAdvanceDays: Int = 90,
)

@Serializable
data class Branch(
    val id: String = "",
    val businessId: String = "",
    val name: String = "",
    val address: String = "",
    val timeZoneId: String = "Asia/Tehran",
    val openHour: Int = 9,
    val closeHour: Int = 18,
    val avatarUrl: String? = null,
    val headerUrl: String? = null,
    val depositPercentage: Double? = null,
    val depositCardNumber: String? = null,
    val depositIban: String? = null,
    val depositAccountHolder: String? = null,
    val gallery: List<GalleryItem> = emptyList(),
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
    val maxAdvanceDays: Int = 90,
)

@Serializable
data class Service(
    val id: String = "",
    val businessId: String = "",
    val name: String = "",
    val description: String = "",
    val durationMinutes: Int = 30,
    val price: Double = 0.0,
    val currency: String = "IRR",
    val sortOrder: Int = 0,
)

@Serializable
data class Provider(
    val id: String = "",
    val branchId: String = "",
    val name: String = "",
    val kind: String = "staff",
    val userId: String? = null,
    val avatarUrl: String? = null,
    val gallery: List<GalleryItem> = emptyList(),
)

@Serializable
data class PublicReview(
    val id: String = "",
    val rating: Int = 0,
    val comment: String = "",
    val managerReply: String? = null,
    val customerName: String = "",
    val createdAt: String = "",
)

@Serializable
data class Category(
    val id: String = "",
    val name: String = "",
    val kind: String = "Business", // "Business" | "Service"
    val sortOrder: Int = 0,
)

@Serializable
data class ServiceCatalogItem(
    val id: String = "",
    val name: String = "",
    val slug: String = "",
    val category: String = "",
    val description: String = "",
    val suggestedDurationMinutes: Int = 30,
)
