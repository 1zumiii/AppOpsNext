package dev.izumi.appopsnext.presentation.app_detail

import dev.izumi.appopsnext.appops.AppOpRuntimePermissionCatalog
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpEntry
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.apps.RequestedPermissions
import dev.izumi.appopsnext.apps.model.InstalledApp

internal object AppDetailPermissionFilter {
    data class PlatformEvidence(
        val defaultModes: Map<String, AppOpMode> = emptyMap(),
        val derivesModesForExclusiveUid: Boolean = false,
        val operationsByPermission: Map<String, List<String>> = emptyMap(),
    )

    fun matchesManagedTarget(app: InstalledApp, packageName: String, uid: Int, scope: AppOpScope): Boolean =
        app.uid == uid && (scope == AppOpScope.UID || app.packageName == packageName)

    fun rowsAreLoading(
        showRelated: Boolean?,
        requestedPermissions: RequestedPermissions?,
        relatedOperationsReady: Boolean,
        searchQuery: String,
    ): Boolean {
        if (searchQuery.isNotBlank()) return false
        return showRelated == null ||
            (showRelated && requestedPermissions != RequestedPermissions.Unavailable && !relatedOperationsReady)
    }

    /**
     * The related set that filters the rows on screen. All permissions never filters, even when
     * the related set is known or a cached display from an older build still carries one.
     */
    fun visibleRelatedOperations(
        showRelated: Boolean?,
        cachedRelatedOperations: Set<String>?,
        showingCachedRows: Boolean,
        liveRelatedOperations: Set<String>?,
    ): Set<String>? = when {
        showRelated != true -> null
        showingCachedRows -> cachedRelatedOperations
        else -> liveRelatedOperations
    }

    /** Null leaves the full list visible. An empty declaration set is a successful read. */
    fun relatedOperations(
        declarations: Set<String>?,
        snapshotEntries: List<AppOpEntry>,
        managedOperations: Iterable<String>,
        permissionToOp: (String) -> String?,
        platform: PlatformEvidence,
    ): Set<String>? {
        if (declarations == null) return null
        val related = buildSet {
            addAll(
                AppOpRuntimePermissionCatalog.operationsForDeclarations(
                    declarations,
                    permissionToOp,
                    platform.operationsByPermission,
                ),
            )
            managedOperations.mapTo(this, AppOpNames::shellName)
            add("READ_CLIPBOARD")
            add("WRITE_CLIPBOARD")
            add("RUN_ANY_IN_BACKGROUND")
            add("RUN_IN_BACKGROUND")
            for ((operation, entries) in snapshotEntries.groupBy { AppOpNames.shellName(it.name) }) {
                if (operation in this) continue
                if (entries.any { !it.details.isNullOrBlank() }) {
                    add(operation)
                    continue
                }
                val baseline = platform.defaultModes[operation]
                val derivedDenial = platform.derivesModesForExclusiveUid &&
                    baseline == AppOpMode.ALLOW &&
                    entries.all { it.scope == AppOpScope.UID && it.mode == AppOpMode.IGNORE.shellValue } &&
                    AppOpRuntimePermissionCatalog.permissionForDerivedUidMode(operation)?.let { permission ->
                        permission !in declarations && permissionToOp(permission)?.let(AppOpNames::shellName) == operation
                    } == true
                if (!derivedDenial && entries.any { it.hasModeOverride(baseline) }) {
                    add(operation)
                }
            }
        }
        // Include the controller of a related operation without inferring that
        // other operations using the same control are related.
        return buildSet {
            addAll(related)
            related.mapNotNullTo(this, AppOpRuntimePermissionCatalog::controlFor)
        }
    }

    private fun AppOpEntry.hasModeOverride(defaultMode: AppOpMode?): Boolean =
        mode != AppOpMode.DEFAULT.shellValue && mode != defaultMode?.shellValue
}
