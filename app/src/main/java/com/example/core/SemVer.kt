package com.example.core

/**
 * Pure Kotlin SemVer value object and comparator (`major.minor.patch`).
 *
 * Strictly zero `android.*` imports.
 */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"
}

private val SEMVER_REGEX = Regex(
    pattern = "^[vV]?(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:[-+].*)?$",
)

/**
 * Parses a semantic version string with or without leading `"v"` and optional
 * pre-release / build metadata suffixes (e.g. `"v1.2.10"`, `"1.2.10-debug"`).
 *
 * Returns `null` if [raw] does not match a valid numeric `major.minor[.patch]` pattern.
 */
fun parseSemVer(raw: String): SemVer? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val match = SEMVER_REGEX.matchEntire(trimmed) ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    val patchRaw = match.groupValues[3]
    val patch = if (patchRaw.isEmpty()) 0 else patchRaw.toIntOrNull() ?: return null
    return SemVer(major = major, minor = minor, patch = patch)
}

/**
 * Returns `true` when [remoteTag] represents a strictly newer numeric
 * `(major, minor, patch)` version than [currentVersion].
 */
fun isRemoteVersionNewer(currentVersion: String, remoteTag: String): Boolean {
    val current = parseSemVer(currentVersion) ?: return false
    val remote = parseSemVer(remoteTag) ?: return false
    return remote > current
}
