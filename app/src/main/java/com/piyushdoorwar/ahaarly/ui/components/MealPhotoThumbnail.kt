package com.piyushdoorwar.ahaarly.ui.components

import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.MaterialTheme
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** LK-60: thumbnails are decoded at their display size from the local file and kept in memory. */
private object MealPhotoCache {
    private val cache = object : LruCache<String, ImageBitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun get(key: String): ImageBitmap? = cache.get(key)

    /** QR-12: the picture covers a [px] square and holds no more pixels than that needs. */
    fun decode(file: File, px: Int): ImageBitmap? {
        val key = "${file.path}@$px"
        cache.get(key)?.let { return it }
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val (width, height) = PhotoPolicy.coverSize(info.size.width, info.size.height, px)
            decoder.setTargetSize(width, height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }.asImageBitmap()
        cache.put(key, bitmap)
        return bitmap
    }
}

/** QR-12: a photo as large as it is drawn, from memory when it was just shown; null while it is read or when it is gone. */
@Composable
internal fun rememberThumbnail(file: File, px: Int): State<ImageBitmap?> =
    produceState(MealPhotoCache.get("${file.path}@$px"), file, px) {
        value = MealPhotoCache.get("${file.path}@$px")
            ?: if (px <= 0) null else withContext(Dispatchers.IO) { runCatching { MealPhotoCache.decode(file, px) }.getOrNull() }
    }

/**
 * The user's own meal photo, centre-cropped with 6dp corners. It is part of its row: it adds no
 * TalkBack label and no tap of its own. Nothing is uploaded or read from the network.
 */
@Composable
internal fun MealPhotoThumbnail(file: File, size: Dp, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val image by rememberThumbnail(file, px)
    Box(modifier.size(size).clip(MaterialTheme.shapes.small).background(colors.surfaceRaised).clearAndSetSemantics {}) {
        image?.let { Image(it, contentDescription = null, Modifier.size(size), contentScale = ContentScale.Crop) }
    }
}
