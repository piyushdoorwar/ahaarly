package com.piyushdoorwar.ahaarly.core.look

/** DX-40: the Theme setting. [key] is what the phone and backups keep. */
enum class ThemeChoice(val key: String, val label: String) {
    DEVICE("device", "Device setting"), LIGHT("light", "Light"), DARK("dark", "Dark");

    /** Null leaves it to the phone. */
    val dark: Boolean? get() = when (this) { DEVICE -> null; LIGHT -> false; DARK -> true }

    companion object {
        /** An unknown value, such as one from a newer app's backup, follows the phone. */
        fun of(key: String?): ThemeChoice = entries.firstOrNull { it.key == key } ?: DEVICE
    }
}
