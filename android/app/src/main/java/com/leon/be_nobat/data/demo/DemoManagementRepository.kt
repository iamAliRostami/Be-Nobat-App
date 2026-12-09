package com.leon.be_nobat.data.demo

import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.data.local.TokenManager
import com.leon.be_nobat.domain.model.*
import com.leon.be_nobat.domain.repository.ManagementRepository
import com.leon.be_nobat.helpers.JalaliDateHelper
import java.util.Calendar

class DemoManagementRepository(private val dataStore: DemoDataStore, private val tokenManager: TokenManager) : ManagementRepository {
    private suspend fun requireActor(manageBusiness: Boolean) {
        val id = requireNotNull(tokenManager.currentSession()).user.id
        dataStore.read { s ->
            val u = s.users.firstOrNull { it.id == id && it.active } ?: error("کاربر یافت نشد یا غیرفعال است.")
            require(u.roles.any { it in if (manageBusiness) listOf("PlatformAdmin", "Owner", "Manager") else listOf("PlatformAdmin", "Owner", "Manager", "Staff") })
        }
    }

    private suspend fun <T> read(block: (DemoDatabaseState) -> T): T {
        val id = requireNotNull(tokenManager.currentSession()).user.id
        return dataStore.read { state -> block(state.visibleTo(id)) }
    }

    private suspend fun <T> update(block: (DemoDatabaseState) -> Pair<DemoDatabaseState, T>): T {
        val id = requireNotNull(tokenManager.currentSession()).user.id
        return dataStore.update { state ->
            val visible = state.visibleTo(id)
            val (next, result) = block(visible)
            state.mergeVisible(visible, next) to result
        }
    }

    override suspend fun dashboard(): Result<ManagementDashboard> = runCatching {
        simulateNetworkDelay()
        read { s ->
            ManagementDashboard(
                businesses = s.businesses.count { it.active },
                branches = s.branches.count { it.active },
                appointments = s.appointments.size,
                pending = s.appointments.count { it.status == "Pending" },
                upcoming = s.appointments.count { it.status in listOf("Pending", "Confirmed") && it.startsAt >= demoNow() },
                completed = s.appointments.count { it.status == "Completed" },
                revenue = s.appointments.filter { it.status == "Completed" }.sumOf { it.finalPrice },
                pendingReviews = s.reviews.count { it.status == "Pending" }
            )
        }
    }

    override suspend fun analytics(
        businessId: String?,
        branchId: String?,
        resourceId: String?,
        from: String?,
        to: String?,
    ): Result<ManagementAnalyticsSummary> = runCatching {
        simulateNetworkDelay()
        read { s ->
            var appts = s.appointments
            if (businessId != null) appts = appts.filter { it.businessId == businessId }
            if (branchId != null) appts = appts.filter { it.branchId == branchId }
            if (resourceId != null) appts = appts.filter { it.resourceId == resourceId }
            if (from != null) appts = appts.filter { it.startsAt >= from }
            if (to != null) appts = appts.filter { it.startsAt <= to }

            val completed = appts.filter { it.status == "Completed" }
            val totalRevenue = completed.sumOf { it.finalPrice }
            val totalWorkMinutes = completed.size * 45L

            val byBiz = appts.groupBy { it.businessId to it.businessName }.map { (key, list) ->
                val comp = list.filter { it.status == "Completed" }
                ManagementBreakdownItem(
                    id = key.first,
                    name = key.second.ifBlank { "نامشخص" },
                    totalAppointments = list.size,
                    completedAppointments = comp.size,
                    revenue = comp.sumOf { it.finalPrice },
                    workMinutes = comp.size * 45L,
                )
            }.sortedByDescending { it.revenue }

            val byBr = appts.groupBy { it.branchId to it.branchName }.map { (key, list) ->
                val comp = list.filter { it.status == "Completed" }
                ManagementBreakdownItem(
                    id = key.first,
                    name = key.second.ifBlank { "نامشخص" },
                    businessName = list.firstOrNull()?.businessName,
                    totalAppointments = list.size,
                    completedAppointments = comp.size,
                    revenue = comp.sumOf { it.finalPrice },
                    workMinutes = comp.size * 45L,
                )
            }.sortedByDescending { it.revenue }

            val bySt = appts.filter { !it.resourceId.isNullOrBlank() }.groupBy { (it.resourceId ?: "") to (it.resourceName ?: "نامشخص") }.map { (key, list) ->
                val comp = list.filter { it.status == "Completed" }
                ManagementBreakdownItem(
                    id = key.first,
                    name = key.second,
                    branchName = list.firstOrNull()?.branchName,
                    totalAppointments = list.size,
                    completedAppointments = comp.size,
                    revenue = comp.sumOf { it.finalPrice },
                    workMinutes = comp.size * 45L,
                )
            }.sortedByDescending { it.revenue }

            val trendList = appts.groupBy { it.startsAt.take(10) }.map { (date, list) ->
                val comp = list.filter { it.status == "Completed" }
                ManagementDailyTrendItem(
                    date = date,
                    total = list.size,
                    completed = comp.size,
                    revenue = comp.sumOf { it.finalPrice },
                    workMinutes = comp.size * 45L,
                )
            }.sortedBy { it.date }

            ManagementAnalyticsSummary(
                totalAppointments = appts.size,
                completedAppointments = completed.size,
                pendingAppointments = appts.count { it.status == "Pending" },
                confirmedAppointments = appts.count { it.status == "Confirmed" },
                cancelledAppointments = appts.count { it.status == "Cancelled" },
                noShowAppointments = appts.count { it.status == "NoShow" },
                totalRevenue = totalRevenue,
                totalWorkMinutes = totalWorkMinutes,
                totalWorkHours = totalWorkMinutes / 60.0,
                byBusiness = byBiz,
                byBranch = byBr,
                byStaff = bySt,
                trend = trendList,
            )
        }
    }

    override suspend fun context(): Result<ManagementContext> = runCatching {
        simulateNetworkDelay()
        val user = requireNotNull(tokenManager.currentSession()).user
        read { s ->
            ManagementContext(
                userId = user.id,
                roles = user.roles,
                isPlatformAdmin = user.isPlatformAdmin,
                canManageBusiness = user.roles.any { it in listOf("PlatformAdmin", "Owner", "Manager") },
                canManageAppointments = user.isStaff,
                memberships = s.memberships.filter { it.userId == user.id }.mapNotNull { m ->
                    val b = s.branches.firstOrNull { it.id == m.branchId } ?: return@mapNotNull null
                    ManagementContextMembership(
                        branchId = b.id,
                        businessId = b.businessId,
                        branchName = b.name,
                        role = m.role,
                        canManageBusiness = m.role != "Staff",
                        canManageAppointments = true
                    )
                }
            )
        }
    }

    override suspend fun listBusinesses(q: String?, page: Int, pageSize: Int): Result<ApiPage<ManagementBusiness>> = runCatching {
        simulateNetworkDelay()
        read { s -> s.businesses.filter { it.name.matchesQuery(q) }.demoPage(page, pageSize) }
    }

    override suspend fun getBusiness(id: String): Result<ManagementBusiness> = runCatching {
        simulateNetworkDelay()
        read { s -> s.businesses.firstOrNull { it.id == id } ?: error("کسب‌وکار مورد نظر یافت نشد.") }
    }

    override suspend fun updateBusiness(id: String, input: ManagementBusinessInput): Result<ManagementBusiness> = runCatching {
        require(com.leon.be_nobat.domain.CancellationPolicy.valid(input.cancellationNoticeMinutes)) { "مهلت لغو معتبر نیست." }
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.businesses.firstOrNull { it.id == id } ?: error("کسب‌وکار مورد نظر یافت نشد.")
            require(input.name.isNotBlank())
            val value = old.copy(
                name = input.name,
                slug = input.slug,
                category = input.category,
                city = input.city,
                description = input.description,
                requiresApproval = input.requiresApproval,
                cancellationNoticeMinutes = input.cancellationNoticeMinutes ?: old.cancellationNoticeMinutes,
                depositPercentage = input.depositPercentage ?: old.depositPercentage,
                depositCardNumber = input.depositCardNumber ?: old.depositCardNumber,
                depositIban = input.depositIban ?: old.depositIban,
                depositAccountHolder = input.depositAccountHolder ?: old.depositAccountHolder,
                telegram = input.telegram,
                instagram = input.instagram,
                whatsApp = input.whatsApp,
                eitaa = input.eitaa,
                bale = input.bale,
                rubika = input.rubika,
                linkedIn = input.linkedIn,
                twitter = input.twitter,
                aparat = input.aparat,
                website = input.website,
            )
            s.copy(businesses = s.businesses.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun renewBusinessPlan(businessId: String, input: com.leon.be_nobat.domain.model.BusinessRenewInput): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
    }

    override suspend fun uploadBusinessAvatar(businessId: String, base64Data: String, contentType: String): Result<String?> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        if (base64Data.isBlank()) null else "/media/business/$businessId/avatar"
    }

    override suspend fun uploadBusinessHeader(businessId: String, base64Data: String, contentType: String): Result<String?> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        if (base64Data.isBlank()) null else "/media/business/$businessId/header"
    }

    override suspend fun listBusinessGallery(businessId: String): Result<List<com.leon.be_nobat.domain.model.GalleryItem>> = runCatching {
        simulateNetworkDelay()
        read { s -> s.businesses.firstOrNull { it.id == businessId }?.gallery.orEmpty() }
    }

    override suspend fun addBusinessGalleryItem(businessId: String, input: com.leon.be_nobat.domain.model.AddGalleryItemInput): Result<com.leon.be_nobat.domain.model.GalleryItem> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        val item = com.leon.be_nobat.domain.model.GalleryItem(id = "gal_${System.currentTimeMillis()}", caption = input.caption, sortOrder = input.sortOrder, imageUrl = "")
        update { s -> s.copy(businesses = s.businesses.map { if (it.id == businessId) it.copy(gallery = it.gallery + item) else it }) to item }
    }

    override suspend fun deleteBusinessGalleryItem(itemId: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s -> s.copy(businesses = s.businesses.map { b -> b.copy(gallery = b.gallery.filterNot { it.id == itemId }) }) to Unit }
    }

    override suspend fun uploadBranchAvatar(branchId: String, base64Data: String, contentType: String): Result<String?> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        if (base64Data.isBlank()) null else "/media/branch/$branchId/avatar"
    }

    override suspend fun uploadBranchHeader(branchId: String, base64Data: String, contentType: String): Result<String?> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        if (base64Data.isBlank()) null else "/media/branch/$branchId/header"
    }

    override suspend fun listBranchGallery(branchId: String): Result<List<com.leon.be_nobat.domain.model.GalleryItem>> = runCatching {
        simulateNetworkDelay()
        read { s -> s.branches.firstOrNull { it.id == branchId }?.gallery.orEmpty() }
    }

    override suspend fun addBranchGalleryItem(branchId: String, input: com.leon.be_nobat.domain.model.AddGalleryItemInput): Result<com.leon.be_nobat.domain.model.GalleryItem> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        val item = com.leon.be_nobat.domain.model.GalleryItem(id = "bgal_${System.currentTimeMillis()}", caption = input.caption, sortOrder = input.sortOrder, imageUrl = "")
        update { s -> s.copy(branches = s.branches.map { if (it.id == branchId) it.copy(gallery = it.gallery + item) else it }) to item }
    }

    override suspend fun deleteBranchGalleryItem(itemId: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s -> s.copy(branches = s.branches.map { b -> b.copy(gallery = b.gallery.filterNot { it.id == itemId }) }) to Unit }
    }

    override suspend fun uploadResourceAvatar(resourceId: String, base64Data: String, contentType: String): Result<String?> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        if (base64Data.isBlank()) null else "/media/resource/$resourceId/avatar"
    }

    override suspend fun listResourceGallery(resourceId: String): Result<List<com.leon.be_nobat.domain.model.GalleryItem>> = runCatching {
        simulateNetworkDelay()
        emptyList()
    }

    override suspend fun addResourceGalleryItem(resourceId: String, input: com.leon.be_nobat.domain.model.AddGalleryItemInput): Result<com.leon.be_nobat.domain.model.GalleryItem> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        com.leon.be_nobat.domain.model.GalleryItem(id = "rgal_${System.currentTimeMillis()}", caption = input.caption, sortOrder = input.sortOrder, imageUrl = "")
    }

    override suspend fun deleteResourceGalleryItem(itemId: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
    }

    override suspend fun listBranches(businessId: String?, q: String?, includeInactive: Boolean?, page: Int, pageSize: Int): Result<ApiPage<ManagementBranch>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            val bizMap = s.businesses.associate { it.id to it.name }
            s.branches.filter {
                (businessId == null || it.businessId == businessId) &&
                (it.name.matchesQuery(q) || (it.businessName ?: bizMap[it.businessId] ?: "").matchesQuery(q) || it.address.matchesQuery(q)) &&
                (includeInactive == true || it.active)
            }.map { b ->
                if (b.businessName.isNullOrBlank()) b.copy(businessName = bizMap[b.businessId]) else b
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun createBranch(input: ManagementBranchInput): Result<ManagementBranch> = runCatching {
        require(com.leon.be_nobat.domain.CancellationPolicy.valid(input.cancellationNoticeMinutes)) { "مهلت لغو معتبر نیست." }
        simulateNetworkDelay()
        requireActor(true)
        input.weeklyHours?.let { require(WeeklyHours.validate(it) == null) }
        val actor = requireNotNull(tokenManager.currentSession()).user
        update { s ->
            val resolvedBusinessId = if (input.businessId.isNotBlank() && s.businesses.any { it.id == input.businessId }) {
                input.businessId
            } else {
                s.memberships.firstOrNull { it.userId == actor.id }?.let { m -> s.branches.firstOrNull { it.id == m.branchId }?.businessId }
                    ?: s.businesses.firstOrNull()?.id
                    ?: throw IllegalArgumentException("کسب‌وکاری یافت نشد")
            }
            val openHour = if (input.openHour in 0..23) input.openHour else 8
            val closeHour = if (input.closeHour in 1..24 && input.closeHour > openHour) input.closeHour else (openHour + 8).coerceAtMost(24)
            val id = demoId()
            val bizName = s.businesses.firstOrNull { it.id == resolvedBusinessId }?.name
            val isPlatform = actor.roles.contains("PlatformAdmin")
            val branchFee = if (isPlatform) 0.0 else s.platformPricing.extraBranchPrice
            val value = ManagementBranch(
                id = id,
                businessId = resolvedBusinessId,
                name = input.name,
                address = input.address,
                timeZoneId = input.timeZoneId,
                openHour = openHour,
                closeHour = closeHour,
                weeklyHours = input.weeklyHours ?: WeeklyHours.defaults(),
                cancellationNoticeMinutes = input.cancellationNoticeMinutes,
                active = true,
                isApproved = isPlatform,
                fee = branchFee,
                businessName = bizName,
                depositPercentage = input.depositPercentage,
                depositCardNumber = input.depositCardNumber,
                depositIban = input.depositIban,
                depositAccountHolder = input.depositAccountHolder,
                phone = input.phone,
                telegram = input.telegram,
                instagram = input.instagram,
                whatsApp = input.whatsApp,
                eitaa = input.eitaa,
                bale = input.bale,
                rubika = input.rubika,
                linkedIn = input.linkedIn,
                twitter = input.twitter,
                aparat = input.aparat,
                website = input.website,
            )
            s.copy(
                branches = listOf(value) + s.branches,
                businesses = s.businesses.map { business -> if (business.id == resolvedBusinessId && business.firstBranchId == null) business.copy(firstBranchId = s.branches.firstOrNull { it.businessId == resolvedBusinessId && it.active }?.id ?: value.id) else business },
                memberships = s.memberships + ManagementMembership(
                    id = demoId(),
                    branchId = value.id,
                    userId = actor.id,
                    role = "Manager",
                    displayName = actor.displayName,
                    email = actor.email
                )
            ) to value
        }
    }

    override suspend fun approveBranch(id: String): Result<ManagementBranch> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val branch = s.branches.firstOrNull { it.id == id } ?: error("شعبه یافت نشد.")
            val approved = branch.copy(isApproved = true)
            s.copy(branches = s.branches.map { if (it.id == id) approved else it }) to approved
        }
    }

    override suspend fun uploadBranchReceipt(
        branchId: String,
        input: com.leon.be_nobat.domain.model.ReceiptUploadInput
    ): Result<ManagementBranch> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val branch = s.branches.firstOrNull { it.id == branchId } ?: error("شعبه یافت نشد.")
            val rawData = input.dataBase64.ifBlank { input.imageBase64 }
            val updated = branch.copy(
                hasReceipt = true,
                receiptTrackingCode = input.trackingCode?.trim()?.takeIf { it.isNotBlank() },
                receiptUploadedAt = java.time.Instant.now().toString(),
                receiptImageUrl = "data:${input.contentType};base64,$rawData"
            )
            s.copy(branches = s.branches.map { if (it.id == branchId) updated else it }) to updated
        }
    }

    override suspend fun getPlatformPricing(): Result<com.leon.be_nobat.domain.model.PlatformPricing> = runCatching {
        simulateNetworkDelay()
        read { s -> s.platformPricing }
    }

    override suspend fun getBranch(id: String): Result<ManagementBranch> = runCatching {
        simulateNetworkDelay()
        read { s ->
            val b = s.branches.firstOrNull { it.id == id } ?: error("شعبه مورد نظر یافت نشد.")
            if (b.businessName.isNullOrBlank()) {
                b.copy(businessName = s.businesses.firstOrNull { it.id == b.businessId }?.name)
            } else b
        }
    }

    override suspend fun updateBranch(id: String, input: ManagementBranchInput): Result<ManagementBranch> = runCatching {
        require(com.leon.be_nobat.domain.CancellationPolicy.valid(input.cancellationNoticeMinutes)) { "مهلت لغو معتبر نیست." }
        simulateNetworkDelay()
        requireActor(true)
        input.weeklyHours?.let { require(WeeklyHours.validate(it) == null) }
        update { s ->
            val old = s.branches.firstOrNull { it.id == id } ?: error("شعبه مورد نظر یافت نشد.")
            val resolvedBusinessId = if (input.businessId.isNotBlank() && s.businesses.any { it.id == input.businessId }) input.businessId else old.businessId
            val openHour = if (input.openHour in 0..23) input.openHour else old.openHour
            val closeHour = if (input.closeHour in 1..24 && input.closeHour > openHour) input.closeHour else old.closeHour
            val bizName = s.businesses.firstOrNull { it.id == resolvedBusinessId }?.name ?: old.businessName
            val value = old.copy(
                businessId = resolvedBusinessId,
                name = input.name,
                address = input.address,
                timeZoneId = input.timeZoneId,
                openHour = openHour,
                closeHour = closeHour,
                weeklyHours = input.weeklyHours ?: old.weeklyHours,
                cancellationNoticeMinutes = input.cancellationNoticeMinutes,
                businessName = bizName,
                depositPercentage = input.depositPercentage,
                depositCardNumber = input.depositCardNumber,
                depositIban = input.depositIban,
                depositAccountHolder = input.depositAccountHolder,
                phone = input.phone,
                telegram = input.telegram,
                instagram = input.instagram,
                whatsApp = input.whatsApp,
                eitaa = input.eitaa,
                bale = input.bale,
                rubika = input.rubika,
                linkedIn = input.linkedIn,
                twitter = input.twitter,
                aparat = input.aparat,
                website = input.website,
            )
            s.copy(branches = s.branches.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun setBranchActive(id: String, active: Boolean): Result<ManagementBranch> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.branches.firstOrNull { it.id == id } ?: error("شعبه مورد نظر یافت نشد.")
            val value = old.copy(active = active)
            s.copy(branches = s.branches.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun deleteBranch(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            require(s.branches.any { it.id == id })
            require(!(s.resources.any { it.branchId == id } || s.appointments.any { it.branchId == id })) {
                "ابتدا وابستگی‌ها را حذف کنید یا این مورد را غیرفعال کنید."
            }
            s.copy(
                branches = s.branches.filterNot { it.id == id },
                memberships = s.memberships.filterNot { it.branchId == id },
                branchServices = s.branchServices.filterNot { it.branchId == id },
                availabilities = s.availabilities.filterNot { it.branchId == id },
                services = s.services.map { it.copy(branchIds = it.branchIds - id) }
            ) to Unit
        }
    }

    override suspend fun listResources(branchId: String?, businessId: String?, includeInactive: Boolean?, page: Int, pageSize: Int): Result<ApiPage<ManagementResource>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            s.resources.filter {
                (branchId == null || it.branchId == branchId) &&
                (businessId == null || s.branches.any { b -> b.id == it.branchId && b.businessId == businessId }) &&
                (includeInactive == true || it.active)
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun createResource(input: ManagementResourceInput): Result<ManagementResource> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val id = demoId()
            require(s.branches.any { it.id == input.branchId })
            require(input.name.isNotBlank())
            val value = ManagementResource(
                id = id,
                branchId = input.branchId,
                name = input.name,
                kind = input.kind,
                userId = input.userId,
                active = true
            )
            s.copy(resources = listOf(value) + s.resources) to value
        }
    }

    override suspend fun updateResource(id: String, input: ManagementResourceInput): Result<ManagementResource> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.resources.firstOrNull { it.id == id } ?: error("پرسنل یافت نشد.")
            require(s.branches.any { it.id == input.branchId })
            require(input.name.isNotBlank())
            val value = old.copy(branchId = input.branchId, name = input.name, kind = input.kind, userId = input.userId)
            s.copy(resources = s.resources.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun setResourceActive(id: String, active: Boolean): Result<ManagementResource> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.resources.firstOrNull { it.id == id } ?: error("پرسنل یافت نشد.")
            val value = old.copy(active = active)
            s.copy(resources = s.resources.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun deleteResource(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            require(s.resources.any { it.id == id })
            require(!s.appointments.any { it.resourceId == id }) {
                "ابتدا وابستگی‌ها را حذف کنید یا این مورد را غیرفعال کنید."
            }
            s.copy(
                resources = s.resources.filterNot { it.id == id },
                resourceServices = s.resourceServices - id,
                availabilities = s.availabilities.filterNot { it.resourceId == id },
                services = s.services.map { it.copy(resourceIds = it.resourceIds - id) }
            ) to Unit
        }
    }

    override suspend fun listMemberships(branchId: String?, userId: String?, page: Int, pageSize: Int): Result<ApiPage<ManagementMembership>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            s.memberships.filter {
                (branchId == null || it.branchId == branchId) &&
                (userId == null || it.userId == userId)
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun createMembership(input: ManagementMembershipInput): Result<ManagementMembership> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val id = demoId()
            require(s.branches.any { it.id == input.branchId })
            require(s.users.any { it.id == input.userId })
            require(s.memberships.none { it.id != id && it.branchId == input.branchId && it.userId == input.userId })
            val user = s.users.first { it.id == input.userId }
            val value = ManagementMembership(
                id = id,
                branchId = input.branchId,
                userId = input.userId,
                role = input.role,
                displayName = user.displayName,
                email = user.email
            )
            val updatedResources = ensureStaffResource(s.resources, input.branchId, input.userId, user.displayName, input.role)
            s.copy(memberships = listOf(value) + s.memberships, resources = updatedResources) to value
        }
    }

    override suspend fun updateMembership(id: String, input: ManagementMembershipInput): Result<ManagementMembership> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.memberships.first { it.id == id }
            require(s.branches.any { it.id == input.branchId })
            require(s.users.any { it.id == input.userId })
            require(s.memberships.none { it.id != id && it.branchId == input.branchId && it.userId == input.userId })
            val user = s.users.first { it.id == input.userId }
            val value = old.copy(
                branchId = input.branchId,
                userId = input.userId,
                role = input.role,
                displayName = user.displayName,
                email = user.email
            )
            val updatedResources = ensureStaffResource(s.resources, input.branchId, input.userId, user.displayName, input.role)
            s.copy(memberships = s.memberships.map { if (it.id == id) value else it }, resources = updatedResources) to value
        }
    }

    private fun ensureStaffResource(
        resources: List<ManagementResource>,
        branchId: String,
        userId: String,
        displayName: String,
        role: String,
    ): List<ManagementResource> {
        val hasStaff = role.split(",").any { it.trim().equals("Staff", ignoreCase = true) }
        if (!hasStaff) return resources
        if (resources.any { it.branchId == branchId && it.userId == userId }) return resources
        val resource = ManagementResource(
            id = demoId(),
            branchId = branchId,
            name = displayName.ifBlank { "پرسنل" },
            kind = "staff",
            userId = userId,
            active = true,
        )
        return listOf(resource) + resources
    }

    override suspend fun deleteMembership(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            require(s.memberships.any { it.id == id })
            s.copy(memberships = s.memberships.filterNot { it.id == id }) to Unit
        }
    }

    override suspend fun listTeam(q: String?, branchId: String?, page: Int, pageSize: Int): Result<ApiPage<ManagementPerson>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            val memberships = s.memberships.filter { branchId == null || it.branchId == branchId }
            val memberUserIds = memberships.map { it.userId }.toSet()
            val candidateUserIds = if (branchId == null) {
                val adminRoles = listOf("PlatformAdmin", "Owner", "Manager", "Staff")
                memberUserIds + s.users.filter { u -> u.roles.any { it in adminRoles } }.map { it.id }
            } else {
                memberUserIds
            }
            s.users.filter { it.id in candidateUserIds && (it.displayName.matchesQuery(q) || it.email?.matchesQuery(q) == true || it.phoneNumber?.matchesQuery(q) == true) }
                .map { u ->
                    val m = memberships.firstOrNull { it.userId == u.id }
                    val branch = s.branches.firstOrNull { it.id == m?.branchId }
                    val role = m?.role ?: u.roles.firstOrNull { it in listOf("Owner", "Manager", "Staff") } ?: "Staff"
                    ManagementPerson(
                        id = u.id,
                        displayName = u.displayName,
                        email = u.email,
                        phoneNumber = u.phoneNumber,
                        active = u.active,
                        role = role,
                        branchName = branch?.name,
                        businessName = branch?.businessName,
                        branchId = branch?.id,
                        businessId = branch?.businessId,
                        membershipId = m?.id,
                    )
                }
                .demoPage(page, pageSize)
        }
    }

    override suspend fun createTeamMember(input: ManagementTeamMemberInput): Result<ManagementPerson> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val branch = s.branches.firstOrNull { it.id == input.branchId } ?: error("شعبه یافت نشد")
            val existing = s.users.firstOrNull {
                (!input.email.isNullOrBlank() && it.email.equals(input.email, ignoreCase = true)) ||
                (!input.phone.isNullOrBlank() && it.phoneNumber == input.phone)
            }
            val user = existing ?: com.leon.be_nobat.domain.model.ManagementUser(
                id = "demo_user_${s.users.size + 1}",
                displayName = input.name,
                email = input.email ?: "",
                phoneNumber = input.phone,
                active = true,
                roles = listOf(input.role)
            )
            val membership = com.leon.be_nobat.domain.model.ManagementMembership(
                id = "mem_${s.memberships.size + 1}",
                branchId = input.branchId,
                userId = user.id,
                role = input.role,
                displayName = user.displayName,
                email = user.email
            )
            val updatedUsers = if (existing == null) s.users + user else s.users
            val updatedMemberships = s.memberships + membership
            val person = ManagementPerson(
                id = user.id,
                displayName = user.displayName,
                email = user.email,
                phoneNumber = user.phoneNumber,
                active = true,
                role = input.role,
                branchName = branch.name,
                businessName = branch.businessName,
                branchId = branch.id,
                businessId = branch.businessId,
                membershipId = membership.id,
            )
            val updatedResources = ensureStaffResource(s.resources, branch.id, user.id, user.displayName, input.role)
            s.copy(users = updatedUsers, memberships = updatedMemberships, resources = updatedResources) to person
        }
    }

    override suspend fun updateTeamMemberRole(userId: String, branchId: String, role: String): Result<ManagementPerson> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val existing = s.memberships.firstOrNull { it.userId == userId && it.branchId == branchId }
                ?: error("عضویت یافت نشد")
            val updated = existing.copy(role = role)
            val newMemberships = s.memberships.map { if (it.id == existing.id) updated else it }
            val user = s.users.first { it.id == userId }
            val branch = s.branches.firstOrNull { it.id == branchId }
            val person = ManagementPerson(
                id = user.id,
                displayName = user.displayName,
                email = user.email,
                phoneNumber = user.phoneNumber,
                active = true,
                role = role,
                branchName = branch?.name,
                businessName = branch?.businessName,
                branchId = branchId,
                businessId = branch?.businessId,
                membershipId = existing.id,
            )
            val updatedResources = ensureStaffResource(s.resources, branchId, user.id, user.displayName, role)
            s.copy(memberships = newMemberships, resources = updatedResources) to person
        }
    }

    override suspend fun listCustomers(q: String?, branchId: String?, page: Int, pageSize: Int): Result<ApiPage<ManagementPerson>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            val appts = s.appointments.filter { branchId == null || it.branchId == branchId }
            val ids = (appts.map { it.customerId } + s.users.filter { it.roles.contains("Customer") }.map { it.id }).distinct()
            s.users.filter { it.id in ids && (it.displayName.matchesQuery(q) || it.email?.matchesQuery(q) == true || it.phoneNumber?.matchesQuery(q) == true) }
                .map { u ->
                    val visits = appts.count { it.customerId == u.id }
                    val reviews = s.customerReviews.filter { it.customerId == u.id }
                    val rating = if (reviews.isNotEmpty()) reviews.map { it.rating.toDouble() }.average() else null
                    ManagementPerson(
                        id = u.id,
                        displayName = u.displayName,
                        email = u.email,
                        phoneNumber = u.phoneNumber,
                        active = u.active,
                        visits = visits,
                        rating = rating
                    )
                }
                .demoPage(page, pageSize)
        }
    }

    override suspend fun createCustomer(input: ManagementCustomerInput): Result<ManagementPerson> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            if (!input.email.isNullOrBlank()) {
                require(s.users.none { it.email.equals(input.email, ignoreCase = true) }) { "کاربری با این ایمیل از قبل وجود دارد." }
            }
            if (!input.phone.isNullOrBlank()) {
                require(s.users.none { it.phoneNumber == input.phone }) { "کاربری با این شماره موبایل از قبل وجود دارد." }
            }
            val user = com.leon.be_nobat.domain.model.ManagementUser(
                id = "demo_customer_${s.users.size + 1}",
                displayName = input.name,
                email = input.email ?: "",
                phoneNumber = input.phone,
                active = true,
                roles = listOf("Customer")
            )
            val person = ManagementPerson(
                id = user.id,
                displayName = user.displayName,
                email = user.email,
                phoneNumber = user.phoneNumber,
                active = true,
                visits = 0,
                rating = null
            )
            s.copy(users = s.users + user) to person
        }
    }

    override suspend fun setPersonActive(id: String, active: Boolean): Result<ManagementPerson> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val user = s.users.firstOrNull { it.id == id } ?: error("کاربر یافت نشد")
            val updated = user.copy(active = active)
            val person = ManagementPerson(
                id = updated.id,
                displayName = updated.displayName,
                email = updated.email,
                phoneNumber = updated.phoneNumber,
                active = updated.active
            )
            s.copy(users = s.users.map { if (it.id == id) updated else it }) to person
        }
    }

    override suspend fun listServices(businessId: String?, branchId: String?, q: String?, includeInactive: Boolean?, page: Int, pageSize: Int): Result<ApiPage<ManagementService>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            s.services.filter {
                (businessId == null || it.businessId == businessId) &&
                (branchId == null || branchId in it.branchIds) &&
                it.name.matchesQuery(q) &&
                (includeInactive == true || it.active)
            }.sortedWith(compareBy<ManagementService> { it.sortOrder }.thenBy { it.name }).demoPage(page, pageSize)
        }
    }

    override suspend fun getService(id: String): Result<ManagementService> = runCatching {
        simulateNetworkDelay()
        read { s -> s.services.firstOrNull { it.id == id } ?: error("خدمت مورد نظر یافت نشد.") }
    }

    override suspend fun createService(input: ManagementServiceInput): Result<ManagementService> = runCatching {
        require(com.leon.be_nobat.domain.CancellationPolicy.valid(input.cancellationNoticeMinutes)) { "مهلت لغو معتبر نیست." }
        simulateNetworkDelay()
        requireActor(true)
        val actor = requireNotNull(tokenManager.currentSession()).user
        update { s ->
            val id = demoId()
            val resolvedBusinessId = if (input.businessId.isNotBlank() && s.businesses.any { it.id == input.businessId }) {
                input.businessId
            } else {
                s.memberships.firstOrNull { it.userId == actor.id }?.let { m -> s.branches.firstOrNull { it.id == m.branchId }?.businessId }
                    ?: s.businesses.firstOrNull()?.id
                    ?: throw IllegalArgumentException("کسب‌وکاری یافت نشد")
            }
            require(input.durationMinutes > 0 && input.price >= 0)

            val resolvedBranchIds = if (input.branchId != null) {
                listOf(input.branchId)
            } else {
                val bIds = s.branches.filter { it.businessId == resolvedBusinessId && it.active }.map { it.id }
                if (bIds.isNotEmpty()) bIds else s.branches.filter { it.businessId == resolvedBusinessId }.map { it.id }
            }
            require(resolvedBranchIds.isNotEmpty()) { "حداقل یک شعبه برای ارائه خدمت لازم است." }

            val resolvedResourceIds = (input.resourceIds ?: s.resources.filter { it.branchId in resolvedBranchIds && it.active }.map { it.id }).distinct()

            val value = ManagementService(
                id = id,
                businessId = resolvedBusinessId,
                name = input.name,
                description = input.description,
                durationMinutes = input.durationMinutes,
                price = input.price,
                currency = input.currency,
                cancellationNoticeMinutes = input.cancellationNoticeMinutes,
                sortOrder = input.sortOrder,
                catalogItemId = input.catalogItemId,
                branchIds = resolvedBranchIds,
                resourceIds = resolvedResourceIds,
                active = true
            )

            val links = value.branchIds.map { branchId ->
                ManagementBranchService(
                    id = "${branchId}_${id}",
                    branchId = branchId,
                    serviceId = id,
                    price = s.branchServices.firstOrNull { it.branchId == branchId && it.serviceId == id }?.price,
                    effectivePrice = s.branchServices.firstOrNull { it.branchId == branchId && it.serviceId == id }?.price ?: value.price,
                    serviceName = value.name,
                    cancellationNoticeMinutes = s.branchServices.firstOrNull { it.branchId == branchId && it.serviceId == id }?.cancellationNoticeMinutes
                )
            }

            val newResourceServices = s.resourceServices.toMutableMap()
            for (rid in resolvedResourceIds) {
                newResourceServices[rid] = ((newResourceServices[rid] ?: emptyList()) + id).distinct()
            }

            s.copy(
                services = listOf(value) + s.services,
                branchServices = s.branchServices.filterNot { it.serviceId == id } + links,
                resourceServices = newResourceServices
            ) to value
        }
    }

    override suspend fun updateService(id: String, input: ManagementServiceInput): Result<ManagementService> = runCatching {
        require(com.leon.be_nobat.domain.CancellationPolicy.valid(input.cancellationNoticeMinutes)) { "مهلت لغو معتبر نیست." }
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.services.firstOrNull { it.id == id } ?: error("خدمت مورد نظر یافت نشد.")
            val resolvedBusinessId = if (input.businessId.isNotBlank() && s.businesses.any { it.id == input.businessId }) input.businessId else old.businessId
            require(input.durationMinutes > 0 && input.price >= 0)

            val resolvedBranchIds = if (input.branchId != null) {
                listOf(input.branchId)
            } else {
                old.branchIds
            }

            val resolvedResourceIds = input.resourceIds ?: old.resourceIds

            val value = old.copy(
                businessId = resolvedBusinessId,
                name = input.name,
                description = input.description,
                durationMinutes = input.durationMinutes,
                price = input.price,
                currency = input.currency,
                cancellationNoticeMinutes = input.cancellationNoticeMinutes,
                sortOrder = input.sortOrder,
                catalogItemId = input.catalogItemId,
                branchIds = resolvedBranchIds,
                resourceIds = resolvedResourceIds
            )

            val links = value.branchIds.map { branchId ->
                ManagementBranchService(
                    id = "${branchId}_${id}",
                    branchId = branchId,
                    serviceId = id,
                    price = s.branchServices.firstOrNull { it.branchId == branchId && it.serviceId == id }?.price,
                    effectivePrice = s.branchServices.firstOrNull { it.branchId == branchId && it.serviceId == id }?.price ?: value.price,
                    serviceName = value.name,
                    cancellationNoticeMinutes = s.branchServices.firstOrNull { it.branchId == branchId && it.serviceId == id }?.cancellationNoticeMinutes
                )
            }

            val newResourceServices = if (input.resourceIds == null) s.resourceServices else {
                s.resourceServices.mapValues { (rid, ids) -> if (rid in value.resourceIds) (ids + id).distinct() else ids - id } +
                    value.resourceIds.associateWith { rid -> ((s.resourceServices[rid] ?: emptyList()) + id).distinct() }
            }

            s.copy(
                services = s.services.map { if (it.id == id) value else it },
                branchServices = s.branchServices.filterNot { it.serviceId == id } + links,
                resourceServices = newResourceServices
            ) to value
        }
    }

    override suspend fun setServiceActive(id: String, active: Boolean): Result<ManagementService> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.services.firstOrNull { it.id == id } ?: error("خدمت مورد نظر یافت نشد.")
            val value = old.copy(active = active)
            s.copy(services = s.services.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun deleteService(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            require(s.services.any { it.id == id })
            require(!s.appointments.any { it.serviceId == id }) {
                "ابتدا وابستگی‌ها را حذف کنید یا این مورد را غیرفعال کنید."
            }
            s.copy(
                services = s.services.filterNot { it.id == id },
                branchServices = s.branchServices.filterNot { it.serviceId == id },
                resourceServices = s.resourceServices.mapValues { it.value - id }
            ) to Unit
        }
    }

    override suspend fun listBranchServices(branchId: String, page: Int, pageSize: Int): Result<ApiPage<ManagementBranchService>> = runCatching {
        simulateNetworkDelay()
        read { s -> s.branchServices.filter { it.branchId == branchId }.demoPage(page, pageSize) }
    }

    override suspend fun upsertBranchService(branchId: String, serviceId: String, input: ManagementBranchServiceInput): Result<ManagementBranchService> = runCatching {
        require(com.leon.be_nobat.domain.CancellationPolicy.valid(input.cancellationNoticeMinutes)) { "مهلت لغو معتبر نیست." }
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val service = s.services.first { it.id == serviceId }
            require(s.branches.any { it.id == branchId && it.businessId == service.businessId })
            require(input.price == null || input.price >= 0)
            val value = ManagementBranchService(
                id = "${branchId}_${serviceId}",
                branchId = branchId,
                serviceId = serviceId,
                price = input.price,
                effectivePrice = input.price ?: service.price,
                serviceName = service.name,
                cancellationNoticeMinutes = input.cancellationNoticeMinutes
            )
            s.copy(
                branchServices = s.branchServices.filterNot { it.branchId == branchId && it.serviceId == serviceId } + value,
                services = s.services.map { if (it.id == serviceId) it.copy(branchIds = (it.branchIds + branchId).distinct()) else it }
            ) to value
        }
    }

    override suspend fun deleteBranchService(branchId: String, serviceId: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            s.copy(
                branchServices = s.branchServices.filterNot { it.branchId == branchId && it.serviceId == serviceId },
                services = s.services.map { if (it.id == serviceId) it.copy(branchIds = it.branchIds - branchId) else it }
            ) to Unit
        }
    }

    override suspend fun listResourceServices(resourceId: String): Result<ManagementResourceServicesInput> = runCatching {
        simulateNetworkDelay()
        read { s ->
            require(s.resources.any { it.id == resourceId })
            ManagementResourceServicesInput(s.resourceServices[resourceId].orEmpty())
        }
    }

    override suspend fun setResourceServices(resourceId: String, input: ManagementResourceServicesInput): Result<ManagementResourceServicesInput> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val r = s.resources.first { it.id == resourceId }
            require(input.serviceIds.all { id -> s.services.any { it.id == id && r.branchId in it.branchIds } })
            s.copy(
                resourceServices = s.resourceServices + (resourceId to input.serviceIds.distinct()),
                services = s.services.map { service ->
                    service.copy(resourceIds = if (service.id in input.serviceIds) (service.resourceIds + resourceId).distinct() else service.resourceIds - resourceId)
                }
            ) to input
        }
    }

    override suspend fun listAvailability(businessId: String?, branchId: String?, resourceId: String?, from: String?, to: String?, page: Int, pageSize: Int): Result<ApiPage<ManagementAvailability>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            val bizMap = s.businesses.associate { it.id to it.name }
            val branchMap = s.branches.associate { it.id to it.name }
            val resMap = s.resources.associate { it.id to it.name }
            s.availabilities.filter {
                (businessId == null || it.businessId == businessId) &&
                (branchId == null || it.branchId == branchId) &&
                (resourceId == null || it.resourceId == resourceId) &&
                (from == null || (it.effectiveDate ?: "") >= from) &&
                (to == null || (it.effectiveDate ?: "") <= to)
            }.map { item ->
                item.copy(
                    businessName = item.businessName ?: bizMap[item.businessId],
                    branchName = item.branchName ?: branchMap[item.branchId],
                    resourceName = item.resourceName ?: resMap[item.resourceId]
                )
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun createAvailability(input: ManagementAvailabilityInput): Result<ManagementAvailability> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val id = demoId()
            val resolvedBusinessId = if (input.businessId.isNotBlank() && s.businesses.any { it.id == input.businessId }) {
                input.businessId
            } else {
                input.branchId?.let { bid -> s.branches.firstOrNull { it.id == bid }?.businessId }
                    ?: s.businesses.firstOrNull()?.id
                    ?: throw IllegalArgumentException("کسب‌وکاری یافت نشد")
            }
            require(input.startsAt < input.endsAt)
            require(input.branchId == null || s.branches.any { it.id == input.branchId && it.businessId == resolvedBusinessId })
            val bizName = s.businesses.firstOrNull { it.id == resolvedBusinessId }?.name
            val brName = input.branchId?.let { bid -> s.branches.firstOrNull { it.id == bid }?.name }
            val resName = input.resourceId?.let { rid -> s.resources.firstOrNull { it.id == rid }?.name }
            val dayName = input.effectiveDate.takeIf { it.isNotBlank() }?.let { eff ->
                val parts = eff.split("-").mapNotNull { it.toIntOrNull() }
                if (parts.size == 3) {
                    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tehran")).apply {
                        set(parts[0], parts[1] - 1, parts[2])
                    }
                    when (cal.get(java.util.Calendar.DAY_OF_WEEK)) {
                        java.util.Calendar.SATURDAY -> "Saturday"
                        java.util.Calendar.SUNDAY -> "Sunday"
                        java.util.Calendar.MONDAY -> "Monday"
                        java.util.Calendar.TUESDAY -> "Tuesday"
                        java.util.Calendar.WEDNESDAY -> "Wednesday"
                        java.util.Calendar.THURSDAY -> "Thursday"
                        java.util.Calendar.FRIDAY -> "Friday"
                        else -> "Monday"
                    }
                } else "Monday"
            } ?: "Monday"
            val value = ManagementAvailability(
                id = id,
                businessId = resolvedBusinessId,
                effectiveDate = input.effectiveDate,
                dayOfWeek = dayName,
                startsAt = input.startsAt,
                endsAt = input.endsAt,
                branchId = input.branchId,
                resourceId = input.resourceId,
                isAvailable = input.isAvailable,
                businessName = bizName,
                branchName = brName,
                resourceName = resName
            )
            s.copy(availabilities = listOf(value) + s.availabilities) to value
        }
    }

    override suspend fun updateAvailability(id: String, input: ManagementAvailabilityInput): Result<ManagementAvailability> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.availabilities.firstOrNull { it.id == id } ?: error("برنامه زمانی یافت نشد.")
            val resolvedBusinessId = if (input.businessId.isNotBlank() && s.businesses.any { it.id == input.businessId }) input.businessId else old.businessId
            require(input.startsAt < input.endsAt)
            require(input.branchId == null || s.branches.any { it.id == input.branchId && it.businessId == resolvedBusinessId })
            val bizName = s.businesses.firstOrNull { it.id == resolvedBusinessId }?.name
            val brName = input.branchId?.let { bid -> s.branches.firstOrNull { it.id == bid }?.name }
            val resName = input.resourceId?.let { rid -> s.resources.firstOrNull { it.id == rid }?.name }
            val dayName = input.effectiveDate.takeIf { it.isNotBlank() }?.let { eff ->
                val parts = eff.split("-").mapNotNull { it.toIntOrNull() }
                if (parts.size == 3) {
                    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Tehran")).apply {
                        set(parts[0], parts[1] - 1, parts[2])
                    }
                    when (cal.get(java.util.Calendar.DAY_OF_WEEK)) {
                        java.util.Calendar.SATURDAY -> "Saturday"
                        java.util.Calendar.SUNDAY -> "Sunday"
                        java.util.Calendar.MONDAY -> "Monday"
                        java.util.Calendar.TUESDAY -> "Tuesday"
                        java.util.Calendar.WEDNESDAY -> "Wednesday"
                        java.util.Calendar.THURSDAY -> "Thursday"
                        java.util.Calendar.FRIDAY -> "Friday"
                        else -> "Monday"
                    }
                } else old.dayOfWeek
            } ?: old.dayOfWeek
            val value = old.copy(
                businessId = resolvedBusinessId,
                effectiveDate = input.effectiveDate,
                dayOfWeek = dayName,
                startsAt = input.startsAt,
                endsAt = input.endsAt,
                branchId = input.branchId,
                resourceId = input.resourceId,
                isAvailable = input.isAvailable,
                businessName = bizName,
                branchName = brName,
                resourceName = resName
            )
            s.copy(availabilities = s.availabilities.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun deleteAvailability(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            require(s.availabilities.any { it.id == id })
            s.copy(availabilities = s.availabilities.filterNot { it.id == id }) to Unit
        }
    }

    override suspend fun listAppointments(businessId: String?, branchId: String?, resourceId: String?, customerId: String?, date: String?, status: String?, page: Int, pageSize: Int): Result<ApiPage<ManagementAppointment>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            s.appointments.filter {
                (businessId == null || it.businessId == businessId) &&
                (branchId == null || it.branchId == branchId) &&
                (resourceId == null || it.resourceId == resourceId) &&
                (customerId == null || it.customerId == customerId) &&
                (date == null || it.startsAt.startsWith(date)) &&
                (status == null || it.status == status)
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun getAppointment(id: String): Result<ManagementAppointment> = runCatching {
        simulateNetworkDelay()
        read { s -> s.appointments.firstOrNull { it.id == id } ?: error("نوبت یافت نشد.") }
    }

    override suspend fun setAppointmentStatus(id: String, input: ManagementStatusInput): Result<ManagementAppointment> = runCatching {
        simulateNetworkDelay()
        requireActor(false)
        update { s ->
            require(input.status in listOf("Pending", "Confirmed", "Completed", "Cancelled", "NoShow"))
            val old = s.appointments.firstOrNull { it.id == id } ?: error("نوبت یافت نشد.")
            val newStart = input.newStartsAt
            val value = if (input.status == "Confirmed" && !newStart.isNullOrBlank()) {
                val startCal = JalaliDateHelper.parseIsoToCalendar(old.startsAt)
                val endCal = JalaliDateHelper.parseIsoToCalendar(old.endsAt)
                val duration = if (startCal != null && endCal != null) {
                    (endCal.timeInMillis - startCal.timeInMillis).coerceAtLeast(30 * 60 * 1000L)
                } else {
                    30 * 60 * 1000L
                }
                val newStartCal = JalaliDateHelper.parseIsoToCalendar(newStart)
                val newEndIso = if (newStartCal != null) {
                    val calEnd = java.util.Calendar.getInstance().apply {
                        timeInMillis = newStartCal.timeInMillis + duration
                    }
                    JalaliDateHelper.formatCalendarToIso(calEnd)
                } else {
                    old.endsAt
                }
                old.copy(status = input.status, startsAt = newStart, endsAt = newEndIso)
            } else {
                old.copy(status = input.status)
            }
            s.copy(appointments = s.appointments.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun moveAppointment(id: String, input: com.leon.be_nobat.domain.model.ManagementMoveAppointmentInput): Result<ManagementAppointment> = runCatching {
        simulateNetworkDelay()
        requireActor(false)
        update { s ->
            val appt = s.appointments.firstOrNull { it.id == id } ?: error("نوبت یافت نشد.")
            val durationA = ((JalaliDateHelper.parseIsoToCalendar(appt.endsAt)?.timeInMillis ?: 0L) -
                (JalaliDateHelper.parseIsoToCalendar(appt.startsAt)?.timeInMillis ?: 0L)).coerceAtLeast(15 * 60_000L)
            val swapId = input.swapWithAppointmentId?.takeIf { it.isNotBlank() }
            if (swapId != null) {
                val other = s.appointments.firstOrNull { it.id == swapId } ?: error("نوبت مقصد یافت نشد.")
                val durationB = ((JalaliDateHelper.parseIsoToCalendar(other.endsAt)?.timeInMillis ?: 0L) -
                    (JalaliDateHelper.parseIsoToCalendar(other.startsAt)?.timeInMillis ?: 0L)).coerceAtLeast(15 * 60_000L)
                val newACal = JalaliDateHelper.parseIsoToCalendar(other.startsAt) ?: java.util.Calendar.getInstance()
                val newAEnd = JalaliDateHelper.formatCalendarToIso(java.util.Calendar.getInstance().apply { timeInMillis = newACal.timeInMillis + durationA })
                val newBCal = JalaliDateHelper.parseIsoToCalendar(appt.startsAt) ?: java.util.Calendar.getInstance()
                val newBEnd = JalaliDateHelper.formatCalendarToIso(java.util.Calendar.getInstance().apply { timeInMillis = newBCal.timeInMillis + durationB })
                val updatedA = appt.copy(startsAt = other.startsAt, endsAt = newAEnd)
                val updatedB = other.copy(startsAt = appt.startsAt, endsAt = newBEnd)
                s.copy(appointments = s.appointments.map {
                    when (it.id) {
                        updatedA.id -> updatedA
                        updatedB.id -> updatedB
                        else -> it
                    }
                }) to updatedA
            } else {
                val startCal = JalaliDateHelper.parseIsoToCalendar(input.targetStartsAt) ?: java.util.Calendar.getInstance()
                val endIso = JalaliDateHelper.formatCalendarToIso(java.util.Calendar.getInstance().apply { timeInMillis = startCal.timeInMillis + durationA })
                val updated = appt.copy(startsAt = input.targetStartsAt, endsAt = endIso)
                s.copy(appointments = s.appointments.map { if (it.id == id) updated else it }) to updated
            }
        }
    }

    override suspend fun createWalkInAppointment(input: com.leon.be_nobat.domain.model.ManagementWalkInInput): Result<ManagementAppointment> = runCatching {
        simulateNetworkDelay()
        requireActor(false)
        update { s ->
            val branch = s.branches.firstOrNull { it.id == input.branchId } ?: error("شعبه یافت نشد.")
            val requestedIds = input.serviceIds.ifEmpty { listOfNotNull(input.serviceId) }.distinct()
            val selectedServices = requestedIds.mapNotNull { sid -> s.services.firstOrNull { it.id == sid } }
            if (selectedServices.isEmpty()) error("خدمت یافت نشد.")
            val resource = input.resourceId?.let { rid -> s.resources.firstOrNull { it.id == rid } }
            val id = demoId()
            val totalDurationMinutes = selectedServices.sumOf { it.durationMinutes }
            val totalPrice = selectedServices.sumOf { it.price }
            val startCal = JalaliDateHelper.parseIsoToCalendar(input.startsAt) ?: java.util.Calendar.getInstance()
            val endCal = java.util.Calendar.getInstance().apply {
                timeInMillis = startCal.timeInMillis + totalDurationMinutes * 60 * 1000L
            }
            val endsAtIso = JalaliDateHelper.formatCalendarToIso(endCal)
            val trackingCode = id.takeLast(8).uppercase()
            val appt = ManagementAppointment(
                id = id,
                branchId = branch.id,
                businessId = branch.businessId,
                businessName = branch.businessName ?: "",
                branchName = branch.name,
                customerId = demoId(),
                customerName = input.customerName?.ifBlank { "مشتری متفرقه" } ?: "مشتری متفرقه",
                customerEmail = "",
                customerPhoneNumber = input.phoneNumber,
                serviceId = selectedServices.first().id,
                serviceName = selectedServices.joinToString("، ") { it.name },
                serviceNames = selectedServices.map { it.name },
                resourceId = resource?.id,
                resourceName = resource?.name,
                startsAt = input.startsAt,
                endsAt = endsAtIso,
                finalPrice = totalPrice,
                currency = selectedServices.first().currency,
                status = "Confirmed",
                trackingCode = trackingCode,
                customerNote = input.note ?: "مراجعه حضوری / متفرقه",
            )
            s.copy(appointments = listOf(appt) + s.appointments) to appt
        }
    }

    override suspend fun listReviews(businessId: String?, branchId: String?, customerId: String?, status: String?, rating: Int?, includeInactive: Boolean?, page: Int, pageSize: Int): Result<ApiPage<ManagementReview>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            s.reviews.filter {
                (businessId == null || it.businessId == businessId) &&
                (branchId == null || it.branchId == branchId) &&
                (customerId == null || it.customerId == customerId) &&
                reviewStatusMatches(it.status, status) &&
                (rating == null || it.rating == rating) &&
                (includeInactive == true || it.active)
            }.map { r ->
                val bName = r.businessName ?: s.businesses.firstOrNull { it.id == r.businessId }?.name
                val brName = r.branchName ?: s.branches.firstOrNull { it.id == r.branchId }?.name
                r.copy(businessName = bName, branchName = brName)
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun moderateReview(id: String, input: ManagementModerationInput): Result<ManagementReview> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            require(input.status in listOf("Pending", "Approved", "Published", "Rejected"))
            val normalized = if (input.status == "Published") "Approved" else input.status
            val old = s.reviews.firstOrNull { it.id == id } ?: error("دیدگاه یافت نشد.")
            val bName = old.businessName ?: s.businesses.firstOrNull { it.id == old.businessId }?.name
            val brName = old.branchName ?: s.branches.firstOrNull { it.id == old.branchId }?.name
            val value = old.copy(status = normalized, managerReply = input.managerReply ?: old.managerReply, businessName = bName, branchName = brName)
            s.copy(reviews = s.reviews.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun replyReview(id: String, input: ManagementReplyInput): Result<ManagementReview> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.reviews.firstOrNull { it.id == id } ?: error("دیدگاه یافت نشد.")
            val newStatus = if (old.status == "Pending") "Published" else old.status
            val bName = old.businessName ?: s.businesses.firstOrNull { it.id == old.businessId }?.name
            val brName = old.branchName ?: s.branches.firstOrNull { it.id == old.branchId }?.name
            val value = old.copy(managerReply = input.managerReply, status = newStatus, businessName = bName, branchName = brName)
            s.copy(reviews = s.reviews.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun setReviewActive(id: String, active: Boolean): Result<ManagementReview> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            val old = s.reviews.firstOrNull { it.id == id } ?: error("دیدگاه یافت نشد.")
            val value = old.copy(active = active)
            s.copy(reviews = s.reviews.map { if (it.id == id) value else it }) to value
        }
    }

    override suspend fun deleteReview(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            require(s.reviews.any { it.id == id })
            s.copy(reviews = s.reviews.filterNot { it.id == id }) to Unit
        }
    }

    override suspend fun listCustomerReviews(businessId: String?, branchId: String?, customerId: String?, page: Int, pageSize: Int): Result<ApiPage<ManagementCustomerReview>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            s.customerReviews.filter {
                (businessId == null || it.businessId == businessId) &&
                (branchId == null || it.branchId == branchId) &&
                (customerId == null || it.customerId == customerId)
            }.demoPage(page, pageSize)
        }
    }

    override suspend fun listPendingCustomerReviews(page: Int, pageSize: Int): Result<ApiPage<ManagementAppointment>> = runCatching {
        simulateNetworkDelay()
        read { s ->
            s.appointments.filter { it.status == "Completed" && s.customerReviews.none { r -> r.appointmentId == it.id } }.demoPage(page, pageSize)
        }
    }

    override suspend fun createCustomerReview(input: ManagementCustomerReviewInput): Result<ManagementCustomerReview> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        val author = requireNotNull(tokenManager.currentSession()).user
        update { s ->
            val a = s.appointments.first { it.id == input.appointmentId }
            require(a.status == "Completed" && input.rating in 1..5)
            val id = demoId()
            require(s.customerReviews.none { it.appointmentId == a.id && it.id != id })
            val value = ManagementCustomerReview(
                id = id,
                appointmentId = a.id,
                businessId = a.businessId,
                branchId = a.branchId,
                customerId = a.customerId,
                customerName = a.customerName,
                authorId = author.id,
                authorName = author.displayName,
                rating = input.rating,
                comment = input.comment,
                createdAt = demoNow()
            )
            s.copy(customerReviews = s.customerReviews.filterNot { it.id == id } + value) to value
        }
    }

    override suspend fun updateCustomerReview(id: String, input: ManagementCustomerReviewInput): Result<ManagementCustomerReview> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        val author = requireNotNull(tokenManager.currentSession()).user
        update { s ->
            val a = s.appointments.first { it.id == input.appointmentId }
            require(a.status == "Completed" && input.rating in 1..5)
            require(s.customerReviews.any { it.id == id })
            require(s.customerReviews.none { it.appointmentId == a.id && it.id != id })
            val value = ManagementCustomerReview(
                id = id,
                appointmentId = a.id,
                businessId = a.businessId,
                branchId = a.branchId,
                customerId = a.customerId,
                customerName = a.customerName,
                authorId = author.id,
                authorName = author.displayName,
                rating = input.rating,
                comment = input.comment,
                createdAt = demoNow()
            )
            s.copy(customerReviews = s.customerReviews.filterNot { it.id == id } + value) to value
        }
    }

    override suspend fun deleteCustomerReview(id: String): Result<Unit> = runCatching {
        simulateNetworkDelay()
        requireActor(true)
        update { s ->
            require(s.customerReviews.any { it.id == id })
            s.copy(customerReviews = s.customerReviews.filterNot { it.id == id }) to Unit
        }
    }
}
