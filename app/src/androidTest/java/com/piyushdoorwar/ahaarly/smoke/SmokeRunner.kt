package com.piyushdoorwar.ahaarly.smoke

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/** PL-26: no production application startup, network uploads or background workers. */
class SmokeRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, SmokeApplication::class.java.name, context)
}
