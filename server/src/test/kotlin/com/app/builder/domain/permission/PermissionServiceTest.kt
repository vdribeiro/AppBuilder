package com.app.builder.domain.permission

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class PermissionServiceTest: TestCase() {

    /** Verifies that a user who is not cached is loaded from their account and cached, and that a user without an account has no access. */
    @Test
    fun getLoadsTheAccountOfAnUncachedUser() = runServerTest {
        val permissionService = dependency.get().permissionService

        val access = UserAccess(permissions = FakeData.account.permissions, deletedAt = null)
        assertEquals(expected = Outcome.Success(data = access), actual = permissionService.get(userUuid = FakeData.user.uuid))
        assertEquals(expected = Outcome.Rejected, actual = permissionService.get(userUuid = uuid()))
    }

    /** Verifies that permissions set on one instance propagate to another and are cleared after stop. */
    @Test
    fun startSetGetStop() = runServerTest {
        val permissionService = dependency.get().permissionService
        val otherInstance = PermissionManager(instanceSignal = instanceSignal, accountUseCases = dependency.get().useCases.accountUseCases)
        val userUuid = uuid()

        permissionService.start()
        otherInstance.start()

        awaitUntil { instanceSignal.subscriptions.value > 0 }

        val access = UserAccess(permissions = FakeData.account.permissions, deletedAt = null)
        assertEquals(expected = Outcome.Rejected, actual = permissionService.get(userUuid = userUuid))
        permissionService.set(userUuid = userUuid, access = access)
        assertEquals(expected = Outcome.Success(data = access), actual = permissionService.get(userUuid = userUuid))

        awaitUntil { otherInstance.get(userUuid = userUuid) is Outcome.Success }
        assertEquals(expected = Outcome.Success(data = access), actual = otherInstance.get(userUuid = userUuid))

        // A removal has to propagate as a removal: decoding it as non-null would fail and leave the other instance serving a stale entry.
        permissionService.set(userUuid = userUuid, access = null)
        awaitUntil { otherInstance.get(userUuid = userUuid) == Outcome.Rejected }
        permissionService.stop()
        otherInstance.stop()

        assertEquals(expected = Outcome.Rejected, actual = permissionService.get(userUuid = userUuid))
        assertEquals(expected = Outcome.Rejected, actual = otherInstance.get(userUuid = userUuid))
    }

    /** Verifies that starting an already started service does not open a second observation of the instance signal. */
    @Test
    fun startIsIdempotent() = runServerTest {
        val permissionService = dependency.get().permissionService

        permissionService.start()
        permissionService.start()
        awaitUntil { instanceSignal.subscriptions.value > 0 }

        assertEquals(expected = 1, actual = instanceSignal.subscriptions.value)
        permissionService.stop()
        awaitUntil { instanceSignal.subscriptions.value == 0 }
    }

    /** Verifies that an instance that was never started keeps its own cache, but does not pick up updates set on other instances. */
    @Test
    fun unstartedInstanceIgnoresOtherInstances() = runServerTest {
        val permissionService = dependency.get().permissionService
        val otherInstance = PermissionManager(instanceSignal = instanceSignal, accountUseCases = dependency.get().useCases.accountUseCases)
        val userUuid = uuid()
        val access = UserAccess(permissions = FakeData.account.permissions, deletedAt = null)

        permissionService.set(userUuid = userUuid, access = access)
        assertEquals(expected = Outcome.Success(data = access), actual = permissionService.get(userUuid = userUuid))

        delay(timeMillis = 200)
        assertEquals(expected = Outcome.Rejected, actual = otherInstance.get(userUuid = userUuid))

        permissionService.set(userUuid = userUuid, access = null)
        assertEquals(expected = Outcome.Rejected, actual = permissionService.get(userUuid = userUuid))
    }

    /** Verifies that permission updates are relayed with the sending instance id, so the sender can skip its own echo. */
    @Test
    fun setTagsPayloadWithInstanceId() = runServerTest {
        val permissionService = dependency.get().permissionService
        val envelopes = mutableListOf<String>()
        coroutineScope {
            val job = launch { instanceSignal.observe(channel = "permissions").collect { envelopes.add(element = it) } }
            awaitUntil { instanceSignal.subscriptions.value > 0 }

            permissionService.set(userUuid = FakeData.user.uuid, access = UserAccess(permissions = FakeData.account.permissions, deletedAt = null))
            awaitUntil { envelopes.isNotEmpty() }

            assertNotNull(actual = envelopes.single().substringBefore(delimiter = '|').toUuid())
            job.cancel()
        }
    }
}
