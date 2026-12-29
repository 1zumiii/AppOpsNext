package dev.izumi.appopsnext.appops.parser

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.MiuiOps

data class EffectiveOpState(
    val mode: AppOpMode?,
    val scope: AppOpScope,
    val rawMode: String = mode?.shellValue.orEmpty(),
)

data class OpStates(
    val uidModes: Map<Int, String>,
    val packageModes: Map<Pair<Int, String>, String>,
) {
    fun effective(uid: Int, packageName: String): EffectiveOpState =
        uidModes[uid]?.let { effective(it, AppOpScope.UID) }
            ?: effective(
                packageModes[uid to packageName] ?: AppOpMode.DEFAULT.shellValue,
                AppOpScope.PACKAGE,
            )

    /**
     * The mode stored at [scope], [platformDefault] where none is stored and
     * null where the stored mode has no known name.
     */
    fun modeAt(
        uid: Int,
        packageName: String,
        scope: AppOpScope,
        platformDefault: AppOpMode? = null,
    ): AppOpMode? {
        val raw = when (scope) {
            AppOpScope.UID -> uidModes[uid]
            AppOpScope.PACKAGE -> packageModes[uid to packageName]
        }
        return if (raw == null) platformDefault ?: AppOpMode.DEFAULT else AppOpMode.fromShellValue(raw)
    }

    private fun effective(rawMode: String, scope: AppOpScope) = EffectiveOpState(
        mode = AppOpMode.fromShellValue(rawMode),
        scope = scope,
        rawMode = rawMode,
    )
}

/** Parses only top-level UID records, never watcher or access-history records. */
object OpStatesParser {
    fun parse(output: String, operationName: String, userId: Int): OpStates {
        require(userId >= 0)
        val operation = AppOpNames.shellName(operationName)
        val uidModes = mutableMapOf<Int, String>()
        val packageModes = mutableMapOf<Pair<Int, String>, String>()
        var uid: Int? = null
        var packageName: String? = null
        output.lineSequence().forEach { line ->
            val uidMatch = uidHeader.matchEntire(line)
            if (uidMatch != null) {
                uid = parseUid(uidMatch.groupValues[1])?.takeIf { it / 100000 == userId }
                packageName = null
            } else if (line.isNotBlank() && line.takeWhile { it == ' ' }.length <= 2) {
                uid = null
                packageName = null
            } else {
                val currentUid = uid ?: return@forEach
                packageHeader.matchEntire(line)?.let {
                    packageName = it.groupValues[1]
                    return@forEach
                }
                uidMode.matchEntire(line)?.let {
                    if (packageName == null && shellNameOf(it.groupValues[1]) == operation) {
                        uidModes[currentUid] = it.groupValues[2]
                    }
                    return@forEach
                }
                packageMode.matchEntire(line)?.let {
                    val pkg = packageName ?: return@forEach
                    if (shellNameOf(it.groupValues[1]) == operation) {
                        packageModes[currentUid to pkg] = it.groupValues[2]
                    }
                }
            }
        }
        return OpStates(uidModes, packageModes)
    }

    /** MIUI prints its private operations as `MIUIOP(10008)`; this app names them by number. */
    private fun shellNameOf(printedName: String): String =
        MiuiOps.fromPrinted(printedName) ?: printedName

    private fun parseUid(value: String): Int? {
        value.toIntOrNull()?.let { return it.takeIf { uid -> uid >= 0 } }
        val match = appUid.matchEntire(value) ?: return null
        val user = match.groupValues[1].toLongOrNull() ?: return null
        val app = match.groupValues[2].toLongOrNull() ?: return null
        if (app >= 90000 || user > Int.MAX_VALUE / 100000) return null
        return (user * 100000 + 10000 + app).takeIf { it <= Int.MAX_VALUE }?.toInt()
    }

    private val uidHeader = Regex("""  Uid (\S+):\s*""")
    private val appUid = Regex("""u(\d+)a(\d+)""")
    private val packageHeader = Regex("""    Package ([\w.]+):\s*""")
    private val uidMode = Regex("""      ([A-Z0-9_]+|MIUIOP\(\d+\)): mode=(\S+)\s*""")
    private val packageMode = Regex("""      ([A-Z0-9_]+|MIUIOP\(\d+\)) \(([^\s/)]+)(?:\s*/\s*switch\s+[^)]+)?\):.*""")
}
