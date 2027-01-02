package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.text.TextLimit
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.ui.components.CameraCaptureSheet
import com.piyushdoorwar.ahaarly.ui.components.CaptureSheet
import com.piyushdoorwar.ahaarly.ui.components.PhotoSelectionSheet
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.StateIcon
import androidx.compose.ui.graphics.Color
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.io.File
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow

private enum class AttachmentSheet { Actions, Camera, Photos }

internal enum class ComposerControl(val drawable: Int, val label: String) {
    MIC(AppIcons.voice, "Dictate"),
    SEND(AppIcons.send, "Send"),
    STOP(AppIcons.stop, "Stop reply"),
}

internal fun composerControl(hasContent: Boolean, canStopReply: Boolean): ComposerControl = when {
    canStopReply -> ComposerControl.STOP
    hasContent -> ComposerControl.SEND
    else -> ComposerControl.MIC
}

/** LK-98: typing stays possible while a reply streams, once my message is committed (so the
 * draft has been consumed); other busy work keeps the field locked. */
internal fun composerTextEditable(busy: Boolean, replyRunning: Boolean, sendPending: Boolean): Boolean =
    !busy || (replyRunning && !sendPending)

/** LK-27: the Send gate supplies an actionable explanation only for a visible Send control.
 * An empty draft is normal; its internal eligibility reason must not appear as helper text. */
internal fun composerSendReason(enabled: Boolean, listening: Boolean, hasContent: Boolean, gone: String? = null): String? = when {
    gone != null -> gone
    !enabled -> "Wait for the current action to finish."
    listening -> "Finish or cancel dictation to send."
    !hasContent -> "Type a message or attach a photo."
    else -> null
}

/** DC-09 / LK-27: photo capacity never blocks an otherwise available barcode route. */
internal data class AttachmentCapacity(val reason: String?, val canAddPhoto: Boolean, val canOpen: Boolean)

internal fun attachmentCapacity(count: Int, hasBarcode: Boolean, enabled: Boolean = true,
    hasWater: Boolean = false): AttachmentCapacity {
    val reason = if (count >= PhotoPolicy.MAX_ATTACHMENTS)
        "Maximum ${PhotoPolicy.MAX_ATTACHMENTS} photos per message. Remove a photo to add another." else null
    return AttachmentCapacity(reason, enabled && reason == null, enabled && (reason == null || hasBarcode || hasWater))
}

/** FU-08: the empty composer's hint while an entry is attached. */
internal const val CHANGE_HINT = "What should change?"

internal const val ATTACHMENT_CREDIT_NOTE = "Photos and descriptions use AI credits. Saved and manual foods are free."

/** UC-22: shown only with a known balance of zero or less, not on every open. */
internal fun attachmentCreditNoteVisible(creditBalance: Long?): Boolean = creditBalance != null && creditBalance <= 0

@Composable
fun ChatComposer(
    draft: ChatDraft, enabled: Boolean, vm: DraftActions, draftId: String, modifier: Modifier = Modifier,
    onBarcode: (() -> Unit)? = null, requestLabelPhoto: Boolean = false, onLabelPhotoRequested: (() -> Unit)? = null,
    focusRequester: FocusRequester = remember(draftId) { FocusRequester() },
    canStopReply: Boolean = false,
    barcodeFlowActive: Boolean = false,
    onSelectFood: (() -> Unit)? = null,
    onAddWater: (() -> Unit)? = null,
    creditBalance: Long? = null,
    onViewCredits: (() -> Unit)? = null,
    textEditable: Boolean = enabled,
    change: ComposerChange? = null,
) {
    var attachmentSheet by remember(draftId) { mutableStateOf<AttachmentSheet?>(null) }
    val attachmentOpener = remember(draftId) { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    modalFocus.RestoreWhenClosed(attachmentSheet != null || barcodeFlowActive)
    var focused by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    val dictation = remember(draftId) { DictationStatus() }
    HoldsChat(attachmentSheet != null || dictation.listening)
    var attachmentDraft by rememberSaveable { mutableStateOf(draftId) }
    val colors = LocalAhaarlyColors.current
    val slots = PhotoPolicy.MAX_ATTACHMENTS - draft.allPhotos.size
    val capacity = attachmentCapacity(draft.allPhotos.size, onBarcode != null, enabled, onAddWater != null)
    val hasContent = draft.text.isNotBlank() || draft.photos.isNotEmpty()
    val sendReason = composerSendReason(enabled, dictation.listening, hasContent, change?.gone)
    val canSend = sendReason == null
    val control = composerControl(hasContent, canStopReply)
    val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.attach(attachmentDraft, listOf(uri))
    }
    val multiple = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(PhotoPolicy.MAX_ATTACHMENTS)) { uris ->
        vm.attach(attachmentDraft, uris)
    }
    LaunchedEffect(requestLabelPhoto) {
        if (requestLabelPhoto) {
            onLabelPhotoRequested?.invoke()
            if (capacity.canAddPhoto) {
                modalFocus.capture(attachmentOpener)
                attachmentSheet = AttachmentSheet.Camera
            } else vm.showError(capacity.reason ?: "Wait for the current action to finish.")
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surface,
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, if (focused) colors.accent else colors.border),
    ) {
        Column(Modifier.padding(horizontal = AhaarlySpacing.xs, vertical = AhaarlySpacing.xs)) {
            // FU-08, FU-10: what this message changes, by name, and why it cannot go once that left the log.
            change?.let { attached ->
                ComposerChangeStrip(attached.title, enabled || textEditable, vm::removeChange,
                    Modifier.padding(start = AhaarlySpacing.s, end = AhaarlySpacing.s, top = AhaarlySpacing.s))
                attached.gone?.let {
                    Text(it, Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m).padding(top = AhaarlySpacing.s)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.warning, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (draft.photos.isNotEmpty()) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(start = AhaarlySpacing.s, end = AhaarlySpacing.s, top = AhaarlySpacing.s),
                    horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs),
                ) {
                    draft.photos.forEachIndexed { index, file ->
                        key(file) {
                            ComposerPhotoActions(file, index + 1, enabled,
                                onOpen = { viewing = index }, onRemove = { vm.removePhoto(file) })
                        }
                    }
                }
            }
            capacity.reason?.let { Text(it, Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m),
                color = colors.muted, style = MaterialTheme.typography.bodySmall) }
            if (creditBalance != null && creditBalance < 5) Row(
                Modifier.fillMaxWidth().padding(start = AhaarlySpacing.m, end = AhaarlySpacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${creditBalance.coerceAtLeast(0)} credits remaining. AI uses credits.",
                    Modifier.weight(1f),
                    color = colors.muted,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (onViewCredits != null) TextButton(onClick = onViewCredits) { Text("View credits") }
            }
            DictationStatusLine(dictation, Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m))
            // Empty drafts use the mic; an active reply uses Stop. Neither needs a Send warning.
            if (control == ComposerControl.SEND && sendReason != null && change?.gone == null) {
                Text(sendReason, Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m),
                    color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            TextLimit.counter(draft.text.length, TextLimit.CHAT)?.let {
                Text(it, Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m), color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs),
                verticalAlignment = Alignment.Bottom,
            ) {
                IconButton(
                    onClick = { modalFocus.capture(attachmentOpener); attachmentSheet = AttachmentSheet.Actions },
                    enabled = capacity.canOpen,
                    modifier = Modifier.focusRequester(attachmentOpener).size(48.dp).semantics {
                        capacity.reason?.let { stateDescription = it }
                    },
                ) {
                    Icon(painterResource(AppIcons.add), "Add attachment", Modifier.size(24.dp))
                }
                BasicTextField(
                    value = draft.text,
                    // QR-07: 4,000 characters, a counter for the last tenth, and a word when a paste is cut.
                    onValueChange = com.piyushdoorwar.ahaarly.ui.components.limited(draft.text, TextLimit.CHAT, lines = true, vm::type),
                    // LK-98: the field can stay editable while a reply runs; Send waits (SR-01).
                    enabled = enabled || textEditable,
                    modifier = Modifier.weight(1f).focusRequester(focusRequester).onFocusChanged { focused = it.isFocused },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    minLines = 1,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    decorationBox = { edit ->
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = AhaarlySpacing.xs, vertical = AhaarlySpacing.m)) {
                            if (draft.text.isEmpty()) {
                                Text(if (change == null) "Message Ahaarly" else CHANGE_HINT, color = colors.muted, style = MaterialTheme.typography.bodyLarge)
                            }
                            edit()
                        }
                    },
                )
                key(draftId) {
                    DictationControls(enabled, dictation, onTranscript = { vm.appendDictation(draftId, it) }) { canDictate, dictate ->
                        val microphone = control == ComposerControl.MIC
                        // Keep dictation available when text is already present, without moving the primary action.
                        if (!microphone && !dictation.listening) IconButton(
                            enabled = canDictate, onClick = dictate, modifier = Modifier.size(48.dp),
                        ) {
                            Icon(painterResource(AppIcons.voice), "Dictate", Modifier.size(22.dp), tint = colors.muted)
                        }
                        if (!microphone || !dictation.listening) FilledIconButton(
                            onClick = {
                                when (control) {
                                    ComposerControl.MIC -> dictate()
                                    ComposerControl.SEND -> vm.send()
                                    ComposerControl.STOP -> vm.stopReply()
                                }
                            },
                            enabled = when (control) {
                                ComposerControl.MIC -> canDictate
                                ComposerControl.SEND -> canSend
                                ComposerControl.STOP -> true
                            },
                            modifier = Modifier.size(48.dp).semantics {
                                contentDescription = control.label
                                if (control == ComposerControl.SEND) sendReason?.let { stateDescription = it }
                            }.then(
                                if (microphone || canStopReply || canSend) Modifier
                                else Modifier.border(1.dp, colors.borderStrong, CircleShape),
                            ),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (microphone) Color.Transparent else colors.primary,
                                contentColor = if (microphone) colors.muted else colors.onPrimary,
                                disabledContainerColor = if (microphone) Color.Transparent else colors.surfaceRaised,
                                disabledContentColor = colors.muted,
                            ),
                        ) {
                            StateIcon(control, Modifier.size(24.dp)) { icon ->
                                Icon(painterResource(icon.drawable), null, Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    val closeAttachments: () -> Unit = { attachmentSheet = null }
    when (attachmentSheet) {
        AttachmentSheet.Actions -> CaptureSheet("Add attachment", closeAttachments) {
            // UC-22 item 10: the cost note shows only when the account has no usable credits.
            if (attachmentCreditNoteVisible(creditBalance)) Text(ATTACHMENT_CREDIT_NOTE,
                color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.bodyMedium)
            capacity.reason?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium) }
            AttachmentAction("Take photo", AppIcons.camera, enabled = capacity.canAddPhoto, reason = capacity.reason) {
                attachmentSheet = AttachmentSheet.Camera
            }
            AttachmentAction("Choose photos", AppIcons.photos, enabled = capacity.canAddPhoto, reason = capacity.reason) {
                attachmentSheet = AttachmentSheet.Photos
            }
            if (onBarcode != null) AttachmentAction("Scan barcode", AppIcons.packagedFood, enabled = enabled) {
                closeAttachments()
                onBarcode()
            }
            // MP-70: Select food and Add water add a chat turn with no AI call (MP-73, DH-46).
            if (onSelectFood != null) AttachmentAction("Select food", AppIcons.savedFood, enabled = enabled) {
                closeAttachments()
                onSelectFood()
            }
            if (onAddWater != null) AttachmentAction("Add water", AppIcons.drink, enabled = enabled) {
                closeAttachments()
                onAddWater()
            }
        }
        AttachmentSheet.Camera -> DraftCameraSheet(
            vm, draftId, closeAttachments, onChoosePhotos = { attachmentSheet = AttachmentSheet.Photos },
        )
        AttachmentSheet.Photos -> PhotoSelectionSheet(
            closeAttachments,
            onChoose = {
                closeAttachments()
                attachmentDraft = draftId
                val media = ActivityResultContracts.PickVisualMedia.ImageOnly
                if (slots == 1) single.launch(PickVisualMediaRequest(media))
                else if (slots > 1) multiple.launch(PickVisualMediaRequest(media, maxItems = slots))
            },
            single = slots == 1,
        )
        null -> Unit
    }
    viewing?.let { PhotoViewer(draft.photos, it) { viewing = null } }
}

@Composable
private fun AttachmentAction(text: String, icon: Int, enabled: Boolean = true, reason: String? = null, onClick: () -> Unit) {
    // LK-21: the shared ActionSheetRow, inset by the capture sheet's own padding.
    ActionSheetRow(text, enabled = enabled, icon = icon, horizontalInset = 0.dp, modifier = Modifier.semantics {
        if (!enabled) reason?.let { stateDescription = it }
    }, onClick = onClick)
}

/** DC-10 / LK-24/26/27: one gate for capture, pending copy and accessible reason. */
internal data class CameraCaptureFeedback(val label: String, val enabled: Boolean, val reason: String?)

internal fun cameraCaptureFeedback(ready: Boolean, busy: Boolean, error: String?): CameraCaptureFeedback = when {
    busy -> CameraCaptureFeedback("Taking photo…", false, null)
    !ready -> CameraCaptureFeedback("Capture photo", false, "Starting camera…")
    else -> CameraCaptureFeedback(if (error == null) "Capture photo" else "Retry capture", true, error)
}

@Composable
private fun DraftCameraSheet(vm: DraftActions, draftId: String, onClose: () -> Unit, onChoosePhotos: () -> Unit) {
    val executor = ContextCompat.getMainExecutor(LocalContext.current)
    val colors = LocalAhaarlyColors.current
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        active = true
        onDispose { active = false }
    }
    CameraCaptureSheet(
        "Take photo", CameraController.IMAGE_CAPTURE, onClose,
        fallback = { TextButton(onChoosePhotos, enabled = !busy) { Text("Choose photos") } },
    ) { controller, ready ->
        val feedback = cameraCaptureFeedback(ready, busy, error)
        error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning) }
        PrimaryButton(
            onClick = capture@{
                if (!cameraCaptureFeedback(ready, busy, error).enabled) return@capture
                val target = vm.prepareCamera()
                if (target == null) {
                    error = "Couldn't take the photo. Try again."
                    return@capture
                }
                busy = true
                error = null
                fun onFailure() {
                    vm.deleteCameraTarget(target.uri)
                    if (active) {
                        busy = false
                        error = "Couldn't take the photo. Try again."
                    }
                }
                try {
                    controller.takePicture(
                        ImageCapture.OutputFileOptions.Builder(target.file).build(), executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                                if (active) {
                                    vm.attach(draftId, listOf(target.uri), camera = true)
                                    onClose()
                                } else {
                                    vm.deleteCameraTarget(target.uri)
                                }
                            }
                            override fun onError(exception: ImageCaptureException) = onFailure()
                        },
                    )
                } catch (_: RuntimeException) {
                    onFailure()
                }
            },
            modifier = Modifier.fillMaxWidth().semantics {
                if (busy) liveRegion = LiveRegionMode.Polite
                if (!feedback.enabled) feedback.reason?.let { stateDescription = it }
            },
            enabled = feedback.enabled,
            pressedScale = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SHUTTER_SCALE, // LK-70: the shutter scales to 0.9
        ) { Text(feedback.label) }
    }
}

/** LK-22: separate the two actions physically, not just their glyphs. */
@Composable
internal fun ComposerPhotoActions(file: File, number: Int, enabled: Boolean,
    onOpen: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    // LK-70: a photo just taken shrinks from the camera frame into its slot above the composer.
    val justTaken = remember(file) { System.currentTimeMillis() - file.lastModified() in 0..3_000 }
    Box(Modifier.size(68.dp).captureLanding(justTaken)) {
        PhotoThumbnail(file, Modifier.size(68.dp).semantics {
            contentDescription = "Open photo $number"
        }, onClick = onOpen)
        Box(Modifier.align(Alignment.TopEnd).size(48.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.size(28.dp),
                shape = CircleShape,
                color = colors.surface,
                border = BorderStroke(1.dp, colors.border),
            ) {}
            IconButton(enabled = enabled, onClick = onRemove, modifier = Modifier.size(48.dp)
                .semantics { contentDescription = "Remove photo $number" }) {
                Icon(painterResource(AppIcons.close), null, modifier = Modifier.size(20.dp), tint = colors.muted)
            }
        }
    }
}

@Composable
fun PhotoThumbnail(file: File, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val colors = LocalAhaarlyColors.current
    var side by remember { mutableIntStateOf(0) }
    val image by com.piyushdoorwar.ahaarly.ui.components.rememberThumbnail(file, side)
    val open = onClick?.let { Modifier.clickable(role = Role.Image, onClickLabel = "Open photo", onClick = it) } ?: Modifier
    Surface(modifier = modifier.onSizeChanged { side = maxOf(it.width, it.height) }.clip(MaterialTheme.shapes.small).then(open), color = colors.surfaceSubtle,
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

/**
 * LK-70: the captured frame lands in its composer slot, shrinking from a larger size with a fade
 * (300ms). The camera sheet closes as it lands; with animations removed it simply appears.
 */
@Composable
private fun Modifier.captureLanding(entering: Boolean): Modifier {
    val kind = com.piyushdoorwar.ahaarly.ui.components.appTransitionKind()
    val progress = remember { androidx.compose.animation.core.Animatable(
        if (entering && kind != com.piyushdoorwar.ahaarly.ui.components.TransitionKind.NONE) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (progress.value < 1f) progress.animateTo(1f, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(
            com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SHEET))
    }
    val shared = kind == com.piyushdoorwar.ahaarly.ui.components.TransitionKind.SHARED
    return graphicsLayer {
        val p = progress.value
        alpha = p
        if (shared) { val scale = 2.5f - 1.5f * p; scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f) }
    }
}

