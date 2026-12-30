package com.app.builder.domain.nfc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.core.security.uuid
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.domain.EntityType
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

class TagManagerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** The tag reads fed to the manager under test. */
    private val tags = Channel<NfcTag>(capacity = Channel.BUFFERED)

    /** The notifications the manager under test showed. */
    private val notifications = mutableListOf<PushPayload>()

    /** The number of [notifications]. */
    private val shown = MutableStateFlow(value = 0)

    /** A location of this device. */
    private val location = DeviceLocationFix(
        uuid = Uuid.random(),
        provider = "gps",
        fixTime = 0L,
        deviceTime = 0L,
        latitude = 38.7223,
        longitude = -9.1393,
        altitude = null,
        accuracy = 5.0,
        bearing = null,
        speed = null
    )

    /**
     * Builds a [TagManager] that processes [tags].
     *
     * @param lastKnownLocation The last known location of this device, or `null` when there is none.
     * @return The fixture [TagManager] instance.
     */
    private suspend fun tagManager(lastKnownLocation: DeviceLocationFix? = null): TagManager = TagManager(
        appGraph = dependency.get(),
        tags = tags.receiveAsFlow(),
        lastKnownLocation = { lastKnownLocation },
        showNotification = { notifications.add(element = it).also { shown.update { count -> count + 1 } } }
    )

    /**
     * Logs in as the admin, so tag writes go through a user allowed to make them.
     *
     * @return The admin's [UseCases].
     */
    private suspend fun loggedInUseCases(): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        return useCases
    }

    /**
     * Sends a tag carrying a single [record].
     *
     * @param record The record the tag carries.
     */
    private suspend fun sendTag(record: NfcRecord) = tags.send(element = NfcTag(id = "tag", records = listOf(record)))

    /** Verifies that an open record is forwarded as a deep link to its entity. */
    @Test
    fun openRecordSendsADeepLink() = runUnitTest {
        val uuid = Uuid.random()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Open(entityType = EntityType.TASK, entityUuid = uuid))
        val deepLink = DeepLink.deepLink.filterNotNull().first()
        tagManager.stop()

        assertEquals(expected = DeepLink.Entity(entityUuid = uuid, entityType = EntityType.TASK), actual = deepLink)
    }

    /** Verifies that a login record is forwarded as a login deep link to its account, with its secret, which neither prints. */
    @Test
    fun loginRecordSendsADeepLink() = runUnitTest {
        val uuid = Uuid.random()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Login(userUuid = uuid, secret = "secret"))
        val deepLink = DeepLink.deepLink.filterNotNull().first()
        tagManager.stop()

        assertEquals(expected = DeepLink.Login(userUuid = uuid, secret = "secret"), actual = deepLink)
        assertFalse(actual = deepLink.toString().contains(other = "secret=secret"))
    }

    /** Verifies that, while registered codes are on, a login record also carries the serial number of the tag and the place it was tapped in. */
    @Test
    fun loginRecordCarriesTheTagAndThePlace() = runUnitTest {
        ClientFlags.set { it.copy(registeredCodes = true) }
        val uuid = Uuid.random()
        val tagManager = tagManager(lastKnownLocation = location)

        tagManager.start()
        sendTag(record = NfcRecord.Login(userUuid = uuid, secret = "secret"))
        val deepLink = DeepLink.deepLink.filterNotNull().first()
        tagManager.stop()

        assertEquals(expected = DeepLink.Login(userUuid = uuid, secret = "secret", identifier = "tag", latitude = location.latitude, longitude = location.longitude), actual = deepLink)
    }

    /** Verifies that, while registered codes are on, an instruction with registered tags still runs from another tag or away from its place, after a notification, and runs without one from its registered tag in its place. */
    @Test
    fun registeredCodeCheckWarns() = runUnitTest {
        ClientFlags.set { it.copy(registeredCodes = true) }
        val useCases = loggedInUseCases()
        val record = NfcRecord.Open(entityType = EntityType.TASK, entityUuid = Uuid.random())
        val registeredCode = RegisteredCode(identifier = "other", instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.TASK, entityUuid = record.entityUuid)
        val tagManager = tagManager(lastKnownLocation = location)
        tagManager.start()

        listOf(
            null to 0,
            registeredCode to 1,
            registeredCode.copy(identifier = "tag", latitude = location.latitude + 1.0, longitude = location.longitude) to 2,
            registeredCode.copy(identifier = "tag", latitude = location.latitude, longitude = location.longitude) to 2,
        ).forEach { [registered, count] ->
            registered?.let { useCases.registeredCodeUseCases.registerCode(registeredCode = it.copy(uuid = uuid())) }
            DeepLink.reset()
            sendTag(record = record)
            DeepLink.deepLink.filterNotNull().first()
            assertEquals(expected = count, actual = notifications.size)
        }
        tagManager.stop()
    }

    /** Verifies that, while registered codes are on, a time punch made with a tag that fails the check of the registered codes stores why as its warning, and one made with the registered tag stores none. */
    @Test
    fun timePunchStoresTheFailedCheck() = runUnitTest {
        ClientFlags.set { it.copy(registeredCodes = true) }
        val useCases = loggedInUseCases()
        val record = NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH)
        val registeredCode = RegisteredCode(identifier = "other", instruction = RegisteredCode.Instruction.CREATE, entityType = EntityType.TIME_PUNCH)
        val tagManager = tagManager()
        tagManager.start()

        listOf(
            registeredCode to TimePunch.Warning.UNREGISTERED,
            registeredCode.copy(uuid = uuid(), identifier = "tag", latitude = 38.7223, longitude = -9.1393) to TimePunch.Warning.LOCATION_UNKNOWN,
            registeredCode.copy(uuid = uuid(), identifier = "tag") to null,
        ).fold(initial = emptySet<Uuid>()) { known, [registered, warning] ->
            useCases.registeredCodeUseCases.registerCode(registeredCode = registered)
            sendTag(record = record)
            val timePunches = useCases.timePunchUseCases.observeTimePunches().first { it.size == known.size + 1 }
            assertEquals(expected = warning, actual = timePunches.single { it.uuid !in known }.warning)
            timePunches.map { it.uuid }.toSet()
        }
        tagManager.stop()
    }

    /** Verifies that, while registered codes are on, a time punch made with its registered tag away from the place the tag is registered in stores that as its warning. */
    @Test
    fun timePunchStoresTheOutOfPlaceCheck() = runUnitTest {
        ClientFlags.set { it.copy(registeredCodes = true) }
        val useCases = loggedInUseCases()
        val registeredCode = RegisteredCode(
            identifier = "tag",
            instruction = RegisteredCode.Instruction.CREATE,
            entityType = EntityType.TIME_PUNCH,
            latitude = location.latitude + 1.0,
            longitude = location.longitude
        )
        useCases.registeredCodeUseCases.registerCode(registeredCode = registeredCode)
        val tagManager = tagManager(lastKnownLocation = location)

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH))
        val timePunch = useCases.timePunchUseCases.observeTimePunches().first { it.isNotEmpty() }.single()
        tagManager.stop()

        assertEquals(expected = TimePunch.Warning.OUT_OF_PLACE, actual = timePunch.warning)
    }

    /** Verifies that a task upsert record creates a task with the record's UUID, assigned to the current user. */
    @Test
    fun taskUpsertRecordCreatesTheTask() = runUnitTest {
        val useCases = loggedInUseCases()
        val uuid = Uuid.random()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TASK, entityUuid = uuid))
        val task = useCases.taskUseCases.observeTask(uuid = uuid).first { it != null }
        tagManager.stop()

        assertEquals(expected = FakeData.adminUser.uuid, actual = task?.userUuid)
    }

    /** Verifies that a task upsert record without a UUID creates a task with a new one. */
    @Test
    fun taskUpsertRecordWithoutUuidCreatesANewTask() = runUnitTest {
        val useCases = loggedInUseCases()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TASK))
        val created = useCases.taskUseCases.observeTasks().first { it.isNotEmpty() }
        tagManager.stop()

        assertEquals(expected = 1, actual = created.size)
    }

    /** Verifies that a time punch upsert record creates a new NFC time punch for the current user, whatever the UUID of the record. */
    @Test
    fun timePunchUpsertRecordCreatesANewTimePunch() = runUnitTest {
        val useCases = loggedInUseCases()
        val uuid = Uuid.random()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH, entityUuid = uuid))
        val created = useCases.timePunchUseCases.observeTimePunches().first { it.isNotEmpty() }
        tagManager.stop()

        val user = useCases.authenticationUseCases.observeCurrentUser().first()
        assertEquals(expected = listOf(user?.uuid to TimePunch.Source.NFC), actual = created.map { it.userUuid to it.source })
        assertNotEquals(illegal = uuid, actual = created.single().uuid)
        assertNull(actual = created.single().deviceLocationUuid)
    }

    /** Verifies that a time punch upsert record sends a deep link to the created time punch. */
    @Test
    fun timePunchUpsertRecordSendsADeepLink() = runUnitTest {
        val useCases = loggedInUseCases()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH))
        val deepLink = DeepLink.deepLink.filterNotNull().first()
        tagManager.stop()

        val created = useCases.timePunchUseCases.observeTimePunches().first { it.isNotEmpty() }.single()
        assertEquals(expected = DeepLink.Entity(entityUuid = created.uuid, entityType = EntityType.TIME_PUNCH), actual = deepLink)
    }

    /** Verifies that a time punch upsert record stores the last known location of this device for the current user, linked to the punch. */
    @Test
    fun timePunchUpsertRecordStoresTheLastKnownLocation() = runUnitTest {
        ClientFlags.set { it.copy(deviceLocations = true) }
        val useCases = loggedInUseCases()
        val fix = DeviceLocationFix(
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
        val tagManager = tagManager(lastKnownLocation = fix)

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH))
        val recorded = useCases.deviceLocationUseCases.observeDeviceLocations().first { it.isNotEmpty() }
        val created = useCases.timePunchUseCases.observeTimePunches().first { it.isNotEmpty() }
        tagManager.stop()

        val user = useCases.authenticationUseCases.observeCurrentUser().first()
        assertEquals(expected = listOf(fix.uuid to user?.uuid), actual = recorded.map { it.uuid to it.userUuid })
        assertEquals(expected = fix.uuid, actual = created.single().deviceLocationUuid)
    }

    /** Verifies that a user upsert record creates a user with the record's UUID. */
    @Test
    fun userUpsertRecordCreatesTheUser() = runUnitTest {
        val useCases = loggedInUseCases()
        val uuid = Uuid.random()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.USER, entityUuid = uuid))
        useCases.userUseCases.observeUser(uuid = uuid).first { it != null }
        tagManager.stop()
    }

    /** Verifies that an upsert record for an entity type tags cannot write is ignored, while later tags are still processed. */
    @Test
    fun unhandledUpsertRecordIsIgnored() = runUnitTest {
        val useCases = loggedInUseCases()
        val uuid = Uuid.random()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.REGISTRY, entityUuid = Uuid.random()))
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TASK, entityUuid = uuid))
        val tasks = useCases.taskUseCases.observeTasks().first { it.isNotEmpty() }
        tagManager.stop()

        assertEquals(expected = listOf(uuid), actual = tasks.map { it.uuid })
    }

    /** Verifies that a record for any app triggers nothing, while later tags are still processed. */
    @Test
    fun rawRecordIsIgnored() = runUnitTest {
        val useCases = loggedInUseCases()
        val uuid = Uuid.random()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, content = "Hello"))
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TASK, entityUuid = uuid))
        val tasks = useCases.taskUseCases.observeTasks().first { it.isNotEmpty() }
        tagManager.stop()

        assertEquals(expected = listOf(uuid), actual = tasks.map { it.uuid })
    }

    /** Verifies that, while an update is required, tags open and create nothing, and each one notifies the user to update the app. */
    @Test
    fun requiredUpdateIgnoresTags() = runUnitTest {
        val useCases = loggedInUseCases()
        val uuid = Uuid.random()
        val tagManager = tagManager()
        RequiredUpdate.set { RequiredUpdate(link = null) }

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TASK, entityUuid = Uuid.random()))
        sendTag(record = NfcRecord.Open(entityType = EntityType.TASK, entityUuid = Uuid.random()))
        sendTag(record = NfcRecord.Login(userUuid = Uuid.random(), secret = "secret"))
        shown.first { it == 3 }
        assertNull(actual = DeepLink.deepLink.value)

        RequiredUpdate.reset()
        sendTag(record = NfcRecord.Open(entityType = EntityType.TASK, entityUuid = uuid))
        val deepLink = DeepLink.deepLink.filterNotNull().first()
        tagManager.stop()

        assertEquals(expected = DeepLink.Entity(entityUuid = uuid, entityType = EntityType.TASK), actual = deepLink)
        assertTrue(actual = useCases.taskUseCases.observeTasks().first().isEmpty())
        assertEquals(
            expected = List(size = 3) { "update_required_title" to "update_required_tag" },
            actual = notifications.map { it as PushPayload.Notification }.map { it.title to it.description }
        )
    }

    /** Verifies that starting twice keeps a single collector, so each tag is processed once. */
    @Test
    fun startingTwiceProcessesEachTagOnce() = runUnitTest {
        val tagManager = tagManager()

        tagManager.start()
        tagManager.start()
        // A single deep link is pending at a time, so each one is consumed before the next tag is sent.
        sendTag(record = NfcRecord.Open(entityType = EntityType.TASK))
        val first = DeepLink.deepLink.filterNotNull().first()
        DeepLink.consume(deepLink = first)
        sendTag(record = NfcRecord.Open(entityType = EntityType.USER))
        val second = DeepLink.deepLink.filterNotNull().first()
        tagManager.stop()

        assertEquals(expected = listOf(EntityType.TASK, EntityType.USER), actual = listOf(first, second).map { (it as DeepLink.Entity).entityType })
    }

    /** Verifies that a stopped manager leaves tags unprocessed, and processes them again once restarted. */
    @Test
    fun stopPausesProcessingUntilRestarted() = runUnitTest {
        val tagManager = tagManager()
        tagManager.start()
        tagManager.stop()

        sendTag(record = NfcRecord.Open(entityType = EntityType.TASK))
        testScheduler.runCurrent()
        assertTrue(actual = tags.tryReceive().isSuccess, message = "the tag was consumed while stopped")

        tagManager.start()
        sendTag(record = NfcRecord.Open(entityType = EntityType.USER))
        val deepLink = DeepLink.deepLink.filterNotNull().first()
        tagManager.stop()

        assertEquals(expected = DeepLink.Entity(entityUuid = null, entityType = EntityType.USER), actual = deepLink)
    }

    /** Verifies that tags read while signed out are written as the guest, who is not allowed to write, so nothing is created. */
    @Test
    fun guestUpsertRecordWritesNothing() = runUnitTest {
        val guestUseCases = dependency.get().userGraph.useCases
        val adminUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.TASK, entityUuid = Uuid.random()))
        sendTag(record = NfcRecord.Open(entityType = EntityType.TASK))
        DeepLink.deepLink.filterNotNull().first()
        tagManager.stop()

        assertEquals(expected = emptyList(), actual = guestUseCases.taskUseCases.observeTasks().firstOrNull())
        assertTrue(actual = adminUseCases.taskUseCases.observeTasks().first().isEmpty())
    }

    /** Verifies that building, equipment and material upsert records create the entity with the record's UUID. */
    @Test
    fun buildingEquipmentAndMaterialUpsertRecordsCreateTheEntities() = runUnitTest {
        ClientFlags.set { it.copy(buildings = true, equipments = true, materials = true) }
        val useCases = loggedInUseCases()
        val buildingUuid = Uuid.random()
        val equipmentUuid = Uuid.random()
        val materialUuid = Uuid.random()
        val tagManager = tagManager()

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.BUILDING, entityUuid = buildingUuid))
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.EQUIPMENT, entityUuid = equipmentUuid))
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.MATERIAL, entityUuid = materialUuid))
        useCases.buildingUseCases.observeBuilding(uuid = buildingUuid).first { it != null }
        useCases.equipmentUseCases.observeEquipment(uuid = equipmentUuid).first { it != null }
        useCases.materialUseCases.observeMaterial(uuid = materialUuid).first { it != null }
        tagManager.stop()
    }

    /** Verifies that a device location upsert record stores the last known location of this device for the current user. */
    @Test
    fun deviceLocationUpsertRecordStoresTheLastKnownLocation() = runUnitTest {
        ClientFlags.set { it.copy(deviceLocations = true) }
        val useCases = loggedInUseCases()
        val fix = DeviceLocationFix(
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
        val tagManager = tagManager(lastKnownLocation = fix)

        tagManager.start()
        sendTag(record = NfcRecord.Upsert(entityType = EntityType.DEVICE_LOCATION))
        val recorded = useCases.deviceLocationUseCases.observeDeviceLocations().first { it.isNotEmpty() }
        tagManager.stop()

        val user = useCases.authenticationUseCases.observeCurrentUser().first()
        assertEquals(expected = listOf(fix.uuid to user?.uuid), actual = recorded.map { it.uuid to it.userUuid })
    }
}
