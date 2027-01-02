package com.app.builder.ui.navigation.configs

/**
 * The topics flags and configs are grouped by on the config screen, in display order.
 *
 * @property translationKey The translation key of the topic's name.
 */
enum class ConfigGroup(val translationKey: String) {
    /** Networking, background jobs and syncing. */
    NETWORK(translationKey = "config_group_network"),
    /** Push notifications and broadcasts. */
    PUSH(translationKey = "config_group_push"),
    /** Device hardware such as the camera, NFC and location. */
    HARDWARE(translationKey = "config_group_hardware"),
    /** Screens and how they are laid out. */
    SCREENS(translationKey = "config_group_screens"),
    /** The domain data, such as tasks and buildings. */
    DATA(translationKey = "config_group_data"),
    /** The links between domain data, such as the equipment of a building. */
    LINKS(translationKey = "config_group_links"),
    /** The device clock. */
    CLOCK(translationKey = "config_group_clock"),
    /** Reports. */
    REPORTS(translationKey = "config_group_reports"),
    /** Server services other than the data, such as authentication and files. */
    SERVICES(translationKey = "config_group_services"),
    /** Sessions and their tokens. */
    SESSIONS(translationKey = "config_group_sessions"),
    /** Passwords and failed logins. */
    PASSWORDS(translationKey = "config_group_passwords"),
    /** Request rate limits. */
    RATE_LIMITS(translationKey = "config_group_rate_limits"),
    /** Request sizes and pages. */
    REQUESTS(translationKey = "config_group_requests"),
    /** Purging deleted data. */
    CLEANUP(translationKey = "config_group_cleanup"),
    /** The oldest app version accepted and where the app is updated from. */
    UPDATES(translationKey = "config_group_updates"),
    /** Every entry without a topic of its own. */
    OTHER(translationKey = "config_group_other");

    companion object {
        /**
         * Gets the topic of an entry.
         *
         * @param configType The config type the entry belongs to.
         * @param name The name of the entry.
         * @return The topic of the entry, or [OTHER] when it has none.
         */
        fun of(configType: ConfigType, name: String): ConfigGroup = when (configType) {
            ConfigType.CLIENT_FLAG -> clientFlags[name]
            ConfigType.CLIENT_CONFIG -> clientConfigs[name]
            ConfigType.SERVER_FLAG -> serverFlags[name]
            ConfigType.SERVER_CONFIG -> serverConfigs[name]
        } ?: OTHER

        /** The topics of the client flags, by name. */
        private val clientFlags: Map<String, ConfigGroup> = groups(
            NETWORK to listOf("http", "scheduler", "pushSync", "syncOnShow"),
            PUSH to listOf("broadcastStream", "broadcastFirebase", "pushSocket", "pushFirebase", "notifications"),
            HARDWARE to listOf("audio", "camera", "nfc", "locationCapture"),
            SCREENS to listOf("home", "dashboard", "login", "userProfile", "help", "jobs", "easterEggs", "design", "translations", "deviceFiles", "console", "scrollBar"),
            DATA to listOf("registries", "tasks", "files", "timePunches", "deviceLocations", "registeredCodes", "equipments", "buildings", "materials"),
            LINKS to listOf("buildingEquipments", "buildingMaterials", "buildingUsers", "equipmentUsers"),
            REPORTS to listOf("timePunchReports", "registryReports"),
        )

        /** The topics of the client configs, by name. */
        private val clientConfigs: Map<String, ConfigGroup> = groups(
            SCREENS to listOf("splitScreenMinimumWidth", "splitPaneRatio", "inputDebounceMillis"),
            NETWORK to listOf("httpConnectTimeoutMillis", "httpSocketTimeoutMillis", "httpRequestTimeoutMillis", "httpContentTimeoutMillis", "schedulerMaxAttempts", "schedulerRetryDelay", "schedulerMaxRetryDelay", "schedulerRetryJitter", "schedulerSyncTolerance", "syncOverlapMillis", "batchSize"),
            CLOCK to listOf("clockDriftTolerance", "clockProbeInterval"),
            PUSH to listOf("maxHandledPayloads", "broadcastRetryDelay", "broadcastMaxRetryDelay", "pushPingInterval", "pushRetryDelay", "pushMaxRetryDelay", "pushRetryJitter"),
            HARDWARE to listOf("locationDisplacementMeters", "locationIntervalMillis", "locationQueryTimeoutMillis"),
            REPORTS to listOf("workingHoursMaxShiftHours"),
        )

        /** The topics of the server flags, by name. */
        private val serverFlags: Map<String, ConfigGroup> = groups(
            SERVICES to listOf("translations", "probe", "authentication", "files"),
            PUSH to listOf("broadcastStream", "broadcastFirebase", "pushSocket", "pushFirebase"),
            DATA to listOf("users", "accounts", "deviceLocations", "registeredCodes", "tasks", "timePunches", "equipments", "buildings", "materials"),
            LINKS to listOf("buildingEquipments", "buildingMaterials", "buildingUsers", "equipmentUsers"),
        )

        /** The topics of the server configs, by name. */
        private val serverConfigs: Map<String, ConfigGroup> = groups(
            SESSIONS to listOf("timestampFutureTolerance", "accessTokenValidity", "refreshTokenValidity", "refreshTokenGracePeriod", "deletedAccountSessionValidity", "ticketTtl"),
            PASSWORDS to listOf("maxPasswordAttempts", "minPasswordLength", "temporaryPasswordValidity", "maxLoginAttempts", "loginLockDuration", "maxPinAttempts"),
            RATE_LIMITS to listOf("rateLimiterLimit", "rateLimiterRefillPeriod", "rateLimiterProbeLimit", "rateLimiterProbeRefillPeriod", "rateLimiterBroadcastLimit", "rateLimiterBroadcastRefillPeriod"),
            PUSH to listOf("broadcastPingInterval", "broadcastMaxConnections", "broadcastMaxAttempts", "broadcastRetryDelay", "pushPingInterval", "pushTimeout", "pushMaxConnections", "pushMaxUserConnections", "pushMaxAttempts", "pushRetryDelay", "presenceHeartbeatInterval", "presenceTtl"),
            REQUESTS to listOf("pageSize", "maxPageSize", "maxBodySize", "maxFileSize"),
            CLEANUP to listOf("tombstoneRetention", "tombstonePurgeInterval"),
            HARDWARE to listOf("registeredCodeRadius"),
            UPDATES to listOf("minClientVersion", "updateLinkAndroid", "updateLinkIos", "updateLinkMac", "updateLinkWindows", "updateLinkLinux"),
        )

        /**
         * Maps every name to its topic.
         *
         * @param topics Each topic with the names of its entries.
         * @return The topic of each name.
         */
        private fun groups(vararg topics: Pair<ConfigGroup, List<String>>): Map<String, ConfigGroup> =
            topics.flatMap { [group, names] -> names.map { it to group } }.toMap()
    }
}
