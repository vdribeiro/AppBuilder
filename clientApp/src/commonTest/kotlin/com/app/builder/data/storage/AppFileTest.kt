package com.app.builder.data.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.hardware.Hardware
import com.app.builder.core.locale.now
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.data.storage.file.PreferencesFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AppFileTest: TestCase() {

    /** Verifies that each [AppFile] file resolves to its expected storage path, and that every file is registered once with a distinct path. */
    @Test
    fun appFilePaths() = runUnitTest {
        assertEquals(expected = "preferences", actual = AppFile.preferences.path)
        assertEquals(expected = "sync", actual = AppFile.sync.path)
        assertEquals(expected = "client_flags", actual = AppFile.clientFlags.path)
        assertEquals(expected = "client_configs", actual = AppFile.clientConfigs.path)
        assertEquals(expected = "server_flags", actual = AppFile.serverFlags.path)
        assertEquals(expected = "server_configs", actual = AppFile.serverConfigs.path)
        assertEquals(expected = "registry_preferences", actual = AppFile.registryPreferences.path)
        assertEquals(expected = "task_preferences", actual = AppFile.taskPreferences.path)
        assertEquals(expected = "time_punch_preferences", actual = AppFile.timePunchPreferences.path)
        assertEquals(expected = "device_location_preferences", actual = AppFile.deviceLocationPreferences.path)
        assertEquals(expected = "equipment_preferences", actual = AppFile.equipmentPreferences.path)
        assertEquals(expected = "material_preferences", actual = AppFile.materialPreferences.path)
        assertEquals(expected = "building_preferences", actual = AppFile.buildingPreferences.path)
        assertEquals(expected = "user_preferences", actual = AppFile.userPreferences.path)
        assertEquals(expected = "translation_preferences", actual = AppFile.translationPreferences.path)
        assertEquals(expected = "theme", actual = AppFile.theme.path)
        assertEquals(expected = "hardware_preferences", actual = AppFile.hardwarePreferences.path)
        assertEquals(expected = "navigation_order", actual = AppFile.navigationOrder.path)
        assertEquals(expected = "notification_preferences", actual = AppFile.notificationPreferences.path)
        assertEquals(expected = "game_scores", actual = AppFile.gameScores.path)
        assertEquals(expected = "game_mutes", actual = AppFile.gameMutes.path)

        assertEquals(expected = 21, actual = AppFile.all.size)
        assertEquals(expected = AppFile.all.size, actual = AppFile.all.map { it.path }.distinct().size)
        assertEquals(expected = 9, actual = AppFile.actionBarFiles.size)
    }

    /** Verifies that the latest receipt time is the latest among the earlier one and the page's items, ignoring items without one. */
    @Test
    fun syncLatestReceivedAtKeepsTheLatest() = runUnitTest {
        val earlier = now()
        val later = earlier + 1.minutes
        val items = listOf(FakeData.task.copy(receivedAt = later), FakeData.task.copy(receivedAt = null))

        assertEquals(expected = later, actual = AppFile.sync.latestReceivedAt(latest = earlier, items = items) { it.receivedAt })
        assertEquals(expected = later + 1.minutes, actual = AppFile.sync.latestReceivedAt(latest = later + 1.minutes, items = items) { it.receivedAt })
        assertNull(actual = AppFile.sync.latestReceivedAt(latest = null, items = listOf(FakeData.task)) { it.receivedAt })
    }

    /** Verifies that the sync watermark is the latest receipt time less the sync overlap, and that a sync that received nothing keeps the previous one. */
    @Test
    fun syncSaveWatermarkReachesBackByTheOverlap() = runUnitTest {
        val key = SyncFile.Key.TASKS_LAST_SYNC_UTC
        val latest = now()

        AppFile.sync.saveWatermark(key = key, latestReceivedAt = latest)
        val expected = (latest - ClientConfigs.value.syncOverlapMillis.milliseconds).toString()
        assertEquals(expected = expected, actual = AppFile.sync.watermark(key = key))

        AppFile.sync.saveWatermark(key = key, latestReceivedAt = null)
        assertEquals(expected = expected, actual = AppFile.sync.watermark(key = key))
    }

    /** Verifies that a watermark saved for one user is read back for that user alone. */
    @Test
    fun syncWatermarkOfOneUser() = runUnitTest {
        val key = SyncFile.Key.OWN_TIME_PUNCHES_LAST_SYNC_UTC

        AppFile.sync.saveWatermark(key = key, userUuid = FakeData.user.uuid, latestReceivedAt = now())

        assertNotNull(actual = AppFile.sync.watermark(key = key, userUuid = FakeData.user.uuid))
        assertNull(actual = AppFile.sync.watermark(key = key, userUuid = FakeData.adminUser.uuid))
        assertNull(actual = AppFile.sync.watermark(key = key))
    }

    /** Verifies that the list preferences are saved and read for the current user alone, the guest included. */
    @Test
    fun actionBarFileOfCurrentUser() = runUnitTest {
        suspend fun login(userUuid: String?) = AppFile.preferences.save { preferences ->
            if (userUuid == null) preferences.orEmpty() - PreferencesFile.Key.CURRENT_USER
            else preferences.orEmpty() + (PreferencesFile.Key.CURRENT_USER to userUuid)
        }

        val file = AppFile.taskPreferences

        login(userUuid = FakeData.user.uuid.toString())
        file.save { ActionBarFile.Data(search = "user") }
        assertEquals(expected = "user", actual = file.load()?.search)

        login(userUuid = FakeData.adminUser.uuid.toString())
        assertNull(actual = file.load())
        file.save { ActionBarFile.Data(search = "admin") }
        assertEquals(expected = "admin", actual = file.cache().first()?.search)

        login(userUuid = null)
        assertNull(actual = file.cachedValue)

        login(userUuid = FakeData.user.uuid.toString())
        assertEquals(expected = "user", actual = file.cachedValue?.search)
    }

    /** Verifies that saving the count keeps the other list preferences, and that saving an unchanged count writes nothing. */
    @Test
    fun actionBarFileSavesCount() = runUnitTest {
        val file = AppFile.taskPreferences
        file.save { ActionBarFile.Data(search = "query") }

        file.saveCount(count = 4)
        assertEquals(expected = ActionBarFile.Data(search = "query", count = 4), actual = file.load())

        file.save { it?.copy(search = "other") }
        file.saveCount(count = 4)
        assertEquals(expected = ActionBarFile.Data(search = "other", count = 4), actual = file.load())
    }

    /** Verifies that the hardware switched off is saved and read for the current user alone, the guest included. */
    @Test
    fun hardwarePreferencesOfCurrentUser() = runUnitTest {
        suspend fun login(userUuid: String?) = AppFile.preferences.save { preferences ->
            if (userUuid == null) preferences.orEmpty() - PreferencesFile.Key.CURRENT_USER
            else preferences.orEmpty() + (PreferencesFile.Key.CURRENT_USER to userUuid)
        }

        val file = AppFile.hardwarePreferences

        login(userUuid = FakeData.user.uuid.toString())
        file.set(hardware = Hardware.NFC, enabled = false)
        file.set(hardware = Hardware.LOCATION, enabled = false)
        assertEquals(expected = setOf(Hardware.NFC, Hardware.LOCATION), actual = file.disabled().first())

        login(userUuid = FakeData.adminUser.uuid.toString())
        assertEquals(expected = emptySet(), actual = file.disabled().first())
        file.set(hardware = Hardware.NFC, enabled = false)
        assertEquals(expected = setOf(Hardware.NFC), actual = file.disabled().first())

        login(userUuid = null)
        assertEquals(expected = emptySet(), actual = file.disabled().first())

        login(userUuid = FakeData.user.uuid.toString())
        file.set(hardware = Hardware.NFC, enabled = true)
        assertEquals(expected = setOf(Hardware.LOCATION), actual = file.disabled().first())
    }

    /** Verifies that the navigation order is saved per user, and that an empty order removes the saved one. */
    @Test
    fun navigationOrderOfCurrentUser() = runUnitTest {
        suspend fun login(userUuid: String?) = AppFile.preferences.save { preferences ->
            if (userUuid == null) preferences.orEmpty() - PreferencesFile.Key.CURRENT_USER
            else preferences.orEmpty() + (PreferencesFile.Key.CURRENT_USER to userUuid)
        }

        val file = AppFile.navigationOrder

        login(userUuid = FakeData.user.uuid.toString())
        assertTrue(actual = file.set(order = listOf("TASK", "HOME")))
        assertEquals(expected = listOf("TASK", "HOME"), actual = file.order().first())

        login(userUuid = FakeData.adminUser.uuid.toString())
        assertEquals(expected = emptyList(), actual = file.order().first())

        login(userUuid = FakeData.user.uuid.toString())
        assertTrue(actual = file.set(order = emptyList()))
        assertEquals(expected = emptyList(), actual = file.order().first())
        assertFalse(actual = file.cacheFlow.value.orEmpty().containsKey(key = FakeData.user.uuid.toString()))
    }

    /** Verifies that the notification preferences are saved per user, keeping for each entity type the preference made last. */
    @Test
    fun notificationPreferencesKeepTheLatestPerUser() = runUnitTest {
        val file = AppFile.notificationPreferences
        val earlier = now()
        val task = NotificationPreference(entityType = EntityType.TASK, shown = true, modifiedAt = earlier)
        val building = NotificationPreference(entityType = EntityType.BUILDING, shown = true, modifiedAt = earlier)

        assertTrue(actual = file.merge(userUuid = FakeData.user.uuid, preferences = listOf(task, building)))
        assertEquals(expected = setOf(task, building), actual = file.observe(userUuid = FakeData.user.uuid).first().toSet())
        assertEquals(expected = emptyList(), actual = file.observe(userUuid = FakeData.adminUser.uuid).first())

        val laterTask = task.copy(shown = false, modifiedAt = earlier + 1.minutes)
        assertTrue(actual = file.merge(userUuid = FakeData.user.uuid, preferences = listOf(laterTask)))
        assertTrue(actual = file.merge(userUuid = FakeData.user.uuid, preferences = listOf(task)))
        assertEquals(expected = setOf(laterTask, building), actual = file.observe(userUuid = FakeData.user.uuid).first().toSet())
    }

    /** Verifies that a list preferences file reads and writes the entry of whichever user its current user key supplies, without reading any other file. */
    @Test
    fun actionBarFileFollowsItsCurrentUserKey() = runUnitTest {
        val user = MutableStateFlow(value = "first")
        val currentUserKey = object: CurrentUserKey {
            override val cachedKey: String get() = user.value
            override suspend fun key(): Flow<String> = user
        }
        val file = ActionBarFile(path = "current_user_key_test", currentUserKey = currentUserKey)

        assertTrue(actual = file.save { ActionBarFile.Data(search = "first search") })
        assertEquals(expected = "first search", actual = file.cachedValue?.search)

        user.value = "second"
        assertNull(actual = file.cachedValue)
        assertNull(actual = file.cache().first())
        assertTrue(actual = file.save { ActionBarFile.Data(search = "second search") })
        assertEquals(expected = "second search", actual = file.load()?.search)

        user.value = "first"
        assertEquals(expected = "first search", actual = file.cache().first()?.search)
        file.file.reset()
    }
}
