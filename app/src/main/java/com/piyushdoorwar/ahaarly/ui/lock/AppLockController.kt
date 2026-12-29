package com.piyushdoorwar.ahaarly.ui.lock

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import com.piyushdoorwar.ahaarly.core.privacy.AppLock
import com.piyushdoorwar.ahaarly.core.privacy.LockAfter
import com.piyushdoorwar.ahaarly.ui.components.Messages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SEC-13: the app lock over this process. Android's own prompt checks the fingerprint, face or screen
 * lock; Ahaarly only learns whether it passed. Main thread only.
 */
internal class AppLockController(
    private val app: Application, private val messages: Messages, private val turnOff: () -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private val lock = AppLock(SystemClock::elapsedRealtime)
    private val _locked = MutableStateFlow<Boolean?>(null)

    /** Null until the setting is read; then whether the plain lock screen takes the app's place. */
    val locked = _locked.asStateFlow()
    val on get() = lock.on
    private var started = 0

    /** The prompt opens by itself once each time the app locks; after a cancel, the Unlock button asks. */
    private var offered = false

    fun secured(): Boolean = app.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun setting(on: Boolean, after: LockAfter) {
        lock.setting(on, after)
        dropWithoutScreenLock()
        publish()
    }

    /** Asks once by itself for [activity], when it is locked and has not asked yet. */
    fun offer(activity: Activity) {
        if (_locked.value != true || offered) return
        offered = true
        ask(activity, "Unlock Ahaarly") {}
    }

    fun ask(activity: Activity, title: String, onPassed: () -> Unit) {
        if (!lock.ask()) return
        val answer = { passed: Boolean ->
            lock.answered(passed)
            if (!passed) dropWithoutScreenLock()
            publish()
            if (passed) onPassed()
        }
        try {
            BiometricPrompt.Builder(activity).setTitle(title)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = answer(true)
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = answer(false)
                })
        } catch (_: RuntimeException) {
            answer(false)
        }
    }

    /** With no screen lock left on the phone nobody could unlock the app, so it opens and says why. */
    private fun dropWithoutScreenLock() {
        if (!lock.on || secured()) return
        lock.setting(false, LockAfter.ONE_MINUTE)
        turnOff()
        messages.show("App lock is off because this phone has no screen lock.")
    }

    private fun publish() {
        _locked.value = lock.locked
        if (lock.locked != true) offered = false
    }

    override fun onActivityStarted(activity: Activity) {
        if (started++ == 0) {
            lock.shown()
            dropWithoutScreenLock()
            publish()
        }
    }

    override fun onActivityStopped(activity: Activity) {
        started--
        if (started == 0 && !activity.isChangingConfigurations) {
            if (!lock.asking) offered = false
            lock.hidden()
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (started == 0 && activity.isFinishing) { lock.closed(); publish() }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}
