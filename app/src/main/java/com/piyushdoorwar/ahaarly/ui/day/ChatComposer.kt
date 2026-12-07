package com.piyushdoorwar.ahaarly.ui.day

import android.content.ActivityNotFoundException
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ChatComposer(
    draft: ChatDraft, enabled: Boolean, vm: DraftActions, draftId: String, modifier: Modifier = Modifier,
    onBarcode: (() -> Unit)? = null, requestLabelPhoto: Boolean = false, onLabelPhotoRequested: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    val dictation = remember(draftId) { DictationStatus() }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    var attachmentDraft by rememberSaveable { mutableStateOf(draftId) }
    val colors = LocalAhaarlyColors.current
    val slots = PhotoPolicy.MAX_ATTACHMENTS - draft.photos.size
    val hasContent = draft.text.isNotBlank() || draft.photos.isNotEmpty()
    val canSend = enabled && !dictation.listening && hasContent
    val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.attach(attachmentDraft, listOf(uri))
    }
    val multiple = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(PhotoPolicy.MAX_ATTACHMENTS)) { uris ->
        vm.attach(attachmentDraft, uris)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        cameraUri?.toUri()?.let { uri ->
            if (taken) vm.attach(attachmentDraft, listOf(uri), camera = true)
            else vm.deleteCameraTarget(uri)
        }
        cameraUri = null
    }

    fun takePhoto() {
        attachmentDraft = draftId
        val uri = vm.prepareCamera() ?: return
        cameraUri = uri.toString()
        try {
            camera.launch(uri)
        } catch (_: ActivityNotFoundException) {
            vm.deleteCameraTarget(uri)
            cameraUri = null
            vm.showError("No camera app is available.")
        }
    }

    LaunchedEffect(requestLabelPhoto) {
        if (requestLabelPhoto) {
            onLabelPhotoRequested?.invoke()
            if (enabled && slots > 0) takePhoto()
            else vm.showError("Remove a photo before adding another.")
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surface,
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, if (focused) colors.accent else colors.borderStrong),
    ) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            if (draft.photos.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    draft.photos.forEachIndexed { index, file ->
                        Box(
                            Modifier.weight(1f, fill = false).widthIn(max = 76.dp),
                            contentAlignment = Alignment.TopEnd,
                        ) {
                            PhotoThumbnail(file, Modifier.size(68.dp)) { viewing = index }
                            IconButton(
                                enabled = enabled, onClick = { vm.removePhoto(file) }, modifier = Modifier.size(48.dp),
                            ) {
                                Surface(
                                    shape = CircleShape, color = colors.surface, contentColor = colors.ink,
                                    border = BorderStroke(1.dp, colors.border), modifier = Modifier.size(24.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painterResource(R.drawable.ic_close), "Remove photo ${index + 1}",
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            DictationStatusLine(dictation, Modifier.fillMaxWidth().padding(horizontal = 12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box {
                    FilledIconButton(
                        onClick = { menu = true },
                        enabled = enabled && (slots > 0 || onBarcode != null),
                        modifier = Modifier.size(48.dp).semantics { contentDescription = if (onBarcode == null) "Attach photo" else "Add attachment" },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = colors.surfaceRaised,
                            contentColor = colors.ink,
                            disabledContainerColor = colors.surfaceRaised,
                            disabledContentColor = colors.muted,
                        ),
                    ) {
                        Icon(painterResource(R.drawable.ic_attach), null, Modifier.size(22.dp))
                    }
                    DropdownMenu(
                        expanded = menu,
                        onDismissRequest = { menu = false },
                        shape = MaterialTheme.shapes.large,
                        containerColor = colors.surface,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        border = BorderStroke(1.dp, colors.border),
                    ) {
                        DropdownMenuItem(
                            text = { Text("Take photo") },
                            enabled = slots > 0,
                            leadingIcon = { Icon(painterResource(R.drawable.ic_camera), null, tint = colors.accent) },
                            onClick = {
                                menu = false
                                takePhoto()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Choose photos") },
                            enabled = slots > 0,
                            leadingIcon = { Icon(painterResource(R.drawable.ic_photos), null, tint = colors.accent) },
                            onClick = {
                                menu = false
                                attachmentDraft = draftId
                                if (slots == 1) {
                                    single.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                } else if (slots > 1) {
                                    multiple.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly, maxItems = slots))
                                }
                            },
                        )
                        if (onBarcode != null) DropdownMenuItem(
                            text = { Text("Scan barcode") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_barcode), null, tint = colors.accent) },
                            onClick = { menu = false; onBarcode() },
                        )
                    }
                }
                BasicTextField(
                    value = draft.text,
                    onValueChange = vm::type,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    minLines = 1,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    decorationBox = { edit ->
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 12.dp)) {
                            if (draft.text.isEmpty()) {
                                Text("Message Ahaarly", color = colors.muted, style = MaterialTheme.typography.bodyLarge)
                            }
                            edit()
                        }
                    },
                )
                key(draftId) {
                    DictationControls(
                        enabled, dictation, onTranscript = { vm.appendDictation(draftId, it) },
                        modifier = Modifier.size(48.dp),
                    )
                }
                if (hasContent) FilledIconButton(
                    onClick = { vm.send() },
                    enabled = canSend,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Send" }.then(
                        if (canSend) Modifier else Modifier.border(1.dp, colors.borderStrong, CircleShape),
                    ),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        disabledContainerColor = colors.surfaceRaised,
                        disabledContentColor = colors.muted,
                    ),
                ) {
                    Icon(painterResource(R.drawable.ic_send), null, Modifier.size(24.dp))
                }
            }
        }
    }
    viewing?.let { PhotoViewer(draft.photos, it) { viewing = null } }
}

@Composable
fun PhotoThumbnail(file: File, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val colors = LocalAhaarlyColors.current
    val image by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
        }
    }
    val open = onClick?.let { Modifier.clickable(role = Role.Image, onClickLabel = "Open photo", onClick = it) } ?: Modifier
    Surface(modifier = modifier.clip(MaterialTheme.shapes.small).then(open), color = colors.surfaceSubtle,
        shape = MaterialTheme.shapes.small) {
        image?.let {
            Image(
                bitmap = it, contentDescription = "Attached food photo",
                modifier = Modifier.clip(MaterialTheme.shapes.small),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
