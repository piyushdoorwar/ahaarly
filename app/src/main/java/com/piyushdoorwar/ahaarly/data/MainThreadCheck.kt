package com.piyushdoorwar.ahaarly.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import android.util.Log
import java.util.concurrent.ConcurrentHashMap

/**
 * QR-11: in a debug build, names the place in our code that read a file or used the network on the main
 * thread. It logs a class, method and line only, and a release build never turns it on.
 */
internal object MainThreadCheck {
    private const val OURS = "com.piyushdoorwar.ahaarly."
    private val places = ConcurrentHashMap.newKeySet<String>()
    val found: Set<String> get() = places.toSet()

    fun start(context: Context) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork()
            .penaltyListener({ it.run() }) { violation ->
                place(violation.stackTrace)?.let { if (places.add("${violation.javaClass.simpleName} $it")) Log.w("MainThreadCheck", it) }
            }.build())
    }

    /** Asking Android for the app's own folder checks that it exists; that one lookup is not our file work. */
    private const val FOLDER_LOOKUP = "ensurePrivateDirExists"

    /** The innermost of our own frames, or null when Android or a library did it by itself. */
    fun place(stack: Array<StackTraceElement>): String? =
        if (stack.any { it.methodName == FOLDER_LOOKUP }) null else stack.firstOrNull { it.className.startsWith(OURS) && !it.className.startsWith(javaClass.name) }
            ?.let { "${it.className.removePrefix(OURS)}.${it.methodName}:${it.lineNumber}" }
}
