package dev.izumi.appopsnext.appops.model

import dev.izumi.appopsnext.appops.command.AppOpMode

enum class AppOpModeChangePhase {
    READ_ORIGINAL,
    CHECK_ORIGINAL,

    /** Another operation decides this one, so it has no mode of its own to write. */

    /** A UID mode outweighs the package mode, and the UID is shared with other apps. */
    COVERED_BY_SHARED_UID,
    APPLY_REQUESTED,
    VERIFY_REQUESTED,
    RESTORE_ORIGINAL,
    VERIFY_RESTORED,
}

sealed interface AppOpModeChangeResult {
    data class Success(
        val originalMode: AppOpMode,
        val appliedMode: AppOpMode,
        /**
         * The app does not hold the permission yet. Granting it lets Android
         * replace the restriction, so this one ends there.
         */
        val awaitingGrant: Boolean = false,
    ) : AppOpModeChangeResult

    data class Failure(
        val phase: AppOpModeChangePhase,
        val originalMode: AppOpMode?,
        val observedMode: AppOpMode?,
        val restorationStatus: AppOpsRestorationStatus,
    ) : AppOpModeChangeResult
}
