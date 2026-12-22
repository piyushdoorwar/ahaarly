package com.piyushdoorwar.ahaarly.ui.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingPermission
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingProgress
import com.piyushdoorwar.ahaarly.core.onboarding.PermissionStatus
import com.piyushdoorwar.ahaarly.ui.components.safeOpenUrl
import com.piyushdoorwar.ahaarly.ui.components.safeStartActivity
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

private const val HEALTH_CONNECT_LISTING = "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"

/**
 * The three rows of ON-06, shared by the setup's Permissions step and Settings > Permissions (ON-14). The state is
 * read from the system on every return to the screen; a row Android will not ask about again opens system settings
 * instead (ON-11).
 */
@Composable
internal fun PermissionRows(
    progress: OnboardingProgress,
    accountId: String,
    vm: OnboardingViewModel,
    /** ON-06 turns the Health Connect switches on during the setup; a Settings tap only grants (ON-14). */
    turnOnHealthFeatures: Boolean,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val colors = LocalAhaarlyColors.current
    val asking by vm.asking.collectAsStateWithLifecycle()
    val healthAvailable = vm.healthAvailable()
    var rationaleBefore by rememberSaveable { mutableStateOf(false) }
    fun rationale(permission: String) = activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, permission) } == true

    val health = rememberLauncherForActivityResult(vm.healthContract()) { vm.onHealthResult(it, turnOnHealthFeatures) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.onResult(OnboardingPermission.CAMERA, it, rationaleBefore, rationale(Manifest.permission.CAMERA))
    }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.onResult(OnboardingPermission.MICROPHONE, it, rationaleBefore, rationale(Manifest.permission.RECORD_AUDIO))
    }
    LifecycleResumeEffect(accountId) {
        vm.refreshGranted(accountId)
        onPauseOrDispose { }
    }
    LaunchedEffect(asking) {
        when (asking) {
            OnboardingPermission.HEALTH_CONNECT -> {
                vm.rememberHealthGrants()
                health.launch(vm.healthPermissions())
            }
            OnboardingPermission.CAMERA -> {
                rationaleBefore = rationale(Manifest.permission.CAMERA)
                camera.launch(Manifest.permission.CAMERA)
            }
            OnboardingPermission.MICROPHONE -> {
                rationaleBefore = rationale(Manifest.permission.RECORD_AUDIO)
                microphone.launch(Manifest.permission.RECORD_AUDIO)
            }
            null -> Unit
        }
    }
    val busy = asking != null
    progress.permissionRows(healthAvailable).forEach { row ->
        val icon = when (row.permission) {
            OnboardingPermission.HEALTH_CONNECT -> AppIcons.foodLog
            OnboardingPermission.CAMERA -> AppIcons.camera
            OnboardingPermission.MICROPHONE -> AppIcons.voice
        }
        val canAsk = !busy && !row.blocked &&
            (row.status == PermissionStatus.NOT_ASKED || row.status == PermissionStatus.DENIED)
        val ask: (() -> Unit)? = if (canAsk) ({ vm.ask(row.permission) }) else null
        InfoRow(icon, row.permission.title, row.permission.reason, row.label, ask)
        if (row.blocked) TextButton(onClick = {
            context.safeStartActivity(
                if (row.permission == OnboardingPermission.HEALTH_CONNECT) vm.healthSettingsIntent()
                else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        }) { Text("Open system settings", color = colors.accent) }
    }
    // ON-09: say so and offer the Play listing; everything else continues.
    if (!healthAvailable) {
        Text("Health Connect isn't available on this phone. Logging still works without it.",
            style = MaterialTheme.typography.bodyMedium, color = colors.muted,
            modifier = androidx.compose.ui.Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        TextButton(onClick = { context.safeOpenUrl(HEALTH_CONNECT_LISTING) }) { Text("Get Health Connect", color = colors.accent) }
    }
}
