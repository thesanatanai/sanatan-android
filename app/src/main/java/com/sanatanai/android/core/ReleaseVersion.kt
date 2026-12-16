package com.sanatanai.android.core

/**
 * Version numbers such as `1.0.57`, read from the app's own version name or from a release tag
 * such as `android-apk-v1.0.57`. Anything else (`v2-beta`, `nightly`, a tag for another project)
 * is not a version and is ignored, so only properly numbered releases can ever be offered.
 */
object ReleaseVersion {
    private val pattern = Regex("""^(?:android-apk-)?[vV]?(\d+(?:\.\d+){1,3})$""")

    /** `"android-apk-v1.0.2"` becomes `[1, 0, 2]`. Null when [text] is not a version. */
    fun parse(text: String): List<Int>? {
        val numbers = pattern.matchEntire(text.trim())?.groupValues?.get(1) ?: return null
        return numbers.split('.').map { it.toIntOrNull() ?: return null }
    }

    /** `"android-apk-v1.0.2"` becomes `"1.0.2"`. Null when [text] is not a version. */
    fun normalize(text: String): String? = parse(text)?.joinToString(".")

    /** Negative when [a] is older than [b], zero when equal, positive when newer. Missing parts count as 0. */
    fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    /** True only when both are real versions and [candidate] is higher than [current]. */
    fun isNewer(candidate: String, current: String): Boolean {
        val next = parse(candidate) ?: return false
        val now = parse(current) ?: return false
        return compare(next, now) > 0
    }
}
