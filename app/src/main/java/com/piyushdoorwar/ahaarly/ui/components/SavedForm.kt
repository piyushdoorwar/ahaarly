package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

private val savedFormJson = Json { ignoreUnknownKeys = true }

/** QR-04: what is open in an editor, kept with the screen's state so it comes back after Android ends the app. */
internal fun <T : Any> openRowSaver(serializer: KSerializer<T>): Saver<MutableState<T?>, String> = Saver(
    save = { state -> state.value?.let { savedFormJson.encodeToString(serializer, it) }.orEmpty() },
    restore = { text -> mutableStateOf(text.ifEmpty { null }?.let { runCatching { savedFormJson.decodeFromString(serializer, it) }.getOrNull() }) },
)

@Composable
internal inline fun <reified T : Any> rememberOpenRow(key: Any?): MutableState<T?> =
    rememberSaveable(key, saver = openRowSaver(serializer<T>())) { mutableStateOf<T?>(null) }

/** QR-04: typed nutrient values by key. */
@Composable
internal fun rememberTypedValues(key: Any?, initial: () -> Map<String, String>): SnapshotStateMap<String, String> =
    rememberSaveable(key, saver = typedValuesSaver) { mutableStateMapOf<String, String>().apply { putAll(initial()) } }

internal val typedValuesSaver: Saver<SnapshotStateMap<String, String>, Any> = listSaver(
    save = { map -> map.flatMap { (key, value) -> listOf(key, value) } },
    restore = { flat -> mutableStateMapOf<String, String>().apply { flat.chunked(2).forEach { (key, value) -> put(key, value) } } },
)
