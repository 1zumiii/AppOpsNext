package dev.izumi.appopsnext.presentation.batch

import dev.izumi.appopsnext.appops.AppOpRuntimePermissionCatalog
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.batch.model.BatchOperationTarget

/**
 * A selection the user made by hand, with every controlled operation replaced by
 * the one Android writes for it. Templates are not resolved: a rule must not
 * change an operation it does not name.
 */
internal data class ControlledBatchTargets(
    val targets: List<BatchOperationTarget>,
    /** The replaced operations, for the confirmation to name. */
    val controlledOperations: List<String>,
) {
    companion object {
        fun resolve(selected: List<BatchOperationTarget>): ControlledBatchTargets {
            val resolved = selected.map {
                it.copy(
                    stableOperationName = AppOpNames.stableName(
                        AppOpRuntimePermissionCatalog.writableOperation(it.stableOperationName),
                    ),
                )
            }
            return ControlledBatchTargets(
                // A controller may be selected along with what it controls.
                targets = resolved.distinctBy { Triple(it.userId, it.packageName, it.stableOperationName) },
                controlledOperations = selected.map(BatchOperationTarget::stableOperationName).distinct()
                    .filter { AppOpRuntimePermissionCatalog.controlFor(AppOpNames.shellName(it)) != null },
            )
        }
    }
}
