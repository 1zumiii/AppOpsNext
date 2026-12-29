package dev.izumi.appopsnext.presentation.batch

import dev.izumi.appopsnext.appops.CompanionRestriction
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.batch.model.BatchOperationTarget

/**
 * A batch with the companion of each restriction written right before it, see
 * [CompanionRestriction]. A companion the batch only resets is restricted
 * instead. One it sets to anything else keeps that mode, as the user chose it.
 */
internal data class CompanionBatchTargets(
    val targets: List<BatchOperationTarget>,
    /** The operations that restrict another one the batch did not, for the confirmation to name. */
    val restrictedAlong: List<String>,
) {
    companion object {
        suspend fun resolve(
            selected: List<BatchOperationTarget>,
            companionFor: suspend (BatchOperationTarget) -> String?,
        ): CompanionBatchTargets {
            val pending = selected.toMutableList()
            val targets = mutableListOf<BatchOperationTarget>()
            val restrictedAlong = linkedSetOf<String>()
            while (pending.isNotEmpty()) {
                val target = pending.removeAt(0)
                val companion = companionFor(target)?.let(AppOpNames::stableName)
                if (companion != null) {
                    fun BatchOperationTarget.isCompanion() = stableOperationName == companion &&
                        packageName == target.packageName && userId == target.userId
                    val listed = (targets + pending).firstOrNull { it.isCompanion() }
                    if (listed == null || listed.requestedMode == AppOpMode.DEFAULT) {
                        restrictedAlong += target.stableOperationName
                    }
                    if (listed == null || listed.requestedMode == AppOpMode.DEFAULT ||
                        CompanionRestriction.restricts(listed.requestedMode)
                    ) {
                        pending.removeAll { it.isCompanion() }
                        targets.removeAll { it.isCompanion() }
                        targets += listed?.takeIf { CompanionRestriction.restricts(it.requestedMode) }
                            ?: target.copy(stableOperationName = companion)
                    }
                }
                targets += target
            }
            return CompanionBatchTargets(targets, restrictedAlong.toList())
        }
    }
}
