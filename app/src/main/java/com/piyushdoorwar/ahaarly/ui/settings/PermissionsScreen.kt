package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow
import com.piyushdoorwar.ahaarly.ui.onboarding.OnboardingViewModel
import com.piyushdoorwar.ahaarly.ui.onboarding.PermissionRows
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons

/** 39 ON-14: Settings > Permissions, with the Drive row and Run setup again. */
@Composable
internal fun PermissionsScreen(
    vm: OnboardingViewModel, backup: BackupViewModel, accountId: String,
    onBack: () -> Unit, onBackup: () -> Unit, onRunSetupAgain: () -> Unit,
) {
    val progress by vm.progress.collectAsStateWithLifecycle()
    val drive by backup.driveStatus.collectAsStateWithLifecycle(initialValue = null)
    SettingsPage("Permissions", onBack) {
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                progress?.let { PermissionRows(it, accountId, vm, turnOnHealthFeatures = false) }
                AppNavigationRow("Google Drive backup", onBackup, if (drive?.owner == accountId) "On" else "Off",
                    icon = AppIcons.backup)
                OutlinedButton(onClick = onRunSetupAgain, shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Run setup again") }
            }
        }
    }
}
