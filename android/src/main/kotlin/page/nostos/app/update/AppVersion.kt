package page.nostos.app.update

/**
 * Semantic version with optional prerelease identifiers, e.g. `0.1.0-alpha.14`.
 *
 * Numeric prerelease identifiers compare numerically (`alpha.14 > alpha.9`),
 * and a stable version sorts above any prerelease of the same core version
 * (`0.1.0 > 0.1.0-rc.1 > 0.1.0-beta.1 > 0.1.0-alpha.14`).
 */
data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: List<String> = emptyList(),
) : Comparable<AppVersion> {
    val isPrerelease: Boolean
        get() = prerelease.isNotEmpty()

    override fun compareTo(other: AppVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (prerelease.isEmpty() && other.prerelease.isEmpty()) return 0
        if (prerelease.isEmpty()) return 1
        if (other.prerelease.isEmpty()) return -1
        val limit = minOf(prerelease.size, other.prerelease.size)
        for (index in 0 until limit) {
            val left = prerelease[index]
            val right = other.prerelease[index]
            if (left == right) continue
            val leftNum = left.toLongOrNull()
            val rightNum = right.toLongOrNull()
            return when {
                leftNum != null && rightNum != null -> leftNum.compareTo(rightNum)
                leftNum != null -> -1
                rightNum != null -> 1
                else -> left.compareTo(right)
            }
        }
        return prerelease.size.compareTo(other.prerelease.size)
    }

    override fun toString(): String =
        if (prerelease.isEmpty()) {
            "$major.$minor.$patch"
        } else {
            "$major.$minor.$patch-${prerelease.joinToString(".")}"
        }

    companion object {
        fun parse(raw: String?): AppVersion? {
            val cleaned =
                raw
                    ?.trim()
                    ?.removePrefix("v")
                    ?.removePrefix("V")
                    ?.substringBefore('+')
                    ?.takeIf { it.isNotEmpty() }
                    ?: return null
            val hyphen = cleaned.indexOf('-')
            val corePart = if (hyphen >= 0) cleaned.substring(0, hyphen) else cleaned
            val prePart = if (hyphen >= 0) cleaned.substring(hyphen + 1) else ""
            val numbers = corePart.split('.')
            if (numbers.size !in 2..3) return null
            val major = numbers[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val minor = numbers[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val patch =
                if (numbers.size == 3) {
                    numbers[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
                } else {
                    0
                }
            val preTokens =
                if (prePart.isEmpty()) {
                    emptyList()
                } else {
                    val split = prePart.split('.').map { it.trim() }
                    if (split.any { it.isEmpty() }) return null
                    split
                }
            return AppVersion(major, minor, patch, preTokens)
        }
    }
}
