package com.app.builder.domain.usecase.devicetoken

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.app.builder.core.platform.OS
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.domain.devicetoken.DeviceToken
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class DeviceTokenUseCasesTest: TestCase() {

    /** Verifies that a device token can be registered, rotated, and removed. */
    @Test
    fun registerGetRemoveTokens() = runServerTest {
        val deviceTokenUseCases = dependency.get()
            .useCases
            .deviceTokenUseCases

        val userUuid = FakeData.adminUser.uuid
        assertTrue(actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().isEmpty())

        val deviceToken = DeviceToken(deviceUuid = uuid(), token = "fcm-token")
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = deviceToken))
        assertEquals(expected = listOf(deviceToken), actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().unstamped())

        val rotated = deviceToken.copy(token = "rotated-fcm-token")
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = rotated))
        assertEquals(expected = listOf(rotated), actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().unstamped())

        assertTrue(actual = deviceTokenUseCases.getTokens(userUuid = uuid()).successData().isEmpty())

        assertEquals(expected = Outcome.NotFound, actual = deviceTokenUseCases.removeToken(token = "unknown-token"))
        assertEquals(expected = Outcome.NotFound, actual = deviceTokenUseCases.removeToken(token = deviceToken.token))
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.removeToken(token = rotated.token))
        assertTrue(actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().isEmpty())
    }

    /** Verifies that removing a user's device removes only that user's registration of that device. */
    @Test
    fun removeDeviceTokenRemovesOnlyThatDevice() = runServerTest {
        val deviceTokenUseCases = dependency.get()
            .useCases
            .deviceTokenUseCases
        val userUuid = FakeData.adminUser.uuid
        val phone = DeviceToken(deviceUuid = uuid(), token = "phone", os = OS.Android)
        val browser = DeviceToken(deviceUuid = uuid(), token = "browser", os = OS.Web)
        val otherUserPhone = DeviceToken(deviceUuid = uuid(), token = "other-phone", os = OS.Android)
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = phone))
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = browser))
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = FakeData.user.uuid, registration = otherUserPhone))

        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.removeDeviceToken(userUuid = userUuid, deviceUuid = phone.deviceUuid!!))
        assertEquals(expected = Outcome.NotFound, actual = deviceTokenUseCases.removeDeviceToken(userUuid = userUuid, deviceUuid = otherUserPhone.deviceUuid!!))

        assertEquals(expected = listOf(browser), actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().unstamped())
        assertEquals(expected = listOf(otherUserPhone), actual = deviceTokenUseCases.getTokens(userUuid = FakeData.user.uuid).successData().unstamped())
    }

    /** Verifies that a registered device token keeps the operating system of its device. */
    @Test
    fun registerTokenKeepsTheOs() = runServerTest {
        val deviceTokenUseCases = dependency.get()
            .useCases
            .deviceTokenUseCases
        val userUuid = FakeData.adminUser.uuid
        val phone = DeviceToken(deviceUuid = uuid(), token = "phone", os = OS.Android)
        val browser = DeviceToken(deviceUuid = uuid(), token = "browser", os = OS.Web)
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = phone))
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = browser))

        assertEquals(expected = setOf(phone, browser), actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().unstamped().toSet())
    }

    /**
     * Verifies that registering under another user's device UUID cannot drop that user's registration.
     * The device UUID arrives from the client and is discoverable through the request registry, so nothing but the key's shape stops one account from silently cutting off another's push delivery.
     */
    @Test
    fun registerTokenCannotDisplaceAnotherUsersDevice() = runServerTest {
        val deviceTokenUseCases = dependency.get()
            .useCases
            .deviceTokenUseCases

        val victim = FakeData.user.uuid
        val attacker = FakeData.adminUser.uuid
        val deviceUuid = uuid()

        val victimToken = DeviceToken(deviceUuid = deviceUuid, token = "victim-token")
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = victim, registration = victimToken))

        // The attacker claims the victim's device uuid, carrying a token of its own since it cannot know the victim's.
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = attacker, registration = DeviceToken(deviceUuid = deviceUuid, token = "attacker-token")))

        assertEquals(expected = listOf(victimToken), actual = deviceTokenUseCases.getTokens(userUuid = victim).successData().unstamped())
    }

    /**
     * Verifies that a device changing hands moves the registration rather than leaving two.
     * The incoming token already belongs to another account, which only happens when the same app install signs in as someone else, and the stale row would otherwise keep delivering the previous user's notifications to whoever is holding the device now.
     */
    @Test
    fun registerTokenMovesTheRegistrationWhenADeviceChangesHands() = runServerTest {
        val deviceTokenUseCases = dependency.get()
            .useCases
            .deviceTokenUseCases

        val previous = FakeData.user.uuid
        val next = FakeData.adminUser.uuid
        val shared = DeviceToken(deviceUuid = uuid(), token = "shared-install-token")

        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = previous, registration = shared))
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = next, registration = shared))

        assertTrue(actual = deviceTokenUseCases.getTokens(userUuid = previous).successData().isEmpty())
        assertEquals(expected = listOf(shared), actual = deviceTokenUseCases.getTokens(userUuid = next).successData().unstamped())
    }

    /** Verifies that one user keeps a registration per device, so signing in on a second device does not displace the first. */
    @Test
    fun registerTokenKeepsOneRegistrationPerDevice() = runServerTest {
        val deviceTokenUseCases = dependency.get()
            .useCases
            .deviceTokenUseCases

        val userUuid = FakeData.user.uuid
        val phone = DeviceToken(deviceUuid = uuid(), token = "phone-token")
        val tablet = DeviceToken(deviceUuid = uuid(), token = "tablet-token")

        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = phone))
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = tablet))
        assertEquals(expected = setOf(phone, tablet), actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().toSet())

        // Rotating one device's token leaves the other device alone.
        val rotatedPhone = phone.copy(token = "phone-token-rotated")
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.registerToken(userUuid = userUuid, registration = rotatedPhone))
        assertEquals(expected = setOf(rotatedPhone, tablet), actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().toSet())

        // As does dropping one.
        assertEquals(expected = Outcome.Success(data = Unit), actual = deviceTokenUseCases.removeToken(token = rotatedPhone.token))
        assertEquals(expected = listOf(tablet), actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().unstamped())
    }

    /** Verifies that when the database fails, its reads and writes report [Outcome.Error] rather than an empty list, an unknown token or a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val deviceTokenUseCases = dependency.get()
            .useCases
            .deviceTokenUseCases
        database.get().reset()

        listOf(
            "registerToken" to deviceTokenUseCases.registerToken(userUuid = FakeData.user.uuid, registration = DeviceToken(deviceUuid = uuid(), token = "token")),
            "getTokens" to deviceTokenUseCases.getTokens(userUuid = FakeData.user.uuid),
            "removeToken" to deviceTokenUseCases.removeToken(token = "token")
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }
}
