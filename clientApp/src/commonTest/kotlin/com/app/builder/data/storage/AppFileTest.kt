package com.app.builder.data.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.first
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.hardware.Hardware
import com.app.builder.core.locale.now
import com.app.builder.domain.EntityType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AppFileTest: TestCase() {

    /** Verifies that each [AppFile] variant resolves to its expected storage path. */
    @Test
    fun appFilePaths() = runUnitTest {
        assertEquals(expected = "preferences", actual = AppFile.Preferences.path)
        assertEquals(expected = "sync", actual = AppFile.Sync.path)
        assertEquals(expected = "client_flags", actual = AppFile.ClientFeatureFlags.path)
        assertEquals(expected = "client_configs", actual = AppFile.ClientRemoteConfigs.path)
        assertEquals(expected = "server_flags", actual = AppFile.ServerFeatureFlags.path)
        assertEquals(expected = "server_configs", actual = AppFile.ServerRemoteConfigs.path)
        assertEquals(expected = "registry_preferences", actual = AppFile.RegistryPreferences.path)
        assertEquals(expected = "task_preferences", actual = AppFile.TaskPreferences.path)
        assertEquals(expected = "time_punch_preferences", actual = AppFile.TimePunchPreferences.path)
        assertEquals(expected = "device_location_preferences", actual = AppFile.DeviceLocationPreferences.path)
        assertEquals(expected = "equipment_preferences", actual = AppFile.EquipmentPreferences.path)
        assertEquals(expected = "material_preferences", actual = AppFile.MaterialPreferences.path)
        assertEquals(expected = "building_preferences", actual = AppFile.BuildingPreferences.path)
        assertEquals(expected = "user_preferences", actual = AppFile.UserPreferences.path)
        assertEquals(expected = "translation_preferences", actual = AppFile.TranslationPreferences.path)
        assertEquals(expected = "theme", actual = AppFile.Theme.path)
        assertEquals(expected = "hardware_preferences", actual = AppFile.HardwarePreferences.path)
        assertEquals(expected = "notification_preferences", actual = AppFile.NotificationPreferences.path)
        assertEquals(expected = "game_scores", actual = AppFile.GameScores.path)
        assertEquals(expected = "game_mutes", actual = AppFile.GameMutes.path)

        assertEquals(expected = 20, actual = AppFile.all.size)
    }

    /** Verifies that the latest receipt time is the latest among the earlier one and the page's items, ignoring items without one. */
    @Test
    fun syncLatestReceivedAtKeepsTheLatest() = runUnitTest {
        val earlier = now()
        val later = earlier + 1.minutes
        val items = listOf(FakeData.task.copy(receivedAt = later), FakeData.task.copy(receivedAt = null))

        assertEquals(expected = later, actual = AppFile.Sync.latestReceivedAt(latest = earlier, items = items) { it.receivedAt })
        assertEquals(expected = later + 1.minutes, actual = AppFile.Sync.latestReceivedAt(latest = later + 1.minutes, items = items) { it.receivedAt })
        assertNull(actual = AppFile.Sync.latestReceivedAt(latest = null, items = listOf(FakeData.task)) { it.receivedAt })
    }

    /** Verifies that the sync watermark is the latest receipt time less the sync overlap, and that a sync that received nothing keeps the previous one. */
    @Test
    fun syncSaveWatermarkReachesBackByTheOverlap() = runUnitTest {
        val key = AppFile.Sync.Key.TASKS_LAST_SYNC_UTC
        val latest = now()

        AppFile.Sync.saveWatermark(key = key, latestReceivedAt = latest)
        val expected = (latest - ClientConfigs.value.syncOverlapMillis.milliseconds).toString()
        assertEquals(expected = expected, actual = AppFile.Sync.watermark(key = key))

        AppFile.Sync.saveWatermark(key = key, latestReceivedAt = null)
        assertEquals(expected = expected, actual = AppFile.Sync.watermark(key = key))
    }

    /** Verifies that a watermark saved for one user is read back for that user alone. */
    @Test
    fun syncWatermarkOfOneUser() = runUnitTest {
        val key = AppFile.Sync.Key.OWN_TIME_PUNCHES_LAST_SYNC_UTC

        AppFile.Sync.saveWatermark(key = key, userUuid = FakeData.user.uuid, latestReceivedAt = now())

        assertNotNull(actual = AppFile.Sync.watermark(key = key, userUuid = FakeData.user.uuid))
        assertNull(actual = AppFile.Sync.watermark(key = key, userUuid = FakeData.adminUser.uuid))
        assertNull(actual = AppFile.Sync.watermark(key = key))
    }

    /** Verifies that the list preferences are saved and read for the current user alone, the guest included. */
    @Test
    fun actionBarFileOfCurrentUser() = runUnitTest {
        suspend fun login(userUuid: String?) = AppFile.Preferences.save { preferences ->
            if (userUuid == null) preferences.orEmpty() - AppFile.Preferences.Key.CURRENT_USER
            else preferences.orEmpty() + (AppFile.Preferences.Key.CURRENT_USER to userUuid)
        }

        val file = AppFile.TaskPreferences

        login(userUuid = FakeData.user.uuid.toString())
        file.save { AppFile.ActionBarData(search = "user") }
        assertEquals(expected = "user", actual = file.load()?.search)

        login(userUuid = FakeData.adminUser.uuid.toString())
        assertNull(actual = file.load())
        file.save { AppFile.ActionBarData(search = "admin") }
        assertEquals(expected = "admin", actual = file.cache().first()?.search)

        login(userUuid = null)
        assertNull(actual = file.cachedValue)

        login(userUuid = FakeData.user.uuid.toString())
        assertEquals(expected = "user", actual = file.cachedValue?.search)
    }

    /** Verifies that saving the count keeps the other list preferences, and that saving an unchanged count writes nothing. */
    @Test
    fun actionBarFileSavesCount() = runUnitTest {
        val file = AppFile.TaskPreferences
        file.save { AppFile.ActionBarData(search = "query") }

        file.saveCount(count = 4)
        assertEquals(expected = AppFile.ActionBarData(search = "query", count = 4), actual = file.load())

        file.save { it?.copy(search = "other") }
        file.saveCount(count = 4)
        assertEquals(expected = AppFile.ActionBarData(search = "other", count = 4), actual = file.load())
    }

    /** Verifies that the hardware switched off is saved and read for the current user alone, the guest included. */
    @Test
    fun hardwarePreferencesOfCurrentUser() = runUnitTest {
        suspend fun login(userUuid: String?) = AppFile.Preferences.save { preferences ->
            if (userUuid == null) preferences.orEmpty() - AppFile.Preferences.Key.CURRENT_USER
            else preferences.orEmpty() + (AppFile.Preferences.Key.CURRENT_USER to userUuid)
        }

        val file = AppFile.HardwarePreferences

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

    /** Verifies that the hidden notification entity types are saved and read for the current user alone, the guest included, and checked for any user. */
    @Test
    fun notificationPreferencesOfCurrentUser() = runUnitTest {
        suspend fun login(userUuid: String?) = AppFile.Preferences.save { preferences ->
            if (userUuid == null) preferences.orEmpty() - AppFile.Preferences.Key.CURRENT_USER
            else preferences.orEmpty() + (AppFile.Preferences.Key.CURRENT_USER to userUuid)
        }

        val file = AppFile.NotificationPreferences

        login(userUuid = FakeData.user.uuid.toString())
        file.set(entityType = EntityType.TASK, shown = false)
        file.set(entityType = EntityType.BUILDING, shown = false)
        assertEquals(expected = setOf(EntityType.TASK, EntityType.BUILDING), actual = file.hidden().first())

        login(userUuid = FakeData.adminUser.uuid.toString())
        assertEquals(expected = emptySet(), actual = file.hidden().first())
        assertTrue(actual = file.hides(userUuid = FakeData.user.uuid, entityType = EntityType.TASK))
        assertFalse(actual = file.hides(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK))

        login(userUuid = null)
        assertEquals(expected = emptySet(), actual = file.hidden().first())

        login(userUuid = FakeData.user.uuid.toString())
        file.set(entityType = EntityType.TASK, shown = true)
        assertEquals(expected = setOf(EntityType.BUILDING), actual = file.hidden().first())
        assertFalse(actual = file.hides(userUuid = FakeData.user.uuid, entityType = EntityType.TASK))
    }
}
