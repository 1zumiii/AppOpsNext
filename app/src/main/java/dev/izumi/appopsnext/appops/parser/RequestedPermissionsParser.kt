package dev.izumi.appopsnext.appops.parser

import dev.izumi.appopsnext.appops.UserUids

/** Reads declarations from the active package in a single-package dump. */
internal object RequestedPermissionsParser {
    fun parse(output: String, packageName: String, uid: Int): Set<String>? {
        val lines = output.lineSequence()
            .dropWhile { it != "Packages:" }
            .drop(1)
            .takeWhile { it.isBlank() || it.first().isWhitespace() }
            .dropWhile { !it.startsWith("  Package [$packageName] (") }
            .drop(1)
            .takeWhile { !it.startsWith("  Package [") }
            .toList()
        val appId = lines.firstNotNullOfOrNull { line ->
            appIdRow.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull()
        }
        if (appId != UserUids.appIdOf(uid)) return null
        val userPrefix = "    User ${UserUids.userIdOf(uid)}: "
        val userState = lines.singleOrNull { it.startsWith(userPrefix) } ?: return null
        if (!installed.containsMatchIn(userState)) return null

        val header = lines.indexOf("    requested permissions:")
        if (header < 0) return null
        val permissions = lines.asSequence()
            .drop(header + 1)
            .takeWhile { it.startsWith("      ") }
            .map(String::trim)
            .toList()
        if (permissions.any { !permissionNamePattern.matches(it) }) return null
        return permissions.toSet()
    }

    private val appIdRow = Regex("""    (?:appId|userId)=(\d+)""")
    private val installed = Regex("""\binstalled=true\b""")
    private val permissionNamePattern = Regex("""[A-Za-z0-9_.$]+""")
}
