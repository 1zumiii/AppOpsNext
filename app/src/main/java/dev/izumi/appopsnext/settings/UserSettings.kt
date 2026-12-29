package dev.izumi.appopsnext.settings

import dev.izumi.appopsnext.apps.AppSortOrder

object UserSettingsDefaults {
    const val HIDE_SYSTEM_APPS = true
    const val SUPPRESS_DENY_FALLBACK_NOTICE = false
    const val SUPPRESS_PERMISSION_FLAG_NOTICE = false
    const val AUTO_APPLY_NEW_APP_TEMPLATE = false
    const val BACKGROUND_MONITOR = false
    const val MONITOR_HEADS_UP = false
    const val SUPPRESS_BATTERY_NOTICE = false
    const val SHOW_ALL_MONITOR_OPERATIONS = false
    const val SUPPRESS_ALL_OPERATIONS_WARNING = false
    const val SUPPRESS_SENSOR_BLOCK_NOTICE = false
    const val SAVE_INDIVIDUAL_HISTORY = false
    const val INSTANT_NEW_APP_RULES = true
    const val RESTORE_ON_REINSTALL = false
    const val SHOW_RELATED_APP_PERMISSIONS = true
}

/** The part of [UserSettings] the lists of operations group by. */
data class FavoriteSettings(
    val operations: Set<String>,
    val hintSeen: Boolean,
)

data class UserSettings(
    val hideSystemApps: Boolean = UserSettingsDefaults.HIDE_SYSTEM_APPS,
    val suppressDenyFallbackNotice: Boolean =
        UserSettingsDefaults.SUPPRESS_DENY_FALLBACK_NOTICE,
    val suppressPermissionFlagNotice: Boolean =
        UserSettingsDefaults.SUPPRESS_PERMISSION_FLAG_NOTICE,
    val autoApplyNewAppTemplate: Boolean =
        UserSettingsDefaults.AUTO_APPLY_NEW_APP_TEMPLATE,
    val backgroundMonitor: Boolean =
        UserSettingsDefaults.BACKGROUND_MONITOR,
    val monitorHeadsUp: Boolean =
        UserSettingsDefaults.MONITOR_HEADS_UP,
    val suppressBatteryNotice: Boolean =
        UserSettingsDefaults.SUPPRESS_BATTERY_NOTICE,
    val showAllMonitorOperations: Boolean =
        UserSettingsDefaults.SHOW_ALL_MONITOR_OPERATIONS,
    val suppressAllOperationsWarning: Boolean =
        UserSettingsDefaults.SUPPRESS_ALL_OPERATIONS_WARNING,
    val suppressSensorBlockNotice: Boolean =
        UserSettingsDefaults.SUPPRESS_SENSOR_BLOCK_NOTICE,
    /** Keeps individual history records past the system's seven days. */
    val saveIndividualHistory: Boolean =
        UserSettingsDefaults.SAVE_INDIVIDUAL_HISTORY,
    /**
     * Operations whose individual records are saved. Null until first chosen,
     * which copies the history page's selection once.
     */
    val savedHistoryOperations: Set<String>? = null,
    val appSortOrder: AppSortOrder = AppSortOrder.NAME,
    /** Mirrors what was handed to the system, which offers no way to read it back. */
    val appTheme: AppTheme = AppTheme.SYSTEM,
    /** Watches installs from a Shizuku daemon, so new-app rules apply right away. */
    val instantNewAppRules: Boolean = UserSettingsDefaults.INSTANT_NEW_APP_RULES,
    /** Gives an app installed again the settings it had, in place of the new-app template. */
    val restoreOnReinstall: Boolean = UserSettingsDefaults.RESTORE_ON_REINSTALL,
    /** Stable names of the operations the user marked as frequently used, listed first. */
    val favoriteOperations: Set<String> = emptySet(),
    /** Whether the one-time hint about marking frequently used operations was dismissed. */
    val favoriteHintSeen: Boolean = false,
    /**
     * The release the user chose to ignore. Only that version is hidden from the
     * notifications, so a later release is announced again. Not part of backups.
     */
    val ignoredUpdateVersion: String? = null,
    /** The release last shown on the notifications page. The bell badge only counts a version not seen yet. */
    val seenUpdateVersion: String? = null,
    val showRelatedAppPermissions: Boolean = UserSettingsDefaults.SHOW_RELATED_APP_PERMISSIONS,
) {
    /** Whether installs are looked for at all, which either way of handling them needs. */
    val watchesNewApps: Boolean get() = autoApplyNewAppTemplate || restoreOnReinstall
}
