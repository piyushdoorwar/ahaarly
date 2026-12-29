package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.util.Locale

/** ST-28: what chat photos take on this phone, and how many are older than a week. */
internal data class KeptPhotos(val count: Int, val bytes: Long, val olderThanWeek: Int)

internal const val WEEK_DAYS = 7

internal fun photoCount(count: Int) = String.format(Locale.US, "%,d", count) + if (count == 1) " photo" else " photos"

internal fun keptPhotosLine(photos: KeptPhotos): String = if (photos.count == 0) "No photos"
    else photoCount(photos.count) + ", " + if (photos.bytes < 1_000_000) "less than 1 MB" else String.format(Locale.US, "%,d MB", (photos.bytes + 500_000) / 1_000_000)

@Composable
internal fun KeptPhotosRow(vm: SettingsViewModel) {
    val deletions by vm.photoDeletions.collectAsStateWithLifecycle()
    // Worked out when Settings opens, and again after a deletion.
    val photos by produceState<KeptPhotos?>(null, deletions) { value = vm.keptPhotos() }
    var open by rememberSaveable { mutableStateOf(false) }
    // Null days means every photo.
    var asking by remember { mutableStateOf<Pair<Int?, Int>?>(null) }
    val kept = photos
    SettingsRow("Photos on this phone", onClick = { open = true }, detail = kept?.let(::keptPhotosLine) ?: "Counting…",
        enabled = kept != null && kept.count > 0)
    if (open && kept != null) ActionSheet(onDismiss = { open = false }, title = "Photos on this phone") {
        ActionSheetRow("Delete photos older than 7 days", detail = if (kept.olderThanWeek == 0) "None are older" else photoCount(kept.olderThanWeek),
            icon = AppIcons.delete, danger = true, enabled = kept.olderThanWeek > 0) { open = false; asking = WEEK_DAYS to kept.olderThanWeek }
        ActionSheetRow("Delete all photos", detail = photoCount(kept.count), icon = AppIcons.delete, danger = true, enabled = kept.count > 0) {
            open = false; asking = null to kept.count
        }
    }
    asking?.let { (days, count) ->
        AskDialog(onDismissRequest = { asking = null }, title = { Text("Delete ${photoCount(count)}?") },
            text = { Text("This can't be undone. Copies in your Drive backup go once older restore points are replaced. Your messages and logged food stay.") },
            confirmButton = { TextButton(onClick = { asking = null; vm.deletePhotos(days) }) { Text("Delete", color = LocalAhaarlyColors.current.danger) } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Cancel") } })
    }
}
