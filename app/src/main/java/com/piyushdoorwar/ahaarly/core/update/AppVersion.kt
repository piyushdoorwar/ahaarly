package com.piyushdoorwar.ahaarly.core.update

/**
 * UP-02: a release version, `MAJOR.MINOR.PATCH`, compared as integers.
 * Anything else (including `0.0.0-dev` local builds) does not parse.
 */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int =
        compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val PATTERN = Regex("""^v?(\d{1,6})\.(\d{1,6})\.(\d{1,6})$""")

        fun parse(text: String?): AppVersion? {
            val m = PATTERN.matchEntire(text?.trim() ?: return null) ?: return null
            val (a, b, c) = m.destructured
            return AppVersion(a.toInt(), b.toInt(), c.toInt())
        }
    }
}
