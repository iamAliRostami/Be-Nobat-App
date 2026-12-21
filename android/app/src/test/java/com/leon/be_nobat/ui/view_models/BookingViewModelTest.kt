package com.leon.be_nobat.ui.view_models

import com.leon.be_nobat.data.demo.DemoBusinessRepository
import com.leon.be_nobat.data.demo.DemoDataStore
import com.leon.be_nobat.data.remote.ApiItems
import com.leon.be_nobat.domain.model.Appointment
import com.leon.be_nobat.domain.model.BookingInput
import com.leon.be_nobat.domain.model.Branch
import com.leon.be_nobat.domain.model.Provider
import com.leon.be_nobat.domain.model.Service
import com.leon.be_nobat.domain.model.Slot
import com.leon.be_nobat.domain.model.SlotsResponse
import com.leon.be_nobat.domain.repository.BookingRepository
import com.leon.be_nobat.domain.repository.BusinessRepository
import com.leon.be_nobat.domain.usecase.CreateAppointmentUseCase
import com.leon.be_nobat.domain.usecase.GetSlotsUseCase
import com.leon.be_nobat.domain.usecase.ListBranchServicesUseCase
import com.leon.be_nobat.domain.usecase.ListBranchesUseCase
import com.leon.be_nobat.domain.usecase.ListProvidersUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class BookingViewModelTest {
    @get:Rule val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val firstDay = "2026-12-20"
    private val secondDay = "2026-12-21"
    private var created = 0

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun model(): BookingViewModel {
        val demo = DemoBusinessRepository(DemoDataStore(folder.root, Json))
        val catalog = object : BusinessRepository by demo {
            override suspend fun listBranches(businessId: String) =
                Result.success(ApiItems(listOf(Branch(id = "branch"))))

            override suspend fun listBranchServices(businessId: String, branchId: String) =
                Result.success(ApiItems(listOf(Service(id = "service"))))

            override suspend fun listProviders(businessId: String, branchId: String, serviceIds: String) =
                Result.success(ApiItems(listOf(Provider(id = "provider"))))
        }
        val booking = object : BookingRepository {
            override suspend fun getSlots(
                businessId: String,
                branchId: String,
                serviceIds: String,
                date: String,
                resourceId: String?,
            ): Result<SlotsResponse> {
                withContext(NonCancellable) { delay(if (date == firstDay) 500 else 50) }
                val time = Slot(resourceId = "provider", startsAt = "${date}T10:00:00+03:30")
                return Result.success(SlotsResponse(date = date, slots = listOf(time)))
            }

            override suspend fun createAppointment(input: BookingInput): Result<Appointment> {
                created++
                delay(50)
                return Result.success(Appointment(trackingCode = "ABC"))
            }

            override suspend fun listAppointments(status: String?, page: Int, pageSize: Int) = error("unused")
            override suspend fun getAppointment(id: String) = error("unused")
            override suspend fun cancelAppointment(id: String) = error("unused")
            override suspend fun createReview(id: String, input: com.leon.be_nobat.domain.model.ReviewInput) = error("unused")
        }
        return BookingViewModel(
            ListBranchesUseCase(catalog),
            ListBranchServicesUseCase(catalog),
            ListProvidersUseCase(catalog),
            GetSlotsUseCase(booking),
            CreateAppointmentUseCase(booking),
        )
    }

    @Test
    fun `a slow response and stale slot cannot overwrite the selected day`() = runTest(dispatcher) {
        val vm = model()
        vm.setBusinessId("business", initialDate = firstDay)
        runCurrent()
        vm.setDate(secondDay)
        advanceUntilIdle()

        assertEquals(secondDay, vm.state.value.slots?.date)
        assertFalse(vm.state.value.loadingSlots)
        vm.selectSlot(Slot(resourceId = "provider", startsAt = "${firstDay}T10:00:00+03:30"))
        assertNull(vm.state.value.selectedSlot)
    }

    @Test
    fun `recreation retains the current date and repeated confirmation submits once`() = runTest(dispatcher) {
        val vm = model()
        vm.setBusinessId("business", initialServiceId = "service", initialDate = firstDay)
        advanceUntilIdle()
        vm.setDate(secondDay)
        advanceUntilIdle()
        vm.setBusinessId("business", initialServiceId = "service", initialDate = firstDay)
        assertEquals(secondDay, vm.state.value.date)

        vm.selectSlot(vm.state.value.slots!!.slots.single())
        vm.setTerms(true)
        vm.book()
        vm.book()
        advanceUntilIdle()
        vm.book()
        advanceUntilIdle()

        assertEquals(1, created)
        assertEquals("ABC", vm.state.value.bookedTrackingCode)
    }
}
