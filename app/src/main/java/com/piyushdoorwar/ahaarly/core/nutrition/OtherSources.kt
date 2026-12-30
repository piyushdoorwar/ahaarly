package com.piyushdoorwar.ahaarly.core.nutrition

/** HC-14: the one line naming where other apps' records came from. */
object OtherSources {
    // With no app name the phone gives the package, such as "com.example.tracker".
    private val packageName = Regex("[a-z0-9_]+(\\.[A-Za-z0-9_]+){2,}")

    fun line(total: String, sources: List<String>): String {
        val apps = sources.distinct()
        val first = apps.firstOrNull { it.isNotBlank() && !packageName.matches(it) } ?: return "$total from other apps"
        return "$total from $first" + if (apps.size > 1) " +${apps.size - 1}" else ""
    }
}
