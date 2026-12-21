package com.sanatanai.android.ui.markdown

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.common.ThinkingDots
import com.sanatanai.android.ui.common.copyToClipboard
import com.sanatanai.android.ui.theme.cardColor
import com.sanatanai.android.ui.theme.isDarkColors
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.util.Locale

private const val PAGE = "file:///android_asset/mermaid/diagram.html"

/** Heights of diagrams already drawn, so a diagram scrolled back into view does not jump the list. */
private val heights = LruCache<String, Int>(64)

/**
 * A Mermaid diagram, drawn on-device by the bundled Mermaid library. Tap it for a full-screen view
 * that can be pinched and panned. If it cannot be drawn the code is shown instead.
 */
@Composable
internal fun MermaidView(code: String) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val available = remember { webViewAvailable() }
    var failed by remember(code) { mutableStateOf(false) }
    var expanded by remember(code) { mutableStateOf(false) }

    if (!available || failed) {
        CodeBlockView("mermaid", code, note = strings.diagramFailed)
        return
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = cardColor(),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    strings.diagram,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { context.copyToClipboard(code, strings.copied) }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.ContentCopy, strings.copy, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                }
                IconButton(onClick = { expanded = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.OpenInFull, strings.expand, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Box(Modifier.fillMaxWidth().padding(12.dp)) {
                DiagramWebView(
                    code = code,
                    zoomable = false,
                    onFailed = { failed = true },
                    onTap = { expanded = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (expanded) {
        DiagramDialog(code, onDismiss = { expanded = false }, onFailed = { expanded = false; failed = true })
    }
}

@Composable
private fun DiagramDialog(code: String, onDismiss: () -> Unit, onFailed: () -> Unit) {
    val strings = LocalStrings.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.systemBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(strings.diagram, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = strings.close) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DiagramWebView(
                    code = code,
                    zoomable = true,
                    onFailed = onFailed,
                    onTap = null,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * The WebView that runs Mermaid. Inline it is sized to the diagram and ignores touches (a tap opens
 * the full-screen view, and drags scroll the chat); full screen it fills the space and can be zoomed.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun DiagramWebView(
    code: String,
    zoomable: Boolean,
    onFailed: () -> Unit,
    onTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val dark = isDarkColors()
    val config = remember(colors, dark, zoomable) { diagramConfig(colors, dark, zoomable) }
    val cacheKey = remember(code, config) { "${code.hashCode()}:${config.hashCode()}" }
    val failedNow by rememberUpdatedState(onFailed)

    var contentHeight by remember(cacheKey) { mutableStateOf(heights.get(cacheKey) ?: DEFAULT_HEIGHT) }
    var ready by remember(cacheKey) { mutableStateOf(false) }

    // A WebView that never answers (broken or disabled system component) must not leave a blank box.
    LaunchedEffect(cacheKey) {
        delay(20_000)
        if (!ready) failedNow()
    }

    Box(modifier) {
        key(cacheKey) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        overScrollMode = View.OVER_SCROLL_NEVER
                        with(settings) {
                            javaScriptEnabled = true
                            // The page and library are read from the app's assets, which stay reachable
                            // with file access off. Nothing else may be loaded, from disk or the network.
                            allowFileAccess = false
                            allowContentAccess = false
                            blockNetworkLoads = true
                            domStorageEnabled = false
                            setSupportZoom(zoomable)
                            builtInZoomControls = zoomable
                            displayZoomControls = false
                            useWideViewPort = zoomable
                            loadWithOverviewMode = zoomable
                        }
                        webViewClient = LocalOnlyClient()
                        addJavascriptInterface(
                            DiagramBridge(
                                diagram = code,
                                settings = config,
                                onSize = { height, _ ->
                                    heights.put(cacheKey, height)
                                    contentHeight = height
                                    ready = true
                                },
                                onFailure = { failedNow() },
                            ),
                            "Bridge",
                        )
                        loadUrl(PAGE)
                    }
                },
                onRelease = { view ->
                    view.removeJavascriptInterface("Bridge")
                    view.destroy()
                },
                modifier = (if (zoomable) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(contentHeight.dp))
                    .alpha(if (ready) 1f else 0f),
            )
        }
        if (!ready) ThinkingDots(Modifier.align(Alignment.Center))
        if (onTap != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(onClickLabel = strings.expand, role = Role.Button, onClick = onTap),
            )
        }
    }
}

private const val DEFAULT_HEIGHT = 160

internal fun webViewAvailable(): Boolean = runCatching { WebView.getCurrentWebViewPackage() != null }.getOrDefault(false)

/**
 * What a page reads through the bridge: the diagram (or formula), and colours taken from the app's theme.
 * Both the Mermaid page and the KaTeX page (see MathView.kt) use it. [onSize] gets the height and width of the
 * drawing in CSS pixels, which are dp; it can be called again if the size changes, for example once fonts load.
 */
internal class DiagramBridge(
    private val diagram: String,
    private val settings: String,
    private val onSize: (height: Int, width: Int) -> Unit,
    private val onFailure: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun source(): String = diagram

    @JavascriptInterface
    fun config(): String = settings

    @JavascriptInterface
    fun done(height: Int, width: Int) {
        main.post { onSize(height, width) }
    }

    @JavascriptInterface
    fun failed(message: String) {
        main.post { onFailure() }
    }
}

/** Keeps the page on its own bundled files: links go nowhere and nothing outside the assets loads. */
internal class LocalOnlyClient : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
        if (request.url.scheme == "file") {
            null
        } else {
            WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
}

/** The Mermaid settings as JSON: the app's colours for light or dark, and whether the page may zoom. */
private fun diagramConfig(colors: ColorScheme, dark: Boolean, zoomable: Boolean): String {
    fun hex(color: Color) = String.format(Locale.ROOT, "#%06X", color.toArgb() and 0xFFFFFF)
    val background = colors.background
    val variables = linkedMapOf(
        "background" to hex(background),
        "primaryColor" to hex(colors.primary.copy(alpha = 0.12f).compositeOver(background)),
        "primaryTextColor" to hex(colors.onSurface),
        "primaryBorderColor" to hex(colors.primary),
        "secondaryColor" to hex(colors.secondary.copy(alpha = 0.12f).compositeOver(background)),
        "secondaryTextColor" to hex(colors.onSurface),
        "tertiaryColor" to hex(colors.surfaceContainerLow),
        "tertiaryTextColor" to hex(colors.onSurface),
        "lineColor" to hex(colors.onSurfaceVariant),
        "textColor" to hex(colors.onSurface),
        "edgeLabelBackground" to hex(background),
        "noteBkgColor" to hex(colors.surfaceContainerHigh),
        "noteTextColor" to hex(colors.onSurface),
        "noteBorderColor" to hex(colors.outline),
    )
    val theme = variables.entries.joinToString(",") { "\"${it.key}\":\"${it.value}\"" }
    return "{\"zoomable\":$zoomable,\"theme\":{\"darkMode\":$dark,$theme,\"fontSize\":\"14px\"}}"
}
