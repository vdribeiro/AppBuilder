package com.app.builder.data.database

import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.adapter.primitive.IntColumnAdapter
import app.cash.sqldelight.db.SqlDriver
import com.app.builder.data.database.adapter.InstantColumnAdapter
import com.app.builder.data.database.adapter.UuidColumnAdapter
import database.Account
import database.AppDatabase
import database.Building
import database.BuildingEquipment
import database.BuildingMaterial
import database.BuildingUser
import database.DeviceLocation
import database.Equipment
import database.EquipmentUser
import database.FileMetadata
import database.Job
import database.Material
import database.RegisteredCode
import database.Registry
import database.Role
import database.Session
import database.Task
import database.TimePunch
import database.Translation
import database.User

/**
 * Factory that initializes the [AppDatabase] with standardized column adapters, ensuring custom types are correctly mapped to SQL structures across all target platforms.
 *
 * @param driver The platform-specific SQL driver managing the database connection.
 */
class DatabaseFactory(driver: SqlDriver) {

    /** The initialized [AppDatabase] instance configured with required type adapters. */
    val database: AppDatabase = AppDatabase(
        driver = driver,
        AccountAdapter = Account.Adapter(
            userUuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            minTagLoginTierAdapter = EnumColumnAdapter(),
            tagCreatedAtAdapter = InstantColumnAdapter,
            pinSetAtAdapter = InstantColumnAdapter,
        ),
        JobAdapter = Job.Adapter(
            uuidAdapter = UuidColumnAdapter,
            userUuidAdapter = UuidColumnAdapter,
            utcAdapter = InstantColumnAdapter,
            entityUuidAdapter = UuidColumnAdapter,
            entityTypeAdapter = EnumColumnAdapter(),
            typeAdapter = EnumColumnAdapter(),
            conflictPolicyAdapter = EnumColumnAdapter(),
            stateAdapter = EnumColumnAdapter(),
            attemptAdapter = IntColumnAdapter,
            nextAttemptAtAdapter = InstantColumnAdapter
        ),
        RegistryAdapter = Registry.Adapter(
            requestUuidAdapter = UuidColumnAdapter,
            requestUtcAdapter = InstantColumnAdapter,
            requestSentUtcAdapter = InstantColumnAdapter,
            userUuidAdapter = UuidColumnAdapter,
            deviceUuidAdapter = UuidColumnAdapter,
            entityUuidAdapter = UuidColumnAdapter,
            entityTypeAdapter = EnumColumnAdapter(),
            changeAdapter = EnumColumnAdapter()
        ),
        TranslationAdapter = Translation.Adapter(
            modifiedAtAdapter = InstantColumnAdapter
        ),
        DeviceLocationAdapter = DeviceLocation.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            userUuidAdapter = UuidColumnAdapter,
            fixTimeAdapter = InstantColumnAdapter,
            deviceTimeAdapter = InstantColumnAdapter
        ),
        RegisteredCodeAdapter = RegisteredCode.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            typeAdapter = EnumColumnAdapter(),
            instructionAdapter = EnumColumnAdapter(),
            entityTypeAdapter = EnumColumnAdapter(),
            entityUuidAdapter = UuidColumnAdapter
        ),
        SessionAdapter = Session.Adapter(
            userUuidAdapter = UuidColumnAdapter,
            expiredAtAdapter = InstantColumnAdapter,
            tagAttemptsAdapter = IntColumnAdapter,
        ),
        TaskAdapter = Task.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            stateAdapter = EnumColumnAdapter(),
            userUuidAdapter = UuidColumnAdapter
        ),
        FileMetadataAdapter = FileMetadata.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            userUuidAdapter = UuidColumnAdapter
        ),
        TimePunchAdapter = TimePunch.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            userUuidAdapter = UuidColumnAdapter,
            timeAdapter = InstantColumnAdapter,
            sourceAdapter = EnumColumnAdapter(),
            deviceLocationUuidAdapter = UuidColumnAdapter,
            warningAdapter = EnumColumnAdapter()
        ),
        EquipmentAdapter = Equipment.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            statusAdapter = EnumColumnAdapter()
        ),
        BuildingAdapter = Building.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
        ),
        BuildingEquipmentAdapter = BuildingEquipment.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            buildingUuidAdapter = UuidColumnAdapter,
            equipmentUuidAdapter = UuidColumnAdapter,
        ),
        MaterialAdapter = Material.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
        ),
        RoleAdapter = Role.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
        ),
        BuildingMaterialAdapter = BuildingMaterial.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            buildingUuidAdapter = UuidColumnAdapter,
            materialUuidAdapter = UuidColumnAdapter,
            quantityAdapter = IntColumnAdapter,
        ),
        BuildingUserAdapter = BuildingUser.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            buildingUuidAdapter = UuidColumnAdapter,
            userUuidAdapter = UuidColumnAdapter,
        ),
        EquipmentUserAdapter = EquipmentUser.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
            equipmentUuidAdapter = UuidColumnAdapter,
            userUuidAdapter = UuidColumnAdapter,
        ),
        UserAdapter = User.Adapter(
            uuidAdapter = UuidColumnAdapter,
            modifiedAtAdapter = InstantColumnAdapter,
            createdAtAdapter = InstantColumnAdapter,
            deletedAtAdapter = InstantColumnAdapter,
        )
    )

    companion object {
        /** The default file name for the local database storage. */
        const val DATABASE_FILE = "app.db"
    }
}
