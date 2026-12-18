package com.app.builder.ui.navigation.nfc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.nfc.NfcContent
import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.data.http.PASSWORD_ONLY_USER_UUID
import com.app.builder.data.http.TAG_SECRET
import com.app.builder.domain.EntityType
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.link.Link
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

class NfcScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** A building to pick. */
    private val building = Link(uuid = FakeData.building.uuid, name = FakeData.building.name)

    /**
     * Logs in with [credentials] and creates the store.
     *
     * @param credentials The credentials to log in with.
     * @return The NFC screen store.
     */
    private suspend fun store(credentials: UserCredentials = FakeData.adminCredentials, lastKnownLocation: DeviceLocationFix? = null): NfcScreenStore {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = credentials)
        return store {
            NfcScreenStore(
                state = NfcScreenState(),
                authenticationUseCases = useCases.authenticationUseCases,
                accountUseCases = useCases.accountUseCases,
                registeredCodeUseCases = useCases.registeredCodeUseCases,
                lastKnownLocation = { lastKnownLocation }
            )
        }
    }

    /** The serial number of the tag that is written and read. */
    private val tagId = "04A1B2C3D4E5F6"

    /** A location of this device. */
    private val fix = DeviceLocationFix(
        uuid = uuid(),
        provider = "gps",
        fixTime = 1_600_000_000_000,
        deviceTime = 1_600_000_001_000,
        latitude = 38.7223,
        longitude = -9.1393,
        altitude = null,
        accuracy = 5.0,
        bearing = null,
        speed = null,
    )

    /** Verifies that tags can be registered only while the registered codes flag is on, that registering starts without a place, that the location of this device fills it on request and that stopping clears it, and that an invalid or incomplete place can't be written. */
    @Test
    fun registrationPlace() = runUnitTest {
        val store = store(lastKnownLocation = fix)
        assertFalse(actual = store.stateFlow.first { it.writable }.registrable)

        ClientFlags.set { it.copy(registeredCodes = true) }
        store.stateFlow.first { it.registrable }

        store.send(action = NfcScreenAction.ChangeRegister(register = true))
        assertEquals(expected = "" to "", actual = store.stateFlow.value.latitude to store.stateFlow.value.longitude)
        assertTrue(actual = store.stateFlow.value.register && store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.UseLocation)
        val filled = store.stateFlow.first { it.latitude.isNotEmpty() }
        assertEquals(expected = fix.latitude to fix.longitude, actual = filled.latitude.toDouble() to filled.longitude.toDouble())
        assertTrue(actual = filled.writeReady)

        store.send(action = NfcScreenAction.ChangeLatitude(latitude = "91"))
        assertTrue(actual = store.stateFlow.value.latitudeError && !store.stateFlow.value.writeReady)
        store.send(action = NfcScreenAction.ChangeLatitude(latitude = ""))
        assertTrue(actual = store.stateFlow.value.latitudeError && !store.stateFlow.value.writeReady)
        store.send(action = NfcScreenAction.ChangeLongitude(longitude = ""))
        assertTrue(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.UseLocation)
        store.stateFlow.first { it.latitude.isNotEmpty() }
        store.send(action = NfcScreenAction.ChangeRegister(register = false))
        assertEquals(expected = "" to "", actual = store.stateFlow.value.latitude to store.stateFlow.value.longitude)
        assertFalse(actual = store.stateFlow.value.register)
    }

    /** Verifies that a written tag is registered with what its instruction does and the place of this device, is shown as the registration of that tag once read, and loses it when its registration is removed. */
    @Test
    fun registerWrittenTag() = runUnitTest {
        ClientFlags.set { it.copy(registeredCodes = true) }
        val store = store(lastKnownLocation = fix)
        store.stateFlow.first { it.writable && it.registrable }
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.BUILDING))
        store.send(action = NfcScreenAction.ChangeEntity(entity = building))
        store.send(action = NfcScreenAction.ChangeRegister(register = true))
        store.send(action = NfcScreenAction.UseLocation)
        store.stateFlow.first { it.latitude.isNotEmpty() }

        store.send(action = NfcScreenAction.TagWritten(id = tagId, records = listOfNotNull(store.stateFlow.value.record)))
        store.send(action = NfcScreenAction.ChangeTag(tag = NfcTag(id = tagId, records = emptyList())))

        val registeredCode = store.stateFlow.first { it.registeredCode != null }.registeredCode
        assertEquals(expected = RegisteredCode.Instruction.OPEN, actual = registeredCode?.instruction)
        assertEquals(expected = EntityType.BUILDING to building.uuid, actual = registeredCode?.entityType to registeredCode?.entityUuid)
        assertEquals(expected = fix.latitude to fix.longitude, actual = registeredCode?.latitude to registeredCode?.longitude)
        assertTrue(actual = store.stateFlow.value.registrationRemovable)
        assertNull(actual = store.stateFlow.value.registrationMessage)

        store.send(action = NfcScreenAction.RemoveRegistration)
        store.stateFlow.first { it.registeredCode == null }
    }

    /** Verifies that a tag registered without an available location is registered without a place, that asking for the location then says it is unavailable, as a denied permission says so, that a tag without a serial number is not registered and says so, and that writing a tag without registering it removes its registration. */
    @Test
    fun registerWrittenTagMessages() = runUnitTest {
        ClientFlags.set { it.copy(registeredCodes = true) }
        val store = store()
        store.stateFlow.first { it.writable && it.registrable }
        store.send(action = NfcScreenAction.ChangeRegister(register = true))
        val record = NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH)

        listOf(NfcScreenAction.UseLocation to "device_location_unavailable", NfcScreenAction.LocationPermissionDenied to "device_location_permission_denied").forEach { [action, message] ->
            store.send(action = action)
            assertEquals(expected = message, actual = store.stateFlow.first { it.registrationMessage != null }.registrationMessage)
            store.send(action = NfcScreenAction.ClearRegistrationMessage)
        }

        store.send(action = NfcScreenAction.TagWritten(id = "", records = listOf(record)))
        assertEquals(expected = "nfc_register_no_identifier", actual = store.stateFlow.first { it.registrationMessage != null }.registrationMessage)
        store.send(action = NfcScreenAction.ClearRegistrationMessage)

        store.send(action = NfcScreenAction.TagWritten(id = tagId, records = listOf(record)))
        store.send(action = NfcScreenAction.ChangeTag(tag = NfcTag(id = tagId, records = emptyList())))
        val registeredCode = store.stateFlow.first { it.registeredCode != null }.registeredCode
        assertEquals(expected = RegisteredCode.Instruction.CREATE to EntityType.TIME_PUNCH, actual = registeredCode?.instruction to registeredCode?.entityType)
        assertNull(actual = registeredCode?.latitude)

        store.send(action = NfcScreenAction.ChangeRegister(register = false))
        store.send(action = NfcScreenAction.TagWritten(id = tagId, records = listOf(record)))
        store.stateFlow.first { it.registeredCode == null }
    }

    /** Verifies that a user with the NFC permission can write tags, starting with an instruction to open the user list, which the accounts type opens without a picked account. */
    @Test
    fun writableWithPermission() = runUnitTest {
        val state = store().stateFlow.first { it.loginWritable }

        assertTrue(actual = state.writable)
        assertEquals(expected = NfcRecord.Open(entityType = EntityType.ACCOUNT), actual = state.record)
        assertFalse(actual = state.login)
        assertTrue(actual = state.entityPickable && state.writeReady)
    }

    /** Verifies the types an open instruction and a create instruction are offered, in order. */
    @Test
    fun entityTypesByKind() = runUnitTest {
        val store = store()

        assertEquals(
            expected = listOf(EntityType.ACCOUNT, EntityType.USER, EntityType.TIME_PUNCH, EntityType.BUILDING, EntityType.EQUIPMENT, EntityType.MATERIAL, EntityType.TASK, EntityType.DEVICE_LOCATION),
            actual = store.stateFlow.value.entityTypes
        )
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.DEVICE_LOCATION))
        assertTrue(actual = store.stateFlow.value.entityPickable)
        assertEquals(expected = NfcRecord.Open(entityType = EntityType.DEVICE_LOCATION), actual = store.stateFlow.value.record)

        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.UPSERT))
        assertEquals(expected = listOf(EntityType.TIME_PUNCH, EntityType.DEVICE_LOCATION), actual = store.stateFlow.value.entityTypes)
        assertEquals(expected = NfcRecord.Upsert(entityType = EntityType.DEVICE_LOCATION), actual = store.stateFlow.value.record)
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.TASK))
        assertEquals(expected = EntityType.DEVICE_LOCATION, actual = store.stateFlow.value.entityType)
    }

    /** Verifies that a user without the NFC permission cannot write tags. */
    @Test
    fun notWritableWithoutPermission() = runUnitTest {
        val account = FakeData.account.copy(permissions = FakeData.account.permissions - PermissionType.NFC)
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
        val store = store(credentials = FakeData.credentials)
        testScheduler.advanceUntilIdle()

        assertFalse(actual = store.stateFlow.value.writable)
    }

    /** Verifies that an account can be picked by a user with the NFC permission and the edit action on accounts, and not by a user without them, who still opens the user list. */
    @Test
    fun accountIsPickedOnlyWithAccountWritePermission() = runUnitTest {
        val account = Link(uuid = FakeData.adminUser.uuid, name = FakeData.adminUser.name)
        val state = store().stateFlow.first { it.loginWritable }
        assertTrue(actual = state.entityPickable)

        val store = store(credentials = FakeData.credentials)
        store.stateFlow.first { !it.loginWritable }
        assertFalse(actual = store.stateFlow.value.entityPickable)
        store.send(action = NfcScreenAction.ChangeEntity(entity = account))
        assertNull(actual = store.stateFlow.value.entity)
        assertEquals(expected = NfcRecord.Open(entityType = EntityType.ACCOUNT), actual = store.stateFlow.value.record)
    }

    /** Verifies that an entity picked for an open instruction becomes the entity it opens. */
    @Test
    fun changeEntity() = runUnitTest {
        val store = store()

        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.BUILDING))
        assertTrue(actual = store.stateFlow.value.entityPickable)
        store.send(action = NfcScreenAction.ChangeEntity(entity = building))

        assertEquals(expected = NfcRecord.Open(entityType = EntityType.BUILDING, entityUuid = building.uuid), actual = store.stateFlow.value.record)

        store.send(action = NfcScreenAction.ChangeEntity(entity = null))

        assertEquals(expected = NfcRecord.Open(entityType = EntityType.BUILDING), actual = store.stateFlow.value.record)
    }

    /** Verifies that an entity is not kept for a create instruction. */
    @Test
    fun changeEntityWhileCreating() = runUnitTest {
        val store = store()
        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.UPSERT))

        store.send(action = NfcScreenAction.ChangeEntity(entity = building))

        assertNull(actual = store.stateFlow.value.entity)
    }

    /** Verifies that changing the entity type clears the picked entity, and that an entity type that cannot be written is ignored. */
    @Test
    fun changeEntityType() = runUnitTest {
        val store = store()
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.BUILDING))
        store.send(action = NfcScreenAction.ChangeEntity(entity = building))

        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.EQUIPMENT))

        assertEquals(expected = NfcRecord.Open(entityType = EntityType.EQUIPMENT), actual = store.stateFlow.value.record)

        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.REGISTRY))

        assertEquals(expected = EntityType.EQUIPMENT, actual = store.stateFlow.value.entityType)
    }

    /** Verifies that opening a picked account logs in to it: its record carries the tag secret created for that account, masked when printed, the screen is told when the account can't log in with a tag, and clearing the account goes back to opening the user list. */
    @Test
    fun openingAnAccountLogsIn() = runUnitTest {
        val store = store()
        val account = Link(uuid = FakeData.adminUser.uuid, name = FakeData.adminUser.name)
        store.stateFlow.first { it.loginWritable }

        store.send(action = NfcScreenAction.CreateTagSecret)
        assertNull(actual = store.stateFlow.value.tagSecret)

        store.send(action = NfcScreenAction.ChangeEntity(entity = account))

        assertTrue(actual = store.stateFlow.value.login)
        assertNull(actual = store.stateFlow.value.record)
        assertTrue(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.CreateTagSecret)
        store.stateFlow.first { it.tagSecret != null }
        assertEquals(expected = NfcRecord.Login(userUuid = account.uuid, secret = TAG_SECRET), actual = store.stateFlow.value.record)
        assertFalse(actual = store.stateFlow.value.toString().contains(other = TAG_SECRET))

        store.send(action = NfcScreenAction.ClearTagSecret)
        assertNull(actual = store.stateFlow.value.record)
        assertTrue(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.ChangeEntity(entity = Link(uuid = PASSWORD_ONLY_USER_UUID.toUuid()!!, name = "Password only")))
        store.send(action = NfcScreenAction.CreateTagSecret)
        store.stateFlow.first { it.tagSecretMessage == "nfc_tag_secret_not_allowed" }
        assertNull(actual = store.stateFlow.value.tagSecret)
        store.send(action = NfcScreenAction.ClearTagSecret)
        assertNull(actual = store.stateFlow.value.tagSecretMessage)

        store.send(action = NfcScreenAction.ChangeEntity(entity = null))

        assertFalse(actual = store.stateFlow.value.login)
        assertEquals(expected = NfcRecord.Open(entityType = EntityType.ACCOUNT), actual = store.stateFlow.value.record)
    }

    /** Verifies that the screen starts on the read tab and changes to the selected tab. */
    @Test
    fun changeTab() = runUnitTest {
        val store = store()
        assertEquals(expected = NfcTab.READ, actual = store.stateFlow.value.tab)

        store.send(action = NfcScreenAction.ChangeTab(tab = NfcTab.WRITE))

        assertEquals(expected = NfcTab.WRITE, actual = store.stateFlow.value.tab)
    }

    /** Verifies that an instruction is always ready to write, and a custom link only once its content is a valid link, written with `https://` when it has no scheme. */
    @Test
    fun changeModeAndContent() = runUnitTest {
        val store = store()
        assertTrue(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.ChangeMode(mode = NfcWriteMode.CUSTOM))
        assertFalse(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.ChangeContent(content = " "))
        assertFalse(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.ChangeContent(content = "hello world"))
        assertFalse(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.ChangeContent(content = "example.com"))
        assertEquals(expected = NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = "https://example.com"), actual = store.stateFlow.value.record)
        assertTrue(actual = store.stateFlow.value.writeReady)
    }

    /** Verifies that a custom text is written without a mime type, even after one was typed. */
    @Test
    fun changeFormat() = runUnitTest {
        val store = store()
        store.send(action = NfcScreenAction.ChangeMode(mode = NfcWriteMode.CUSTOM))
        store.send(action = NfcScreenAction.ChangeType(type = "application/json"))
        store.send(action = NfcScreenAction.ChangeContent(content = "Hello"))

        store.send(action = NfcScreenAction.ChangeFormat(format = NfcRecord.Raw.Format.TEXT))

        assertEquals(expected = NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, content = "Hello"), actual = store.stateFlow.value.record)
        assertTrue(actual = store.stateFlow.value.writeReady)
    }

    /** Verifies that a custom mime record is written under its trimmed mime type, and only once that type is valid. */
    @Test
    fun changeType() = runUnitTest {
        val store = store()
        store.send(action = NfcScreenAction.ChangeMode(mode = NfcWriteMode.CUSTOM))
        store.send(action = NfcScreenAction.ChangeFormat(format = NfcRecord.Raw.Format.MIME))
        store.send(action = NfcScreenAction.ChangeContent(content = "Hello"))
        assertFalse(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.ChangeType(type = "json"))
        assertFalse(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.ChangeType(type = " application/json "))
        assertTrue(actual = store.stateFlow.value.writeReady)
        assertEquals(expected = NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = "application/json", content = "Hello"), actual = store.stateFlow.value.record)
    }

    /** Verifies that a read tag becomes the last tag read. */
    @Test
    fun changeTag() = runUnitTest {
        val store = store()
        val tag = NfcTag(id = "tag", records = emptyList(), contents = listOf(NfcContent(type = "text", value = "Hello")))

        store.send(action = NfcScreenAction.ChangeTag(tag = tag))

        assertEquals(expected = tag, actual = store.stateFlow.value.tag)
    }

    /** Verifies that changing between the open and the create instruction keeps an entity type both can act on. */
    @Test
    fun changeKindKeepsTheEntityType() = runUnitTest {
        val store = store()
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.DEVICE_LOCATION))
        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.UPSERT))
        assertEquals(expected = NfcRecord.Upsert(entityType = EntityType.DEVICE_LOCATION), actual = store.stateFlow.value.record)

        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.OPEN))

        assertEquals(expected = NfcRecord.Open(entityType = EntityType.DEVICE_LOCATION), actual = store.stateFlow.value.record)
    }

    /** Verifies that the create instruction acts on the entity type alone, clearing the picked entity and going to its first type when it can't act on the type of the open instruction. */
    @Test
    fun changeKind() = runUnitTest {
        val store = store()
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.BUILDING))
        store.send(action = NfcScreenAction.ChangeEntity(entity = building))

        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.UPSERT))

        val state = store.stateFlow.value
        assertFalse(actual = state.entityPickable)
        assertNull(actual = state.entity)
        assertEquals(expected = NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH), actual = state.record)
    }
}
