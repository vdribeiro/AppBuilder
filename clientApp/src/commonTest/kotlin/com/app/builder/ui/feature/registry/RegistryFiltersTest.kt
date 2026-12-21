package com.app.builder.ui.feature.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import com.app.builder.core.platform.OS
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.registry.RegistryEntry
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.registry.Registry.Property
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RegistryFiltersTest: TestCase() {

    /**
     * Builds the item of [FakeData.registry] with the given request.
     *
     * @param requestType The HTTP method of the request.
     * @param entityType The type of the entity targeted by the request.
     * @param payload The request body.
     * @param indented Whether a JSON payload is shown over several indented lines.
     * @return The registry item.
     */
    private fun item(requestType: String = "POST", entityType: EntityType? = EntityType.TASK, payload: String?, indented: Boolean = false): RegistryItem {
        val registry: Registry = FakeData.registry.copy(requestType = requestType, entityType = entityType, payload = payload)
        return RegistryEntry(registry = registry, userName = "Jane").toRegistryItem(indented = indented)
    }

    /** Verifies that the item keeps the registry and the name of its user. */
    @Test
    fun keepsTheRegistryAndTheUserName() = runUnitTest {
        val item = item(payload = "{\"title\":\"Fix the door\"}")

        assertEquals(expected = FakeData.registry.requestUuid, actual = item.registry.requestUuid)
        assertEquals(expected = "Jane", actual = item.userName)
    }

    /** Verifies that a `POST` whose payload has a `deletedAt` value is shown as a `DELETE`, and one without it as a `POST`. */
    @Test
    fun postWithDeletedAtIsShownAsDelete() = runUnitTest {
        assertEquals(expected = "registry_request_type_delete", actual = item(payload = "{\"title\":\"Fix the door\",\"deletedAt\":\"2026-11-09T10:00:00Z\"}").actionKey)
        assertEquals(expected = "registry_request_type_post", actual = item(payload = "{\"title\":\"Fix the door\",\"deletedAt\":null}").actionKey)
        assertEquals(expected = "registry_request_type_post", actual = item(payload = "{\"title\":\"Fix the door\"}").actionKey)
    }

    /** Verifies that a write whose change the server recorded is shown as that change, whatever its request type and payload. */
    @Test
    fun recordedChangeIsShown() = runUnitTest {
        val expected = mapOf(
            Registry.Change.CREATED to ("registry_request_type_create" to RegistryReportKind.CREATED),
            Registry.Change.UPDATED to ("registry_request_type_update" to RegistryReportKind.UPDATED),
            Registry.Change.DELETED to ("registry_request_type_delete" to RegistryReportKind.DELETED),
            Registry.Change.RESTORED to ("registry_request_type_restore" to RegistryReportKind.RESTORED),
        )
        expected.forEach { [change, shown] ->
            val registry = FakeData.registry.copy(requestType = "POST", entityType = EntityType.TASK, payload = "{\"title\":\"Fix the door\"}", change = change)
            val item = RegistryEntry(registry = registry, userName = "Jane").toRegistryItem()

            assertEquals(expected = shown.first, actual = item.actionKey, message = change.name)
            assertEquals(expected = shown.second, actual = item.kind, message = change.name)
        }
    }

    /** Verifies that an account registry whose payload is an event is shown as that event. */
    @Test
    fun accountEventIsShown() = runUnitTest {
        val login = item(entityType = EntityType.ACCOUNT, payload = "login")
        val logout = item(entityType = EntityType.ACCOUNT, payload = "logout")

        assertEquals(expected = "report_registry_event_password_login", actual = login.actionKey)
        assertEquals(expected = RegistryReportKind.LOGIN, actual = login.kind)
        assertEquals(expected = "report_registry_event_logout", actual = logout.actionKey)
        assertEquals(expected = RegistryReportKind.LOGOUT, actual = logout.kind)
    }

    /** Verifies the kind of a request without a recorded change or event: saved for a `POST`, deleted for a `POST` with a `deletedAt` value, viewed for a `GET`. */
    @Test
    fun requestTypeGivesTheKind() = runUnitTest {
        assertEquals(expected = RegistryReportKind.SAVED, actual = item(payload = "{\"title\":\"Fix the door\"}").kind)
        assertEquals(expected = RegistryReportKind.DELETED, actual = item(payload = "{\"deletedAt\":\"2026-11-09T10:00:00Z\"}").kind)
        assertEquals(expected = RegistryReportKind.VIEWED, actual = item(requestType = "GET", payload = null).kind)
    }

    /** Verifies that a request that is not a `POST` keeps its request type, even when its payload has a `deletedAt` value. */
    @Test
    fun otherRequestTypesAreKept() = runUnitTest {
        assertEquals(expected = "registry_request_type_get", actual = item(requestType = "GET", payload = "{\"deletedAt\":\"2026-11-09T10:00:00Z\"}").actionKey)
        assertEquals(expected = "registry_request_type_get", actual = item(requestType = "GET", payload = null).actionKey)
    }

    /** Verifies that the item name is read from the field that names each entity type. */
    @Test
    fun itemNameFollowsTheEntityType() = runUnitTest {
        val payload = "{\"title\":\"Fix the door\",\"username\":\"jane\",\"key\":\"app_name\",\"identifier\":\"04A1B2\",\"name\":\"Boiler\"}"

        listOf(EntityType.TASK, EntityType.NOTIFICATION).forEach { entityType ->
            assertEquals(expected = "Fix the door", actual = item(entityType = entityType, payload = payload).itemName, message = entityType.name)
        }
        assertEquals(expected = "jane", actual = item(entityType = EntityType.ACCOUNT, payload = payload).itemName)
        assertEquals(expected = "app_name", actual = item(entityType = EntityType.TRANSLATION, payload = payload).itemName)
        assertEquals(expected = "04A1B2", actual = item(entityType = EntityType.REGISTERED_CODE, payload = payload).itemName)
        listOf(EntityType.USER, EntityType.ROLE, EntityType.BUILDING, EntityType.EQUIPMENT, EntityType.MATERIAL, EntityType.FILE).forEach { entityType ->
            assertEquals(expected = "Boiler", actual = item(entityType = entityType, payload = payload).itemName, message = entityType.name)
        }
    }

    /** Verifies that the item time is the time of a time punch or the fix time of a device location, and is missing for other entity types or an unreadable time. */
    @Test
    fun itemTimeFollowsTheEntityType() = runUnitTest {
        val payload = "{\"time\":\"2026-11-09T10:00:00Z\",\"fixTime\":\"2026-11-09T11:00:00Z\"}"

        assertEquals(expected = Instant.parse(input = "2026-11-09T10:00:00Z"), actual = item(entityType = EntityType.TIME_PUNCH, payload = payload).itemTime)
        assertEquals(expected = Instant.parse(input = "2026-11-09T11:00:00Z"), actual = item(entityType = EntityType.DEVICE_LOCATION, payload = payload).itemTime)
        assertNull(actual = item(entityType = EntityType.TASK, payload = payload).itemTime)
        assertNull(actual = item(entityType = EntityType.TIME_PUNCH, payload = "{\"time\":\"yesterday\"}").itemTime)
    }

    /** Verifies that there is no item name for an entity type without one, a blank name, a missing field or no entity type. */
    @Test
    fun itemNameIsMissingWhenThePayloadHasNone() = runUnitTest {
        assertNull(actual = item(entityType = EntityType.TIME_PUNCH, payload = "{\"name\":\"Boiler\"}").itemName)
        assertNull(actual = item(entityType = EntityType.TASK, payload = "{\"title\":\" \"}").itemName)
        assertNull(actual = item(entityType = EntityType.TASK, payload = "{\"title\":null}").itemName)
        assertNull(actual = item(entityType = EntityType.TASK, payload = "{\"name\":\"Boiler\"}").itemName)
        assertNull(actual = item(entityType = null, payload = "{\"name\":\"Boiler\"}").itemName)
    }

    /** Verifies that a payload that is missing, is not JSON or is not a JSON object gives no item name, keeps the request type and is shown as it is. */
    @Test
    fun payloadThatIsNotAnObjectIsShownAsItIs() = runUnitTest {
        listOf(null, "plain text {", "[{\"title\":\"Fix the door\",\"deletedAt\":\"2026-11-09T10:00:00Z\"}]").forEach { payload ->
            val item = item(payload = payload)

            assertNull(actual = item.itemName, message = payload)
            assertEquals(expected = "registry_request_type_post", actual = item.actionKey, message = payload)
            assertEquals(expected = payload, actual = item.payload, message = payload)
        }
    }

    /** Verifies that a JSON payload is shown over several lines only when indented, and that a payload that is not JSON is never changed. */
    @Test
    fun jsonPayloadIsIndentedOnRequest() = runUnitTest {
        val payload = "{\"title\":\"Fix the door\"}"

        assertEquals(expected = payload, actual = item(payload = payload).payload)
        val indented = item(payload = payload, indented = true).payload.orEmpty()
        assertTrue(actual = indented.lines().size > 1, message = indented)
        assertTrue(actual = indented.contains(other = "\"title\": \"Fix the door\""), message = indented)
        assertEquals(expected = "plain text {", actual = item(payload = "plain text {", indented = true).payload)
        assertNull(actual = item(payload = null, indented = true).payload)
    }

    /** Verifies that a search keeps a registry whose searched property contains it, ignoring case, for every property, and leaves it out when the property doesn't. */
    @Test
    fun searchesEveryProperty() = runUnitTest {
        val registry = FakeData.registry.copy(requestType = "GET", appVersion = "9.8.7", osVersion = "44", brand = "Acme", model = "Roadrunner", entityType = EntityType.TASK, payload = "{\"title\":\"Fix the door\"}")
        val item = RegistryEntry(registry = registry, userName = "Jane").toRegistryItem(indented = false)
        val texts = mapOf(
            Property.REQUEST_UUID to registry.requestUuid.toString(),
            Property.REQUEST_TYPE to "get",
            Property.REQUEST_UTC to registry.requestUtc.toString(),
            Property.REQUEST_SENT_UTC to registry.requestSentUtc.toString(),
            Property.USER_UUID to registry.userUuid.toString(),
            Property.USER_NAME to "jane",
            Property.APP_VERSION to "9.8.7",
            Property.DEVICE to "acme roadrunner ${registry.os.toString().uppercase()} 44",
            Property.DEVICE_UUID to registry.deviceUuid.toString(),
            Property.ENTITY_UUID to registry.entityUuid.toString(),
            Property.ENTITY_TYPE to "task",
            Property.ITEM to "fix the door",
            Property.PAYLOAD to "TITLE"
        )

        assertEquals(expected = Property.entries.toSet(), actual = texts.keys)
        texts.forEach { [property, text] ->
            val searchableProperties = listOf(element = property.name)
            assertEquals(expected = listOf(element = item), actual = listOf(element = item).filtered(actionBarData = ActionBarFile.Data(search = text, searchableProperties = searchableProperties)), message = property.name)
            assertEquals(expected = emptyList(), actual = listOf(element = item).filtered(actionBarData = ActionBarFile.Data(search = "no match", searchableProperties = searchableProperties)), message = property.name)
        }
    }

    /** Verifies that a search within an unknown property keeps nothing, and that a blank search keeps every registry. */
    @Test
    fun searchWithinUnknownPropertyKeepsNothing() = runUnitTest {
        val item = item(payload = null)

        assertEquals(expected = emptyList(), actual = listOf(element = item).filtered(actionBarData = ActionBarFile.Data(search = "post", searchableProperties = listOf(element = "UNKNOWN"))))
        assertEquals(expected = listOf(element = item), actual = listOf(element = item).filtered(actionBarData = ActionBarFile.Data(search = " ", searchableProperties = listOf(element = "UNKNOWN"))))
    }

    /** Verifies that sorting by each property in descending order gives the reverse of sorting by it in ascending order, and that an unknown sort property keeps the order. */
    @Test
    fun sortsByEveryProperty() = runUnitTest {
        val first = RegistryEntry(registry = FakeData.registry.copy(entityType = EntityType.TASK, payload = "{\"title\":\"Alpha\"}"), userName = "Anna").toRegistryItem(indented = false)
        val second = RegistryEntry(
            registry = FakeData.registry.copy(
                requestUuid = uuid(),
                requestType = "GET",
                requestUtc = FakeData.registry.requestUtc + 1.seconds,
                requestSentUtc = FakeData.registry.requestSentUtc + 1.seconds,
                userUuid = uuid(),
                appVersion = "2.0.0",
                os = OS.Ios,
                osVersion = "18",
                brand = "Apple",
                model = "iPhone",
                deviceUuid = uuid(),
                entityUuid = uuid(),
                entityType = EntityType.BUILDING,
                payload = "{\"name\":\"Beta\"}"
            ),
            userName = "Bruno"
        ).toRegistryItem(indented = false)

        Property.entries.forEach { property ->
            val ascending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = true))
            val descending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = false))

            assertEquals(expected = ascending.reversed(), actual = descending, message = property.name)
        }
        assertEquals(expected = listOf(second, first), actual = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = "UNKNOWN")))
    }

    /** Verifies that showing only the items of the current user keeps the registries of the changes that user made, and that every registry is kept otherwise. */
    @Test
    fun showMineKeepsTheCurrentUsers() = runUnitTest {
        val mine = RegistryEntry(registry = FakeData.registry, userName = null).toRegistryItem(indented = false)
        val other = RegistryEntry(registry = FakeData.registry.copy(requestUuid = uuid(), userUuid = uuid()), userName = null).toRegistryItem(indented = false)

        assertEquals(expected = listOf(element = mine), actual = listOf(mine, other).filtered(actionBarData = ActionBarFile.Data(showMine = true), userUuid = FakeData.registry.userUuid))
        assertEquals(expected = setOf(mine, other), actual = listOf(mine, other).filtered(actionBarData = ActionBarFile.Data(), userUuid = FakeData.registry.userUuid).toSet())
    }
}
