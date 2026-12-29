package dev.izumi.appopsnext.appops

import android.Manifest
import dev.izumi.appopsnext.appops.model.AppOpNames

object AppOpRuntimePermissionCatalog {
    fun requiredPermission(operationName: String): String? =
        permissionsByOperation[AppOpNames.shellName(operationName)]

    /** Declaration evidence only. Keep the write-time runtime permission lookup separate. */
    internal fun operationsForDeclarations(
        permissions: Set<String>,
        permissionToOp: (String) -> String?,
        platformOperationsByPermission: Map<String, List<String>> = emptyMap(),
    ): Set<String> = buildSet {
        for (permission in permissions) {
            permissionToOp(permission)?.let { add(AppOpNames.shellName(it)) }
            platformOperationsByPermission[permission].orEmpty().mapTo(this, AppOpNames::shellName)
            addAll(operationsByPermission[permission].orEmpty())
            addAll(additionalOperationsByPermission[permission].orEmpty())
        }
    }

    internal fun controlFor(operation: String): String? = controllingOperations[operation]

    /**
     * The operation to read and write for a change of [operation]: its
     * controller where it has one, as Android keeps no separate mode for it.
     */
    internal fun writableOperation(operation: String): String =
        controlFor(AppOpNames.shellName(operation)) ?: operation

    /** Runtime permission whose system-derived UID mode can explain this operation. */
    internal fun permissionForDerivedUidMode(operation: String): String? =
        permissionsByOperation[operation] ?: additionalRuntimePermissionsByOperation[operation]

    private val permissionsByOperation = mapOf(
        "CAMERA" to Manifest.permission.CAMERA,
        "RECORD_AUDIO" to Manifest.permission.RECORD_AUDIO,
        "FINE_LOCATION" to Manifest.permission.ACCESS_FINE_LOCATION,
        "COARSE_LOCATION" to Manifest.permission.ACCESS_COARSE_LOCATION,
        "POST_NOTIFICATION" to Manifest.permission.POST_NOTIFICATIONS,
        "READ_CONTACTS" to Manifest.permission.READ_CONTACTS,
        "WRITE_CONTACTS" to Manifest.permission.WRITE_CONTACTS,
        "READ_CALENDAR" to Manifest.permission.READ_CALENDAR,
        "WRITE_CALENDAR" to Manifest.permission.WRITE_CALENDAR,
        "READ_CALL_LOG" to Manifest.permission.READ_CALL_LOG,
        "WRITE_CALL_LOG" to Manifest.permission.WRITE_CALL_LOG,
        "CALL_PHONE" to Manifest.permission.CALL_PHONE,
        "READ_PHONE_STATE" to Manifest.permission.READ_PHONE_STATE,
        "READ_PHONE_NUMBERS" to Manifest.permission.READ_PHONE_NUMBERS,
        "ANSWER_PHONE_CALLS" to Manifest.permission.ANSWER_PHONE_CALLS,
        "READ_SMS" to Manifest.permission.READ_SMS,
        "SEND_SMS" to Manifest.permission.SEND_SMS,
        "RECEIVE_SMS" to Manifest.permission.RECEIVE_SMS,
        "RECEIVE_MMS" to Manifest.permission.RECEIVE_MMS,
        "BODY_SENSORS" to Manifest.permission.BODY_SENSORS,
        "READ_HEART_RATE" to "android.permission.health.READ_HEART_RATE",
        "READ_SKIN_TEMPERATURE" to "android.permission.health.READ_SKIN_TEMPERATURE",
        "READ_OXYGEN_SATURATION" to "android.permission.health.READ_OXYGEN_SATURATION",
        "ACTIVITY_RECOGNITION" to Manifest.permission.ACTIVITY_RECOGNITION,
        "READ_MEDIA_AUDIO" to Manifest.permission.READ_MEDIA_AUDIO,
        "READ_MEDIA_VIDEO" to Manifest.permission.READ_MEDIA_VIDEO,
        "READ_MEDIA_IMAGES" to Manifest.permission.READ_MEDIA_IMAGES,
        "BLUETOOTH_SCAN" to Manifest.permission.BLUETOOTH_SCAN,
        "BLUETOOTH_CONNECT" to Manifest.permission.BLUETOOTH_CONNECT,
        "BLUETOOTH_ADVERTISE" to Manifest.permission.BLUETOOTH_ADVERTISE,
        "NEARBY_WIFI_DEVICES" to Manifest.permission.NEARBY_WIFI_DEVICES,
    )

    private val operationsByPermission = permissionsByOperation.entries
        .groupBy({ it.value }, { it.key })

    private val additionalOperationsByPermission = mapOf(
        Manifest.permission.READ_SMS to listOf("READ_ICC_SMS"),
        Manifest.permission.ACCESS_BACKGROUND_LOCATION to listOf("FINE_LOCATION", "COARSE_LOCATION"),
        Manifest.permission.ACCESS_WIFI_STATE to listOf("WIFI_SCAN"),
        Manifest.permission.CHANGE_WIFI_STATE to listOf("CHANGE_WIFI_STATE"),
        Manifest.permission.MANAGE_EXTERNAL_STORAGE to listOf("MANAGE_EXTERNAL_STORAGE"),
        Manifest.permission.READ_EXTERNAL_STORAGE to listOf("READ_EXTERNAL_STORAGE"),
        Manifest.permission.WRITE_EXTERNAL_STORAGE to listOf("WRITE_EXTERNAL_STORAGE"),
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED to listOf("READ_MEDIA_VISUAL_USER_SELECTED"),
        Manifest.permission.ACCESS_MEDIA_LOCATION to listOf("ACCESS_MEDIA_LOCATION"),
        Manifest.permission.FOREGROUND_SERVICE to listOf("START_FOREGROUND"),
        Manifest.permission.GET_ACCOUNTS to listOf("GET_ACCOUNTS"),
        Manifest.permission.PACKAGE_USAGE_STATS to listOf("GET_USAGE_STATS"),
        Manifest.permission.REQUEST_DELETE_PACKAGES to listOf("REQUEST_DELETE_PACKAGES"),
        Manifest.permission.REQUEST_INSTALL_PACKAGES to listOf("REQUEST_INSTALL_PACKAGES"),
        Manifest.permission.SCHEDULE_EXACT_ALARM to listOf("SCHEDULE_EXACT_ALARM"),
        Manifest.permission.SYSTEM_ALERT_WINDOW to listOf("SYSTEM_ALERT_WINDOW"),
        Manifest.permission.UWB_RANGING to listOf("UWB_RANGING"),
        Manifest.permission.VIBRATE to listOf("VIBRATE"),
        Manifest.permission.WAKE_LOCK to listOf("WAKE_LOCK"),
        Manifest.permission.WRITE_SETTINGS to listOf("WRITE_SETTINGS"),
    )

    // Display evidence only. The write-time catalog above keeps its existing coverage.
    private val additionalRuntimePermissionsByOperation = mapOf(
        "RECEIVE_WAP_PUSH" to Manifest.permission.RECEIVE_WAP_PUSH,
        "ADD_VOICEMAIL" to "com.android.voicemail.permission.ADD_VOICEMAIL",
        "USE_SIP" to Manifest.permission.USE_SIP,
        "PROCESS_OUTGOING_CALLS" to "android.permission.PROCESS_OUTGOING_CALLS",
        "READ_CELL_BROADCASTS" to "android.permission.READ_CELL_BROADCASTS",
        "READ_EXTERNAL_STORAGE" to Manifest.permission.READ_EXTERNAL_STORAGE,
        "WRITE_EXTERNAL_STORAGE" to Manifest.permission.WRITE_EXTERNAL_STORAGE,
        "GET_ACCOUNTS" to Manifest.permission.GET_ACCOUNTS,
        "ACCEPT_HANDOVER" to Manifest.permission.ACCEPT_HANDOVER,
        "ACCESS_MEDIA_LOCATION" to Manifest.permission.ACCESS_MEDIA_LOCATION,
        "UWB_RANGING" to Manifest.permission.UWB_RANGING,
        "READ_MEDIA_VISUAL_USER_SELECTED" to Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )

    private val controllingOperations = mapOf(
        "GPS" to "COARSE_LOCATION",
        "WIFI_SCAN" to "COARSE_LOCATION",
        "NEIGHBORING_CELLS" to "COARSE_LOCATION",
        "MONITOR_LOCATION" to "COARSE_LOCATION",
        "MONITOR_HIGH_POWER_LOCATION" to "COARSE_LOCATION",
        "COARSE_LOCATION_SOURCE" to "COARSE_LOCATION",
        "FINE_LOCATION_SOURCE" to "FINE_LOCATION",
        "READ_ICC_SMS" to "READ_SMS",
        "WRITE_ICC_SMS" to "WRITE_SMS",
        "RECEIVE_EMERGENCY_BROADCAST" to "RECEIVE_SMS",
        "ACTIVITY_RECOGNITION_SOURCE" to "ACTIVITY_RECOGNITION",
    )
}
