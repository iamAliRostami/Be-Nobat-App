package com.leon.be_nobat.data.demo

import com.leon.be_nobat.data.local.TokenManager
import com.leon.be_nobat.domain.interfaces.ICryptoManager
import com.leon.be_nobat.domain.model.BusinessRequest
import com.leon.be_nobat.helpers.JalaliDateHelper
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlatformBusinessLifecycleTest {
    @get:Rule val temp = TemporaryFolder()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun createEnv(): Triple<DemoDataStore, DemoAuthRepository, DemoPlatformRepository> {
        val db = DemoDataStore(temp.root, json)
        val dataStore = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create {
            java.io.File(temp.root, "test_${System.nanoTime()}.preferences_pb")
        }
        val token = TokenManager(dataStore, json, object : ICryptoManager {
            override fun encrypt(threshold: String) = threshold
            override fun decrypt(encryptedData: String) = encryptedData
        })
        return Triple(db, DemoAuthRepository(db, token), DemoPlatformRepository(db, token))
    }

    @Test
    fun approving_renewal_request_updates_existing_business_without_creating_duplicate() = runBlocking {
        val (db, auth, platform) = createEnv()
        auth.login("admin@benobat.ir", "Demo1234!").getOrThrow()

        val beforeState = db.read { it }
        val existingBiz = beforeState.businesses.first()
        val initialBizCount = beforeState.businesses.size
        val ownerId = beforeState.users.first().id

        val reqId = "req-renew-test-1"
        db.update { s ->
            val req = BusinessRequest(
                id = reqId,
                userId = ownerId,
                userName = "Owner",
                businessName = existingBiz.name,
                category = existingBiz.category,
                city = existingBiz.city,
                description = "Renewal",
                contactPhone = "09120000000",
                firstBranchName = "Main",
                firstBranchAddress = "Tehran",
                status = "Pending",
                approvedBusinessId = existingBiz.id,
                createdAt = JalaliDateHelper.getTodayIso(),
                planType = "Quarterly",
                planDurationMonths = 3,
            )
            s.copy(businessRequests = listOf(req) + s.businessRequests) to Unit
        }

        val approved = platform.approveBusinessRequest(reqId, "Annual").getOrThrow()
        assertEquals("Approved", approved.status)
        assertEquals("Annual", approved.planType)

        val afterState = db.read { it }
        assertEquals(initialBizCount, afterState.businesses.size)
        val updatedBiz = afterState.businesses.first { it.id == existingBiz.id }
        assertEquals("Annual", updatedBiz.planType)
    }

    @Test
    fun deleting_business_removes_business_and_dependents_while_preserving_owner_user() = runBlocking {
        val (db, auth, platform) = createEnv()
        auth.login("admin@benobat.ir", "Demo1234!").getOrThrow()

        val beforeState = db.read { it }
        val targetBiz = beforeState.businesses.first()
        val branchIds = beforeState.branches.filter { it.businessId == targetBiz.id }.map { it.id }.toSet()
        val ownerIds = beforeState.memberships.filter { it.branchId in branchIds }.map { it.userId }.toSet()
        assertTrue(ownerIds.isNotEmpty())

        platform.deleteBusiness(targetBiz.id).getOrThrow()

        val afterState = db.read { it }
        assertFalse(afterState.businesses.any { it.id == targetBiz.id })
        assertFalse(afterState.branches.any { it.businessId == targetBiz.id })
        assertFalse(afterState.services.any { it.businessId == targetBiz.id })
        assertFalse(afterState.appointments.any { it.businessId == targetBiz.id })
        assertTrue(afterState.businessRequests.none { it.approvedBusinessId == targetBiz.id })

        ownerIds.forEach { uid ->
            val user = afterState.users.firstOrNull { it.id == uid }
            assertNotNull("Owner user $uid should remain in users", user)
            assertTrue("Owner user $uid should remain active", user!!.active)
        }
    }
}
