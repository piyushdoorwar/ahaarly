package com.piyushdoorwar.ahaarly.ui

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import androidx.core.content.IntentCompat
import com.piyushdoorwar.ahaarly.MainActivity
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.chat.WayIn
import com.piyushdoorwar.ahaarly.data.SharedItems

/**
 * DC-19, SEC-18: only plain text and `content://` images are taken from a share; every other action, type
 * and link is ignored. A share started again from the recent apps list is not a new share.
 */
internal fun Intent.sharedItems(context: Context): SharedItems? {
    if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE || flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    return runCatching {
        val image = type?.startsWith("image/") == true
        val links = if (!image) emptyList() else if (action == Intent.ACTION_SEND_MULTIPLE)
            IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
        val own = "${context.packageName}."
        val images = links.filter { it.scheme == ContentResolver.SCHEME_CONTENT && it.authority?.startsWith(own) != true }
        val text = getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { image || type == "text/plain" }?.takeIf(String::isNotBlank)
        SharedItems(text, images, refused = images.size < links.size).takeIf { text != null || links.isNotEmpty() }
    }.getOrNull()
}

/**
 * NV-18: published by the app rather than listed in the manifest, because Android starts a listed one by
 * closing the running app, and an open editor with it.
 */
internal fun publishShortcuts(context: Context) {
    val manager = context.getSystemService(ShortcutManager::class.java) ?: return
    val icons = mapOf(WayIn.LOG_FOOD to R.drawable.ic_shortcut_chat, WayIn.TAKE_PHOTO to R.drawable.ic_shortcut_camera,
        WayIn.SCAN_BARCODE to R.drawable.ic_shortcut_packaged_food, WayIn.ADD_WATER to R.drawable.ic_shortcut_drink)
    runCatching {
        manager.dynamicShortcuts = WayIn.shortcuts.mapIndexed { rank, way ->
            ShortcutInfo.Builder(context, way.name.lowercase()).setShortLabel(way.label.orEmpty()).setRank(rank)
                .setIcon(Icon.createWithResource(context, icons.getValue(way)))
                .setIntent(Intent(context, MainActivity::class.java).setAction(way.action)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                .build()
        }
    }
}
