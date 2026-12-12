package com.app.builder.ui.component.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.app.builder.domain.EntityType
import com.app.builder.domain.Registry
import com.app.builder.domain.gateway.registry.RegistryEntry
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.registry.RegistryItem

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
        assertEquals(expected = "DELETE", actual = item(payload = "{\"title\":\"Fix the door\",\"deletedAt\":\"2026-11-09T10:00:00Z\"}").action)
        assertEquals(expected = "POST", actual = item(payload = "{\"title\":\"Fix the door\",\"deletedAt\":null}").action)
        assertEquals(expected = "POST", actual = item(payload = "{\"title\":\"Fix the door\"}").action)
    }

    /** Verifies that a request that is not a `POST` keeps its request type, even when its payload has a `deletedAt` value. */
    @Test
    fun otherRequestTypesAreKept() = runUnitTest {
        assertEquals(expected = "GET", actual = item(requestType = "GET", payload = "{\"deletedAt\":\"2026-11-09T10:00:00Z\"}").action)
        assertEquals(expected = "GET", actual = item(requestType = "GET", payload = null).action)
    }

    /** Verifies that the entity name is read from the field that names each entity type. */
    @Test
    fun entityNameFollowsTheEntityType() = runUnitTest {
        val payload = "{\"title\":\"Fix the door\",\"username\":\"jane\",\"name\":\"Boiler\"}"

        assertEquals(expected = "Fix the door", actual = item(entityType = EntityType.TASK, payload = payload).entityName)
        assertEquals(expected = "jane", actual = item(entityType = EntityType.ACCOUNT, payload = payload).entityName)
        listOf(EntityType.USER, EntityType.BUILDING, EntityType.EQUIPMENT, EntityType.MATERIAL, EntityType.FILE).forEach { entityType ->
            assertEquals(expected = "Boiler", actual = item(entityType = entityType, payload = payload).entityName, message = entityType.name)
        }
    }

    /** Verifies that there is no entity name for an entity type without one, a blank name, a missing field or no entity type. */
    @Test
    fun entityNameIsMissingWhenThePayloadHasNone() = runUnitTest {
        assertNull(actual = item(entityType = EntityType.TIME_PUNCH, payload = "{\"name\":\"Boiler\"}").entityName)
        assertNull(actual = item(entityType = EntityType.TASK, payload = "{\"title\":\" \"}").entityName)
        assertNull(actual = item(entityType = EntityType.TASK, payload = "{\"title\":null}").entityName)
        assertNull(actual = item(entityType = EntityType.TASK, payload = "{\"name\":\"Boiler\"}").entityName)
        assertNull(actual = item(entityType = null, payload = "{\"name\":\"Boiler\"}").entityName)
    }

    /** Verifies that a payload that is missing, is not JSON or is not a JSON object gives no entity name, keeps the request type and is shown as it is. */
    @Test
    fun payloadThatIsNotAnObjectIsShownAsItIs() = runUnitTest {
        listOf(null, "plain text {", "[{\"title\":\"Fix the door\",\"deletedAt\":\"2026-11-09T10:00:00Z\"}]").forEach { payload ->
            val item = item(payload = payload)

            assertNull(actual = item.entityName, message = payload)
            assertEquals(expected = "POST", actual = item.action, message = payload)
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
}
