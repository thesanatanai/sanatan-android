package com.sanatanai.android.ui.markdown

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.util.LruCache
import android.view.View
import android.webkit.WebView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.common.ThinkingDots
import com.sanatanai.android.ui.common.copyToClipboard
import kotlinx.coroutines.delay
import java.util.Locale

private const val MATH_PAGE = "file:///android_asset/katex/math.html"
private const val DEFAULT_MATH_HEIGHT = 56

/** Height and width of formulas already drawn, so one scrolled back into view does not make the list jump. */
private val formulaSizes = LruCache<String, IntArray>(128)

/**
 * A display formula (`$$ ... $$`, `\[ ... \]`, `\begin{align} ...`), drawn on the device by the bundled KaTeX,
 * which is the same library the website uses, so a formula looks the same in both. It sits centred in the
 * text and scrolls sideways when it is wider than the screen. Tap it to copy its LaTeX. If it cannot be drawn
 * (a mistake in the LaTeX, or no WebView on the phone) the LaTeX is shown instead.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun MathBlockView(latex: String) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val webViewUsable = remember { webViewAvailable() }
    var failed by remember(latex) { mutableStateOf(false) }

    if (!webViewUsable || failed) {
        CodeBlockView("latex", latex, note = strings.equationFailed)
        return
    }

    // CSS pixels are dp, so the page is told the size of the chat text in dp (which includes the user's font scale).
    val textSize = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.toDp().value }
    val config = remember(colors.onSurface, textSize) { mathConfig(colors.onSurface, textSize) }
    val cacheKey = remember(latex, config) { "${latex.hashCode()}:${config.hashCode()}" }
    val failedNow by rememberUpdatedState({ failed = true })

    var height by remember(cacheKey) { mutableStateOf(formulaSizes.get(cacheKey)?.get(0) ?: DEFAULT_MATH_HEIGHT) }
    var width by remember(cacheKey) { mutableStateOf(formulaSizes.get(cacheKey)?.get(1) ?: 0) }
    var ready by remember(cacheKey) { mutableStateOf(false) }

    // A WebView that never answers (broken or disabled system component) must not leave a blank box.
    LaunchedEffect(cacheKey) {
        delay(20_000)
        if (!ready) failedNow()
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val screenWidth = maxWidth
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Box(Modifier.width(maxOf(width.dp, screenWidth)).height(height.dp)) {
                key(cacheKey) {
                    AndroidView(
                        factory = { viewContext ->
                            WebView(viewContext).apply {
                                setBackgroundColor(AndroidColor.TRANSPARENT)
                                isVerticalScrollBarEnabled = false
                                isHorizontalScrollBarEnabled = false
                                overScrollMode = View.OVER_SCROLL_NEVER
                                with(settings) {
                                    javaScriptEnabled = true
                                    // The page, library and fonts are read from the app's assets, which stay reachable
                                    // with file access off. Nothing else may be loaded, from disk or the network.
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    blockNetworkLoads = true
                                    domStorageEnabled = false
                                    textZoom = 100
                                }
                                webViewClient = LocalOnlyClient()
                                addJavascriptInterface(
                                    DiagramBridge(
                                        diagram = latex,
                                        settings = config,
                                        onSize = { h, w ->
                                            formulaSizes.put(cacheKey, intArrayOf(h, w))
                                            height = h
                                            width = w
                                            ready = true
                                        },
                                        onFailure = { failedNow() },
                                    ),
                                    "Bridge",
                                )
                                loadUrl(MATH_PAGE)
                            }
                        },
                        onRelease = { view ->
                            view.removeJavascriptInterface("Bridge")
                            view.destroy()
                        },
                        modifier = Modifier.fillMaxSize().alpha(if (ready) 1f else 0f),
                    )
                }
                if (!ready) ThinkingDots(Modifier.align(Alignment.Center))
                // Shields the WebView from touches, so the chat keeps scrolling when a finger starts on a formula.
                Box(
                    Modifier
                        .matchParentSize()
                        .semantics { contentDescription = latex }
                        .clickable(onClickLabel = strings.copy, role = Role.Button) {
                            context.copyToClipboard(latex, strings.copied)
                        },
                )
            }
        }
    }
}

/** The page's settings as JSON: the colour and size of the chat text. */
private fun mathConfig(color: Color, size: Float): String {
    val hex = String.format(Locale.ROOT, "#%06X", color.toArgb() and 0xFFFFFF)
    return "{\"color\":\"$hex\",\"size\":${String.format(Locale.ROOT, "%.1f", size)}}"
}
