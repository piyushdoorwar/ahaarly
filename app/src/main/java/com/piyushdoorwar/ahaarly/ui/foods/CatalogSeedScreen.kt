package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeLookup
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel

@Composable
internal fun CatalogSeedScreen(
    updates: UpdateViewModel,
    onUnauthorized: (Int, String) -> Unit,
    onDone: () -> Unit,
    onLabel: (String) -> Unit,
) {
    var approvedProduct by remember { mutableStateOf<String?>(null) }
    val alreadyListed = approvedProduct
    if (alreadyListed != null) {
        AskDialog(
            onDismissRequest = onDone,
            title = { Text("Already in the catalog") },
            text = { Text(alreadyListed) },
            confirmButton = { TextButton(onClick = { approvedProduct = null }) { Text("Scan next") } },
            dismissButton = { TextButton(onClick = onDone) { Text("Done") } },
        )
    } else {
        BarcodeLookup(
            updates = updates, onDismiss = onDone,
            onMatch = { approvedProduct = it.food.label },
            onCamera = {},
            onUnauthorized = onUnauthorized,
            onSeedMiss = onLabel,
        )
    }
}
