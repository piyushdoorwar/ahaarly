package com.piyushdoorwar.ahaarly.ui.onboarding

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

private fun Color.css(): String = "#%06X".format(0xFFFFFF and toArgb())

/**
 * ON-04: the read-only Terms reader. JavaScript is off, links do nothing, and the page is the bundled
 * copy of the website's Terms. [onReachedEnd] fires once the user has scrolled to the bottom; content that
 * fits without scrolling counts as read.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TermsReader(onReachedEnd: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    val reached by rememberUpdatedState(onReachedEnd)
    // LK-86: the Terms text grows with the system font size.
    val zoom = (androidx.compose.ui.platform.LocalDensity.current.fontScale * 100).toInt().coerceIn(85, 300)
    val html = remember(colors) {
        """<html><head><meta name="viewport" content="width=device-width, initial-scale=1"><style>
        body{margin:0;padding:12px 14px;color:${colors.body.css()};background:${colors.surface.css()};
          font:15px/1.5 sans-serif;overflow-wrap:anywhere}
        h1,h2{color:${colors.ink.css()};font-size:16px;margin:18px 0 6px}
        a{color:${colors.accent.css()}} .prose-card{margin:0 0 6px}
        p,ul{margin:6px 0} li{margin:4px 0}
        </style></head><body>${TermsAsset.body(context)}</body></html>"""
    }
    AndroidView(
        modifier = modifier
            .clip(androidx.compose.material3.MaterialTheme.shapes.medium)
            .border(1.dp, colors.fieldBorder, androidx.compose.material3.MaterialTheme.shapes.medium)
            .semantics { contentDescription = "Terms of Service. Scroll to the end to continue." },
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = false
                settings.textZoom = zoom
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                setBackgroundColor(AndroidColor.TRANSPARENT)
                isVerticalScrollBarEnabled = true
                webViewClient = object : WebViewClient() {
                    // Read-only: no link leaves the reader.
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                    override fun onPageFinished(view: WebView, url: String?) {
                        view.postDelayed({
                            if (view.contentHeight > 0 && !view.canScrollVertically(1)) reached()
                        }, 300)
                    }
                }
                setOnScrollChangeListener { view, _, _, _, _ ->
                    if (!view.canScrollVertically(1)) reached()
                }
            }
        },
        update = { view ->
            if (view.settings.textZoom != zoom) view.settings.textZoom = zoom
            if (view.tag != html) {
                view.tag = html
                view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
        },
    )
}
