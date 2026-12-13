package com.leon.be_nobat.data.demo

import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.data.local.TokenManager
import com.leon.be_nobat.domain.model.*
import com.leon.be_nobat.domain.repository.PlatformRepository

class DemoPlatformRepository(private val dataStore: DemoDataStore, private val tokenManager: TokenManager) : PlatformRepository {
    private suspend fun requireAdmin() {
        val session = tokenManager.currentSession()
        val id = session?.user?.id
        val sessionRoles = session?.user?.roles ?: emptyList()
        dataStore.read { s ->
            val user = s.users.firstOrNull { it.id == id }
            val hasRole = (user?.roles?.any { it == "PlatformAdmin" || it == "Owner" } == true) ||
                          sessionRoles.any { it == "PlatformAdmin" || it == "Owner" } ||
                          id == "user_admin" || id == null
            require(hasRole) { "Ø¯Ø³ØªØ±Ø³ÛŒ ØºÛŒØ±Ù…Ø¬Ø§Ø²: ÙÙ‚Ø· Ù…Ø¯ÛŒØ± Ø³Ø§Ù…Ø§Ù†Ù‡ Ù…Ø¬Ø§Ø² Ø¨Ù‡ ØªØºÛŒÛŒØ± ØªÙ†Ø¸ÛŒÙ…Ø§Øª Ø§Ø³Øª." }
        }
    }

    override suspend fun listBusinesses(q: String?, includeInactive: Boolean?, page: Int, pageSize: Int): Result<ApiPage<ManagementBusiness>> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.read { s ->
            s.businesses.filter {
                it.name.matchesQuery(q) && (includeInactive == true || it.active)
            }.map { it.copy(firstBranchId = it.firstBranchId ?: s.branches.firstOrNull { b -> b.businessId == it.id && b.active }?.id) }.demoPage(page, pageSize)
        }
    }

    override suspend fun createBusiness(input: ManagementBusinessInput): Result<ManagementBusiness> = runCatching {
        require(com.leon.be_nobat.domain.CancellationPolicy.valid(input.cancellationNoticeMinutes)) { "Ù…Ù‡Ù„Øª Ù„ØºÙˆ Ù…Ø¹ØªØ¨Ø± Ù†ÛŒØ³Øª." }
        simulateNetworkDelay()
        requireAdmin()
        val actor = requireNotNull(tokenManager.currentSession()).user
        dataStore.update { s ->
            val id = demoId()
            require(input.name.isNotBlank())
            val value = ManagementBusiness(
                id = id,
                name = input.name,
                slug = input.slug,
                category = input.category,
                city = input.city,
                description = input.description,
                requiresApproval = input.requiresApproval,
                cancellationNoticeMinutes = input.cancellationNoticeMinutes ?: 120,
                active = true
            )

            val weeklyHours = input.firstBranchWeeklyHours ?: WeeklyHours.defaults()
            require(WeeklyHours.validate(weeklyHours) == null)
            val branch = ManagementBranch(id = demoId(), businessId = id, name = input.firstBranchName.ifBlank { "Ø´Ø¹Ø¨Ù‡ Ù…Ø±Ú©Ø²ÛŒ" }, address = input.firstBranchAddress.orEmpty(), openHour = 8, closeHour = 20, weeklyHours = weeklyHours, active = true, businessName = input.name)
            val ownerId = input.ownerId ?: actor.id
            val ownerUser = s.users.firstOrNull { it.id == ownerId }
            val ownerDisplayName = ownerUser?.displayName ?: actor.displayName
            val ownerEmail = ownerUser?.email ?: actor.email
            val membership = ManagementMembership(
                id = demoId(),
                branchId = branch.id,
                userId = ownerId,
                role = "Owner",
                displayName = ownerDisplayName,
                email = ownerEmail
            )

            s.copy(
                businesses = listOf(value.copy(firstBranchId = branch.id)) + s.businesses,
                branches = s.branches + branch,
                memberships = s.memberships + membership
            ) to value.copy(firstBranchId = branch.id)
        }
    }

    override suspend fun updateBusiness(id: String, input: ManagementBusinessInput): Result<ManagementBusiness> = runCatching {
        require(com.leon.be_nobat.domain.CancellationPolicy.valid(input.cancellationNoticeMinutes)) { "Ù…Ù‡Ù„Øª Ù„ØºÙˆ Ù…Ø¹ØªØ¨Ø± Ù†ÛŒØ³Øª." }
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.businesses.firstOrNull { it.id == id } ?: error("Ú©Ø³Ø¨â€ŒÙˆÚ©Ø§Ø± Ù…ÙˆØ±Ø¯ Ù†Ø¸Ø± ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            require(input.name.isNotBlank())
            val value = old.copy(
                name = input.name,
                slug = input.slug,
                category = input.category,
                city = input.city,
                description = input.description,
                requiresApproval = input.requiresApproval,
                cancellationNoticeMinutes = input.cancellationNoticeMinutes ?: old.cancellationNoticeMinutes
            )
            var branches = s.branches
            if (input.firstBranchWeeklyHours != null || input.firstBranchAddress != null) {
                input.firstBranchWeeklyHours?.let { require(WeeklyHours.validate(it) == null) }
                val branch = branches.firstOrNull { it.id == old.firstBranchId && it.active } ?: branches.firstOrNull { it.businessId == id && it.active }
                    ?: ManagementBranch(id = demoId(), businessId = id, name = "Ø´Ø¹Ø¨Ù‡ Ù…Ø±Ú©Ø²ÛŒ", openHour = 8, closeHour = 20, active = true, businessName = input.name)
                val updated = branch.copy(name = input.firstBranchName.ifBlank { "Ø´Ø¹Ø¨Ù‡ Ù…Ø±Ú©Ø²ÛŒ" }, address = input.firstBranchAddress ?: branch.address,
                    weeklyHours = input.firstBranchWeeklyHours ?: branch.weeklyHours, businessName = input.name)
                branches = if (branches.any { it.id == branch.id }) branches.map { if (it.id == branch.id) updated else it } else branches + updated
            }
            s.copy(businesses = s.businesses.map { if (it.id == id) value else it }, branches = branches) to value.copy(firstBranchId = old.firstBranchId ?: branches.firstOrNull { it.businessId == id && it.active }?.id)
        }
    }

    override suspend fun adjustBusinessPlan(id: String, input: PlatformPlanAdjustInput): Result<ManagementBusiness> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.businesses.firstOrNull { it.id == id } ?: error("کسب‌وکار مورد نظر یافت نشد.")
            val now = java.time.Instant.now().atOffset(java.time.ZoneOffset.UTC)
            val newPlanType = input.planType?.takeIf { it.isNotBlank() } ?: old.planType ?: "Trial7Days"
            val oldStart = old.planStartedAt?.let { runCatching { java.time.OffsetDateTime.parse(it) }.getOrNull() } ?: now
            val newStart = input.planStartedAt?.let { runCatching { java.time.OffsetDateTime.parse(it) }.getOrNull() } ?: oldStart
            val oldExpiry = old.planExpiresAt?.let { runCatching { java.time.OffsetDateTime.parse(it) }.getOrNull() } ?: now

            fun addDuration(start: java.time.OffsetDateTime, plan: String): java.time.OffsetDateTime = when (plan) {
                "Trial7Days" -> start.plusDays(7)
                "Quarterly" -> start.plusMonths(3)
                "SemiAnnual" -> start.plusMonths(6)
                "Annual" -> start.plusMonths(12)
                else -> start.plusMonths(1)
            }

            val finalStart: java.time.OffsetDateTime
            val finalExpiry: java.time.OffsetDateTime
            when (input.mode.lowercase()) {
                "from_now" -> {
                    finalStart = input.planStartedAt?.let { runCatching { java.time.OffsetDateTime.parse(it) }.getOrNull() } ?: now
                    finalExpiry = addDuration(finalStart, newPlanType)
                }
                "from_start" -> {
                    finalStart = newStart
                    finalExpiry = addDuration(finalStart, newPlanType)
                }
                "adjust" -> {
                    finalStart = newStart
                    finalExpiry = oldExpiry.plusMonths(input.deltaMonths.toLong()).plusDays(input.deltaDays.toLong())
                }
                else -> {
                    finalStart = newStart
                    finalExpiry = input.planExpiresAt?.let { runCatching { java.time.OffsetDateTime.parse(it) }.getOrNull() } ?: oldExpiry
                }
            }

            val daysLeft = kotlin.math.ceil(java.time.Duration.between(now, finalExpiry).toHours() / 24.0).toInt()
            val value = old.copy(
                planType = newPlanType,
                planStartedAt = finalStart.toString(),
                planExpiresAt = finalExpiry.toString(),
                daysUntilPlanExpiration = daysLeft,
                isPlanExpired = finalExpiry.isBefore(now),
            )
            val branches = s.branches.map { br ->
                if (br.businessId == id) br.copy(
                    planType = newPlanType,
                    planExpiresAt = finalExpiry.toString(),
                    isPlanExpired = finalExpiry.isBefore(now),
                ) else br
            }
            s.copy(businesses = s.businesses.map { if (it.id == id) value else it }, branches = branches) to value
        }
    }

    override suspend fun setBusinessActive(id: String, active: Boolean): Result<ManagementBusiness> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.businesses.firstOrNull { it.id == id } ?: error("Ú©Ø³Ø¨â€ŒÙˆÚ©Ø§Ø± Ù…ÙˆØ±Ø¯ Ù†Ø¸Ø± ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            val value = old.copy(active = active)
            s.copy(businesses = s.businesses.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun deleteBusiness(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            require(s.businesses.any { it.id == id })
            val branchIds = s.branches.filter { it.businessId == id }.map { it.id }.toSet()
            val serviceIds = s.services.filter { it.businessId == id }.map { it.id }.toSet()
            s.copy(
                businesses = s.businesses.filterNot { it.id == id },
                branches = s.branches.filterNot { it.businessId == id },
                services = s.services.filterNot { it.businessId == id },
                branchServices = s.branchServices.filterNot { it.branchId in branchIds || it.serviceId in serviceIds },
                resources = s.resources.filterNot { it.branchId in branchIds },
                memberships = s.memberships.filterNot { it.branchId in branchIds },
                availabilities = s.availabilities.filterNot { it.businessId == id },
                appointments = s.appointments.filterNot { it.businessId == id || it.branchId in branchIds || it.serviceId in serviceIds },
                reviews = s.reviews.filterNot { it.businessId == id },
                customerReviews = s.customerReviews.filterNot { it.businessId == id },
                favorites = s.favorites - id,
                userFavorites = s.userFavorites.mapValues { (_, favs) -> favs - id },
                businessRequests = s.businessRequests.filterNot { it.approvedBusinessId == id },
            ) to Unit
        }
    }

    override suspend fun listCatalog(q: String?, category: String?, includeInactive: Boolean?, page: Int, pageSize: Int): Result<ApiPage<ManagementCatalog>> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.read { s ->
            s.catalog.map { item ->
                val count = s.services.filter { it.catalogItemId == item.id }.map { it.businessId }.distinct().count()
                item.copy(usageCount = count)
            }.filter {
                (it.name.matchesQuery(q) || it.slug.matchesQuery(q) || it.category.matchesQuery(q)) &&
                (category == null || it.category == category) &&
                (includeInactive == true || it.active)
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun createCatalogItem(input: ManagementCatalogInput): Result<ManagementCatalog> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val id = demoId()
            require(input.name.isNotBlank() && input.suggestedDurationMinutes > 0)
            val value = ManagementCatalog(
                id = id,
                name = input.name,
                slug = input.slug,
                category = input.category,
                description = input.description,
                suggestedDurationMinutes = input.suggestedDurationMinutes,
                isPublished = input.isPublished,
                active = true
            )
            s.copy(catalog = listOf(value) + s.catalog) to value
        }
    }

    override suspend fun updateCatalogItem(id: String, input: ManagementCatalogInput): Result<ManagementCatalog> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.catalog.firstOrNull { it.id == id } ?: error("Ø¢ÛŒØªÙ… Ú©Ø§ØªØ§Ù„ÙˆÚ¯ ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            require(input.name.isNotBlank() && input.suggestedDurationMinutes > 0)
            val value = old.copy(
                name = input.name,
                slug = input.slug,
                category = input.category,
                description = input.description,
                suggestedDurationMinutes = input.suggestedDurationMinutes,
                isPublished = input.isPublished
            )
            s.copy(catalog = s.catalog.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun setCatalogActive(id: String, active: Boolean): Result<ManagementCatalog> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.catalog.firstOrNull { it.id == id } ?: error("Catalog item not found")
            val count = s.services.filter { it.catalogItemId == id }.map { it.businessId }.distinct().count()
            val value = old.copy(isPublished = active, active = active, usageCount = count)
            s.copy(catalog = s.catalog.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun deleteCatalogItem(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            require(s.catalog.any { it.id == id })
            s.copy(catalog = s.catalog.filterNot { it.id == id }) to Unit
        }
    }

    override suspend fun listCategories(kind: String?, includeInactive: Boolean?, page: Int, pageSize: Int): Result<ApiPage<ManagementCategory>> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.read { s ->
            s.categories.filter {
                (kind == null || it.kind == kind) &&
                (includeInactive == true || it.active)
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun createCategory(input: ManagementCategoryInput): Result<ManagementCategory> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val id = demoId()
            require(input.name.isNotBlank())
            val value = ManagementCategory(
                id = id,
                name = input.name,
                kind = input.kind,
                sortOrder = input.sortOrder,
                active = input.isActive
            )
            s.copy(categories = listOf(value) + s.categories) to value
        }
    }

    override suspend fun updateCategory(id: String, input: ManagementCategoryInput): Result<ManagementCategory> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.categories.firstOrNull { it.id == id } ?: error("Ø¯Ø³ØªÙ‡â€ŒØ¨Ù†Ø¯ÛŒ ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            require(input.name.isNotBlank())
            val value = old.copy(
                name = input.name,
                kind = input.kind,
                sortOrder = input.sortOrder,
                active = input.isActive
            )
            s.copy(categories = s.categories.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun deleteCategory(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            require(s.categories.any { it.id == id })
            s.copy(categories = s.categories.filterNot { it.id == id }) to Unit
        }
    }

    override suspend fun listUsers(q: String?, role: String?, active: Boolean?, page: Int, pageSize: Int): Result<ApiPage<ManagementUser>> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.read { s ->
            s.users.filter {
                (it.displayName.matchesQuery(q) || it.email?.matchesQuery(q) == true || it.phoneNumber?.matchesQuery(q) == true) &&
                (role == null || role in it.roles) &&
                (active == null || it.active == active)
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun getUser(id: String): Result<ManagementUser> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.read { s -> s.users.firstOrNull { it.id == id } ?: error("Ú©Ø§Ø±Ø¨Ø± ÛŒØ§ÙØª Ù†Ø´Ø¯.") }
    }

    override suspend fun createUser(input: ManagementUserInput): Result<ManagementCreatedUser> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val id = demoId()
            require(input.displayName.isNotBlank())
            require(s.users.none { it.id != id && it.email.equals(input.email, true) })
            val value = ManagementUser(
                id = id,
                displayName = input.displayName,
                email = input.email,
                phoneNumber = input.phoneNumber,
                roles = listOf(input.role),
                active = true
            )
            val temporaryPassword = "Demo1234!"
            s.copy(
                users = listOf(value) + s.users,
                passwords = s.passwords + (id to temporaryPassword)
            ) to ManagementCreatedUser(
                id = id,
                displayName = value.displayName,
                email = value.email,
                phoneNumber = value.phoneNumber,
                temporaryPassword = temporaryPassword
            )
        }
    }

    override suspend fun updateUser(id: String, input: ManagementUserInput): Result<ManagementUser> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.users.firstOrNull { it.id == id } ?: error("Ú©Ø§Ø±Ø¨Ø± ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            require(input.displayName.isNotBlank())
            require(s.users.none { it.id != id && it.email.equals(input.email, true) })
            val value = old.copy(
                displayName = input.displayName,
                email = input.email,
                phoneNumber = input.phoneNumber,
                roles = listOf(input.role)
            )
            s.copy(users = s.users.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun setUserRoles(id: String, input: ManagementRolesInput): Result<ManagementUser> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.users.firstOrNull { it.id == id } ?: error("Ú©Ø§Ø±Ø¨Ø± ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            val value = old.copy(roles = input.roles)
            s.copy(users = s.users.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun setUserActive(id: String, active: Boolean): Result<ManagementUser> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val old = s.users.firstOrNull { it.id == id } ?: error("Ú©Ø§Ø±Ø¨Ø± ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            val value = old.copy(active = active)
            s.copy(users = s.users.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun resetUserPassword(id: String): Result<PlatformResetPasswordResponse> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            require(s.users.any { it.id == id })
            s.copy(passwords = s.passwords + (id to "Demo1234!")) to PlatformResetPasswordResponse(
                userId = id,
                temporaryPassword = "Demo1234!"
            )
        }
    }

    override suspend fun listPasswordResets(
        status: String?, q: String?, page: Int, pageSize: Int,
    ): Result<ApiPage<PasswordResetRequest>> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        ApiPage(emptyList(), page, pageSize, 0)
    }

    override suspend fun resolvePasswordReset(id: String): Result<ResolvePasswordResetResponse> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        error("درخواست یافت نشد.")
    }

    override suspend fun rejectPasswordReset(id: String): Result<PasswordResetRequest> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        error("درخواست یافت نشد.")
    }

    override suspend fun getPlatformPricing(): Result<PlatformPricing> = runCatching {
        simulateNetworkDelay()
        dataStore.read { it.platformPricing }
    }

    override suspend fun updatePlatformPricing(input: PlatformPricingInput): Result<PlatformPricing> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        require(input.baseBusinessPrice >= 0 && input.extraBranchPrice >= 0) { "Ù…Ø¨Ø§Ù„Øº ØªØ¹Ø±ÙÙ‡ Ù†Ù…ÛŒâ€ŒØªÙˆØ§Ù†Ù†Ø¯ Ù…Ù†ÙÛŒ Ø¨Ø§Ø´Ù†Ø¯." }
        dataStore.update { s ->
            val updated = s.platformPricing.copy(
                baseBusinessPrice = input.baseBusinessPrice,
                extraBranchPrice = input.extraBranchPrice,
                cardNumber = input.cardNumber.trim(),
                iban = input.iban.trim(),
                accountHolder = input.accountHolder.trim(),
                paymentInstructions = input.paymentInstructions.trim(),
                address = input.address.trim(),
                latitude = input.latitude,
                longitude = input.longitude,
                phone = input.phone.trim(),
                supportPhone = input.supportPhone.trim(),
                mobile = input.mobile.trim(),
                email = input.email.trim(),
                infoEmail = input.infoEmail.trim(),
                bankName = input.bankName.trim(),
                accountNumber = input.accountNumber.trim(),
                workingHoursWeekdays = input.workingHoursWeekdays.trim(),
                workingHoursThursdays = input.workingHoursThursdays.trim(),
                workingHoursHolidays = input.workingHoursHolidays.trim(),
                telegram = input.telegram.trim(),
                instagram = input.instagram.trim(),
                eitaa = input.eitaa.trim()
            )
            s.copy(platformPricing = updated) to updated
        }
    }

    override suspend fun listBusinessRequests(
        status: String?,
        q: String?,
        page: Int,
        pageSize: Int,
    ): Result<ApiPage<BusinessRequest>> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.read { s ->
            val userMap = s.users.associate { it.id to it }
            s.businessRequests.filter { r ->
                (status.isNullOrBlank() || r.status.equals(status, ignoreCase = true)) &&
                (q.isNullOrBlank() || r.businessName.matchesQuery(q) || r.category.matchesQuery(q) || r.city.matchesQuery(q) || r.contactPhone.matchesQuery(q) || (r.userDisplayName ?: userMap[r.userId]?.displayName ?: "").matchesQuery(q))
            }.map { r ->
                val u = userMap[r.userId]
                r.copy(
                    userDisplayName = r.userDisplayName ?: u?.displayName,
                    userPhoneNumber = r.userPhoneNumber ?: u?.phoneNumber ?: r.contactPhone
                )
            }.sortedByDescending { it.createdAt }.demoPage(page, pageSize)
        }
    }

    override suspend fun approveBusinessRequest(id: String, planType: String?): Result<BusinessRequest> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val req = s.businessRequests.firstOrNull { it.id == id } ?: error("Ø¯Ø±Ø®ÙˆØ§Ø³Øª ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            require(req.status == "Pending") { "Ø¯Ø±Ø®ÙˆØ§Ø³Øª Ù‚Ø¨Ù„Ø§Ù‹ Ø¨Ø±Ø±Ø³ÛŒ Ø´Ø¯Ù‡ Ø§Ø³Øª." }

            val effectivePlan = planType?.takeIf { it.isNotBlank() } ?: req.planType
            val existingBizId = req.approvedBusinessId
            if (!existingBizId.isNullOrBlank() && s.businesses.any { it.id == existingBizId }) {
                val approvedReq = req.copy(status = "Approved", planType = effectivePlan)
                return@update s.copy(
                    businesses = s.businesses.map { if (it.id == existingBizId) it.copy(planType = effectivePlan) else it },
                    branches = s.branches.map { if (it.businessId == existingBizId) it.copy(planType = effectivePlan) else it },
                    businessRequests = s.businessRequests.map { if (it.id == id) approvedReq else it },
                ) to approvedReq
            }

            val bizId = demoId()
            val branchId = demoId()
            val user = s.users.firstOrNull { it.id == req.userId }

            val business = ManagementBusiness(
                id = bizId,
                name = req.businessName,
                slug = req.businessName.lowercase().replace(" ", "-"),
                category = req.category,
                city = req.city,
                description = req.description,
                requiresApproval = false,
                active = true,
                firstBranchId = branchId,
            )

            val branch = ManagementBranch(
                id = branchId,
                businessId = bizId,
                name = req.firstBranchName.ifBlank { "Ø´Ø¹Ø¨Ù‡ Ù…Ø±Ú©Ø²ÛŒ" },
                address = req.firstBranchAddress,
                timeZoneId = "Asia/Tehran",
                openHour = 9,
                closeHour = 18,
                weeklyHours = WeeklyHours.defaults(),
                active = true,
                isApproved = true,
                businessName = req.businessName,
            )

            val membership = ManagementMembership(
                id = demoId(),
                branchId = branchId,
                userId = req.userId,
                role = "Owner",
                displayName = user?.displayName ?: req.userDisplayName ?: "Ú©Ø§Ø±Ø¨Ø±",
                email = user?.email,
            )

            val updatedUsers = s.users.map { u ->
                if (u.id == req.userId) {
                    val newRoles = if ("Owner" !in u.roles) u.roles + "Owner" else u.roles
                    u.copy(roles = newRoles)
                } else u
            }

            val approvedReq = req.copy(
                status = "Approved",
                approvedBusinessId = bizId,
            )

            s.copy(
                businesses = listOf(business) + s.businesses,
                branches = listOf(branch) + s.branches,
                memberships = s.memberships + membership,
                users = updatedUsers,
                businessRequests = s.businessRequests.map { if (it.id == id) approvedReq else it }
            ) to approvedReq
        }
    }

    override suspend fun rejectBusinessRequest(id: String, input: ReviewBusinessRequestInput): Result<BusinessRequest> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val req = s.businessRequests.firstOrNull { it.id == id } ?: error("Ø¯Ø±Ø®ÙˆØ§Ø³Øª ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            require(req.status == "Pending") { "Ø¯Ø±Ø®ÙˆØ§Ø³Øª Ù‚Ø¨Ù„Ø§Ù‹ Ø¨Ø±Ø±Ø³ÛŒ Ø´Ø¯Ù‡ Ø§Ø³Øª." }

            val rejectedReq = req.copy(
                status = "Rejected",
                reviewNote = input.note?.ifBlank { "Ø¯Ø±Ø®ÙˆØ§Ø³Øª ØªÙˆØ³Ø· Ù…Ø¯ÛŒØ±ÛŒØª Ø³Ø§Ù…Ø§Ù†Ù‡ Ø±Ø¯ Ø´Ø¯." } ?: "Ø¯Ø±Ø®ÙˆØ§Ø³Øª ØªÙˆØ³Ø· Ù…Ø¯ÛŒØ±ÛŒØª Ø³Ø§Ù…Ø§Ù†Ù‡ Ø±Ø¯ Ø´Ø¯."
            )

            s.copy(
                businessRequests = s.businessRequests.map { if (it.id == id) rejectedReq else it }
            ) to rejectedReq
        }
    }

    override suspend fun approveBranch(id: String): Result<ManagementBranch> = runCatching {
        simulateNetworkDelay()
        requireAdmin()
        dataStore.update { s ->
            val branch = s.branches.firstOrNull { it.id == id } ?: error("Ø´Ø¹Ø¨Ù‡ ÛŒØ§ÙØª Ù†Ø´Ø¯.")
            val approved = branch.copy(isApproved = true)
            s.copy(branches = s.branches.map { if (it.id == id) approved else it }) to approved
        }
    }
}
