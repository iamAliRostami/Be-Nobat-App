package com.leon.be_nobat.ui.view_models

import com.leon.be_nobat.data.remote.ApiItems
import com.leon.be_nobat.data.remote.ApiPage
import com.leon.be_nobat.domain.model.*
import com.leon.be_nobat.domain.repository.*
import com.leon.be_nobat.domain.usecase.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class HomeLoadingTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private val favorites = object : FavoriteRepository {
        override suspend fun listFavorites(page: Int, pageSize: Int): Result<ApiPage<Business>> {
            delay(100)
            return Result.success(ApiPage())
        }
        override suspend fun addFavorite(businessId: String) = Result.success(Unit)
        override suspend fun removeFavorite(businessId: String) = Result.success(Unit)
    }

    private open class Businesses : BusinessRepository {
        var categoryCalls = 0
        var active = 0
        var peak = 0
        suspend fun networkDelay() {
            active++
            peak = maxOf(peak, active)
            try { delay(100) } finally { active-- }
        }
        override suspend fun listBusinesses(q: String?, city: String?, category: String?, page: Int, pageSize: Int, lat: Double?, lng: Double?, maxDistanceKm: Double?): Result<ApiPage<Business>> {
            delay(100)
            return Result.success(ApiPage((1..6).map { Business(id = "$it") }, total = 6))
        }
        override suspend fun getCategories(): Result<ApiItems<Category>> {
            categoryCalls++
            delay(100)
            return Result.success(ApiItems())
        }
        override suspend fun listBranches(businessId: String): Result<ApiItems<Branch>> {
            networkDelay()
            return Result.success(ApiItems(listOf(Branch(id = businessId))))
        }
        override suspend fun listBranchServices(businessId: String, branchId: String): Result<ApiItems<Service>> {
            networkDelay()
            return Result.success(ApiItems(listOf(Service(id = "a"), Service(id = "b"))))
        }
        override suspend fun getBusiness(id: String): Result<BusinessDetail> = error("unused")
        override suspend fun listBusinessReviews(id: String, page: Int, pageSize: Int): Result<ApiPage<PublicReview>> = error("unused")
        override suspend fun listProviders(businessId: String, branchId: String, serviceIds: String): Result<ApiItems<Provider>> = error("unused")
        override suspend fun getCatalog(page: Int, pageSize: Int): Result<ApiPage<ServiceCatalogItem>> = error("unused")
    }

    private fun model(repo: Businesses, booking: BookingRepository? = null) = HomeViewModel(
        ListBusinessesUseCase(repo), ToggleFavoriteUseCase(favorites), ListFavoritesUseCase(favorites),
        GetCategoriesUseCase(repo), ListBranchesUseCase(repo), ListBranchServicesUseCase(repo),
        booking?.let { GetSlotsUseCase(it) },
    )

    @Test fun `startup requests categories once and overlaps independent requests`() = runTest(dispatcher) {
        val repo = Businesses()
        val vm = model(repo)
        advanceUntilIdle()
        assertEquals(1, repo.categoryCalls)
        assertEquals(100L, currentTime)
        assertEquals(6, vm.state.value.items.size)
    }

    @Test fun `slow obsolete refresh cannot overwrite newer search`() = runTest(dispatcher) {
        val repo = object : Businesses() {
            override suspend fun listBusinesses(q: String?, city: String?, category: String?, page: Int, pageSize: Int, lat: Double?, lng: Double?, maxDistanceKm: Double?): Result<ApiPage<Business>> {
                // Simulate a source that returns despite cancellation.
                withContext(NonCancellable) { delay(if (q == "old") 1000 else 100) }
                return Result.success(ApiPage(listOf(Business(id = q ?: "initial")), total = 1))
            }
        }
        val vm = model(repo)
        advanceUntilIdle()
        vm.updateQuery("old")
        vm.refresh(false)
        runCurrent()
        vm.updateQuery("new")
        vm.refresh(false)
        advanceUntilIdle()
        assertEquals("new", vm.state.value.items.single().id)
        assertFalse(vm.state.value.refreshing)
        assertNull(vm.state.value.error)
    }

    @Test fun `refresh cancels obsolete pagination and blocks duplicate page requests`() = runTest(dispatcher) {
        var pageTwoCalls = 0
        val repo = object : Businesses() {
            override suspend fun listBusinesses(q: String?, city: String?, category: String?, page: Int, pageSize: Int, lat: Double?, lng: Double?, maxDistanceKm: Double?): Result<ApiPage<Business>> {
                if (page == 2) pageTwoCalls++
                withContext(NonCancellable) { delay(if (page == 2) 1000 else 100) }
                return Result.success(ApiPage(listOf(Business(id = "${q ?: "initial"}-$page")), page, 1, 2))
            }
        }
        val vm = model(repo)
        advanceUntilIdle()
        vm.loadMore()
        vm.loadMore()
        runCurrent()
        vm.updateQuery("new")
        vm.refresh(false)
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(1, pageTwoCalls)
        assertEquals(listOf("new-1"), vm.state.value.items.map { it.id })
        assertEquals(1, vm.state.value.page)
    }

    @Test fun `six businesses load slots with at most three concurrent requests`() = runTest(dispatcher) {
        val repo = Businesses()
        val booking = object : BookingRepository {
            override suspend fun getSlots(businessId: String, branchId: String, serviceIds: String, date: String, resourceId: String?): Result<SlotsResponse> {
                repo.networkDelay()
                return Result.success(SlotsResponse(slots = listOf(Slot(startsAt = "2099-01-01T10:00:00"))))
            }
            override suspend fun createAppointment(input: BookingInput): Result<Appointment> = error("unused")
            override suspend fun listAppointments(status: String?, page: Int, pageSize: Int): Result<ApiPage<Appointment>> = error("unused")
            override suspend fun getAppointment(id: String): Result<Appointment> = error("unused")
            override suspend fun cancelAppointment(id: String): Result<Appointment> = error("unused")
            override suspend fun createReview(id: String, input: ReviewInput): Result<ReviewCreated> = error("unused")
        }
        val vm = model(repo, booking)
        advanceUntilIdle()
        val start = currentTime
        vm.loadTodaySlots(true)
        advanceUntilIdle()
        assertEquals(3, repo.peak)
        assertEquals(800L, currentTime - start)
        assertEquals(12, vm.state.value.todaySlots.size)
        assertFalse(vm.state.value.loadingTodaySlots)

        // Switching dates during a request must cancel the old pipeline without
        // exposing cancellation as an error or exceeding the concurrency cap.
        vm.loadTodaySlots(false)
        runCurrent()
        vm.loadTodaySlots(true)
        advanceUntilIdle()
        assertTrue(vm.state.value.todaySlotsForTomorrow)
        assertEquals(12, vm.state.value.todaySlots.size)
        assertEquals(3, repo.peak)
        assertNull(vm.state.value.todaySlotsError)
        assertFalse(vm.state.value.loadingTodaySlots)
    }
}
