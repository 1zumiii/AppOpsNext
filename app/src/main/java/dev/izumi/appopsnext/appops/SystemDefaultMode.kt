package dev.izumi.appopsnext.appops

import dev.izumi.appopsnext.appops.command.AppOpMode

/**
 * "System default" means that no mode is stored, so the operation acts on the
 * mode the platform gives it. [AppOpMode.DEFAULT] stands for that here.
 *
 * It is not what `cmd appops set <package> <op> default` does: that stores
 * `MODE_DEFAULT` as a mode of its own, which an operation allowed by default
 * then takes for a denial. Android drops a record only when the platform's own
 * mode is written.
 */
internal object SystemDefaultMode {
    /** Whether two modes act the same, where [AppOpMode.DEFAULT] is an absent record. */
    fun equivalent(first: AppOpMode, second: AppOpMode?, platformDefault: AppOpMode?): Boolean =
        first == second ||
            (first == AppOpMode.DEFAULT && second != null && second == platformDefault) ||
            (second == AppOpMode.DEFAULT && first == platformDefault)

    /**
     * Whether a setting this app remembers still holds. In [current] an absent
     * record is already resolved to [platformDefault], so [AppOpMode.DEFAULT]
     * there is a stored `MODE_DEFAULT` and does not pass for the platform's mode.
     */
    fun stillHolds(remembered: AppOpMode, current: AppOpMode?, platformDefault: AppOpMode?): Boolean =
        current == remembered ||
            (remembered == AppOpMode.DEFAULT && current != null && current == platformDefault)
}

/** The mode read at one scope, and whether Android keeps a record for it. */
data class StoredAppOpMode(val mode: AppOpMode, val isStored: Boolean) {
    /** The mode this scope acts with: an absent record acts as [platformDefault]. */
    fun resolved(platformDefault: AppOpMode?): AppOpMode =
        if (isStored) mode else platformDefault ?: mode

    companion object {
        val Absent = StoredAppOpMode(AppOpMode.DEFAULT, isStored = false)
    }
}
