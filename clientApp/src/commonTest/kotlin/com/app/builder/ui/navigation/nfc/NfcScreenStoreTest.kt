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
import com.app.builder.data.http.PASSWORD_ONLY_USER_UUID
import com.app.builder.data.http.TAG_SECRET
import com.app.builder.domain.EntityType
import com.app.builder.domain.UserCredentials
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.link.Link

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
    private suspend fun store(credentials: UserCredentials = FakeData.adminCredentials): NfcScreenStore {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = credentials)
        return store { NfcScreenStore(state = NfcScreenState(), authenticationUseCases = useCases.authenticationUseCases, accountUseCases = useCases.accountUseCases) }
    }

    /** Verifies that a user with NFC write permission can write tags, starting with an instruction to open the task list. */
    @Test
    fun writableWithPermission() = runUnitTest {
        val state = store().stateFlow.first { it.writable }

        assertEquals(expected = NfcRecord.Open(entityType = EntityType.TASK), actual = state.record)
        assertTrue(actual = state.entityPickable)
    }

    /** Verifies that a user without NFC write permission cannot write tags. */
    @Test
    fun notWritableWithoutPermission() = runUnitTest {
        val store = store(credentials = FakeData.credentials)

        assertFalse(actual = store.stateFlow.value.writable)
    }

    /** Verifies that a login instruction is offered to a user with NFC write and account write permission, and can't be chosen by a user without them. */
    @Test
    fun loginNeedsAccountWritePermission() = runUnitTest {
        val state = store().stateFlow.first { it.loginWritable }
        assertTrue(actual = NfcRecordKind.LOGIN in state.kinds)

        val store = store(credentials = FakeData.credentials)
        store.stateFlow.first { !it.loginWritable }
        assertFalse(actual = NfcRecordKind.LOGIN in store.stateFlow.value.kinds)
        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.LOGIN))
        assertEquals(expected = NfcRecordKind.OPEN, actual = store.stateFlow.value.kind)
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

    /** Verifies that a login instruction acts only on an account, needs one picked to be written, carries the tag secret created for that account, masked when printed, tells when the account can't log in with a tag, and that changing back to an open instruction goes back to the first entity type. */
    @Test
    fun loginNeedsAnAccount() = runUnitTest {
        val store = store()
        val account = Link(uuid = FakeData.adminUser.uuid, name = FakeData.adminUser.name)
        store.stateFlow.first { it.loginWritable }
        assertFalse(actual = EntityType.ACCOUNT in store.stateFlow.value.entityTypes)

        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.LOGIN))

        assertEquals(expected = listOf(EntityType.ACCOUNT), actual = store.stateFlow.value.entityTypes)
        assertEquals(expected = EntityType.ACCOUNT, actual = store.stateFlow.value.entityType)
        assertNull(actual = store.stateFlow.value.record)
        assertFalse(actual = store.stateFlow.value.writeReady)

        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.TASK))
        assertEquals(expected = EntityType.ACCOUNT, actual = store.stateFlow.value.entityType)

        store.send(action = NfcScreenAction.CreateTagSecret)
        assertNull(actual = store.stateFlow.value.tagSecret)

        store.send(action = NfcScreenAction.ChangeEntity(entity = account))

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

        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.OPEN))

        assertEquals(expected = NfcRecord.Open(entityType = EntityType.TASK), actual = store.stateFlow.value.record)
        assertNull(actual = store.stateFlow.value.entity)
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

    /** Verifies that changing back to the open instruction keeps the entity type of the create instruction. */
    @Test
    fun changeKindKeepsTheEntityType() = runUnitTest {
        val store = store()
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.BUILDING))
        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.UPSERT))

        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.OPEN))

        assertEquals(expected = NfcRecord.Open(entityType = EntityType.BUILDING), actual = store.stateFlow.value.record)
    }

    /** Verifies that the create instruction acts on the entity type alone, clearing the picked entity. */
    @Test
    fun changeKind() = runUnitTest {
        val store = store()
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.BUILDING))
        store.send(action = NfcScreenAction.ChangeEntity(entity = building))

        store.send(action = NfcScreenAction.ChangeKind(kind = NfcRecordKind.UPSERT))

        val state = store.stateFlow.value
        assertFalse(actual = state.entityPickable)
        assertNull(actual = state.entity)
        assertEquals(expected = NfcRecord.Upsert(entityType = EntityType.BUILDING), actual = state.record)
    }
}
