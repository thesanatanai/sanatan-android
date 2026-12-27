package com.sanatanai.android.ui.markdown

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sanatanai.android.R
import com.sanatanai.android.core.HtmlLabels
import com.sanatanai.android.core.HtmlRenderer
import com.sanatanai.android.core.Markdown
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.chat.MessageSearch
import com.sanatanai.android.ui.common.copyToClipboard
import com.sanatanai.android.ui.common.shareImage
import com.sanatanai.android.ui.common.shlokaImage
import com.sanatanai.android.ui.theme.NotoSansDevanagari
import com.sanatanai.android.ui.theme.cardColor
import com.sanatanai.android.ui.theme.isDarkColors
import com.sanatanai.android.ui.theme.successColor
import com.sanatanai.android.ui.theme.warningColor
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlin.math.abs

/** A made-up host: every request to it is answered from inside the app, and nothing else is loaded. */
private const val HOST = "appassets.invalid"
private const val PAGE = "https://$HOST/chat/message.html"

/** Heights of replies already drawn, so one scrolled back into view does not make the list jump. */
private val heights = LruCache<String, Int>(200)

private val FONTS = mapOf(
    "manrope_regular" to R.font.manrope_regular,
    "manrope_semibold" to R.font.manrope_semibold,
    "manrope_bold" to R.font.manrope_bold,
    "the_seasons_regular" to R.font.the_seasons_regular,
    "noto_sans_devanagari_regular" to R.font.noto_sans_devanagari_regular,
    "noto_sans_devanagari_bold" to R.font.noto_sans_devanagari_bold,
    "noto_serif_devanagari_regular" to R.font.noto_serif_devanagari_regular,
)

/**
 * Draws a whole reply in one WebView (assets/chat). [streaming] makes half-written Markdown look right while
 * the text is still arriving. [onChatButton] is called with the text of a tapped `<chat-btn>`. [search]
 * highlights matches and scrolls to the current one.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MarkdownView(
    text: String,
    streaming: Boolean,
    onChatButton: (String) -> Unit,
    modifier: Modifier = Modifier,
    search: MessageSearch? = null,
) {
    var failed by remember { mutableStateOf(false) }
    val available = remember { webViewAvailable() }
    if (failed || !available) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = modifier)
        return
    }

    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodyLarge
    val size = with(LocalDensity.current) { body.fontSize.toDp().value }
    val dark = isDarkColors()
    val card = cardColor()
    val vars = mapOf(
        "fg" to colors.onSurface.hex(),
        "muted" to colors.onSurfaceVariant.hex(),
        "primary" to colors.primary.hex(),
        "variant" to colors.surfaceVariant.hex(),
        "border" to colors.outlineVariant.hex(),
        "card" to card.hex(),
        "low" to colors.surfaceContainerLow.hex(),
        "track" to colors.surfaceContainerHighest.hex(),
        "error" to colors.error.hex(),
        "success" to successColor().hex(),
        "warning" to warningColor().hex(),
        "size" to String.format(Locale.ROOT, "%.1fpx", size),
    )
    val mermaid = mapOf(
        "background" to colors.background.hex(),
        "primaryColor" to colors.primary.copy(alpha = 0.12f).compositeOver(colors.background).hex(),
        "primaryTextColor" to colors.onSurface.hex(),
        "primaryBorderColor" to colors.primary.hex(),
        "lineColor" to colors.onSurfaceVariant.hex(),
        "textColor" to colors.onSurface.hex(),
        "tertiaryColor" to colors.surfaceContainerLow.hex(),
    )
    val deva = body.fontFamily == NotoSansDevanagari
    val labels = HtmlLabels(strings.copy, strings.canvas, strings.diagram, strings.expand, strings.shareShloka)
    // Parsing a long reply is too slow for the main thread, above all while it streams. Text that arrives
    // while one page update is being built is skipped over, so only the newest text is built next.
    val input by rememberUpdatedState(
        PageInput(
            text, streaming, vars, mermaid, labels, deva, dark, strings.diagramFailed,
            find = search?.query.orEmpty(),
            current = search?.current ?: -1,
            seq = if (search?.reveal == true) search.seq else 0,
        ),
    )
    val payload by produceState("") {
        snapshotFlow { input }
            .conflate()
            .map { it.toJson() }
            .flowOn(Dispatchers.Default)
            .collect { value = it }
    }

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var expanded by remember { mutableStateOf<String?>(null) }
    val chat by rememberUpdatedState(onChatButton)
    val openLink by rememberUpdatedState<(String) -> Unit>({ url -> runCatching { uriHandler.openUri(url) } })
    val copy by rememberUpdatedState<(String) -> Unit>({ context.copyToClipboard(it, strings.copied) })

    val scope = rememberCoroutineScope()
    val share by rememberUpdatedState<(String, String, String) -> Unit>({ heading, shloka, meaning ->
        scope.launch {
            try {
                val uri = withContext(Dispatchers.IO) { shlokaImage(context, heading, shloka, meaning) }
                shareImage(context, uri, strings.shareShloka)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, strings.shareFailed, Toast.LENGTH_SHORT).show()
            }
        }
    })

    // Where the page says the current match is: the request it answers, and the distance from the top.
    var found by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    val requester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    LaunchedEffect(found, search?.seq) {
        val (seq, top) = found ?: return@LaunchedEffect
        if (search == null || !search.reveal || seq != search.seq) return@LaunchedEffect
        delay(100) // the reply may still be taking its real height
        with(density) {
            val y = top.dp.toPx()
            requester.bringIntoView(Rect(0f, y - 96.dp.toPx(), 1f, y + 120.dp.toPx()))
        }
        search.onRevealed()
    }

    BoxWithConstraints(modifier.fillMaxWidth().bringIntoViewRequester(requester)) {
        val key = "${text.hashCode()}:${maxWidth.value}:$size"
        // Before the page reports its real height, guess from the length of the text.
        var height by remember { mutableStateOf(heights.get(key) ?: (24 + text.length / 40 * 26).coerceAtMost(2000)) }

        AndroidView(
            factory = { viewContext ->
                val bridge = ChatBridge(
                    onHeight = { height = it.coerceIn(1, 60_000) },
                    onChat = { chat(it) },
                    onCopy = { copy(it) },
                    onExpand = { expanded = it },
                    onFound = { seq, top -> found = seq to top },
                    onShare = { heading, shloka, meaning -> share(heading, shloka, meaning) },
                )
                bridge.payload = payload
                ChatWebView(viewContext, bridge, onLink = { openLink(it) }, onGone = { failed = true })
            },
            update = { view ->
                if (payload.isNotEmpty() && view.bridge.payload != payload) {
                    view.bridge.payload = payload
                    // Does nothing until the page has loaded, and the page reads the latest payload when it does.
                    view.evaluateJavascript("window.update && window.update()", null)
                }
                if (!streaming) heights.put(key, height)
            },
            onRelease = { view ->
                view.removeJavascriptInterface("Bridge")
                view.destroy()
            },
            modifier = Modifier.fillMaxWidth().height(height.dp),
        )
    }

    expanded?.let { code ->
        DiagramDialog(code, onDismiss = { expanded = null }, onFailed = { expanded = null })
    }
}

/** Everything the chat page draws from. */
private data class PageInput(
    val text: String,
    val streaming: Boolean,
    val vars: Map<String, String>,
    val mermaid: Map<String, String>,
    val labels: HtmlLabels,
    val deva: Boolean,
    val dark: Boolean,
    val diagramFailed: String,
    val find: String,
    val current: Int,
    /** Changes when the current match should be scrolled to; 0 when it should not. */
    val seq: Int,
) {
    fun toJson(): String = JSONObject()
        .put("blocks", JSONArray(HtmlRenderer(labels).render(Markdown.parse(text, streaming))))
        .put("vars", JSONObject(vars))
        .put("mermaid", JSONObject(mermaid).put("darkMode", dark))
        .put("dark", dark)
        .put("deva", deva)
        .put("diagramFailed", diagramFailed)
        .put("find", find)
        .put("current", current)
        .put("seq", seq)
        .toString()
}

private fun Color.hex() = String.format(Locale.ROOT, "#%06X", toArgb() and 0xFFFFFF)

/** What the chat page can ask of the app. Calls arrive off the main thread. */
internal class ChatBridge(
    private val onHeight: (Int) -> Unit,
    private val onChat: (String) -> Unit,
    private val onCopy: (String) -> Unit,
    private val onExpand: (String) -> Unit,
    private val onFound: (Int, Float) -> Unit,
    private val onShare: (String, String, String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    var payload: String = ""

    @Volatile
    var sideScrollable = false

    @JavascriptInterface
    fun payload(): String = payload

    @JavascriptInterface
    fun height(value: Int) { main.post { onHeight(value) } }

    @JavascriptInterface
    fun chat(text: String) { main.post { onChat(text) } }

    @JavascriptInterface
    fun copy(text: String) { main.post { onCopy(text) } }

    @JavascriptInterface
    fun share(heading: String, shloka: String, meaning: String) { main.post { onShare(heading, shloka, meaning) } }

    @JavascriptInterface
    fun expand(code: String) { main.post { onExpand(code) } }

    @JavascriptInterface
    fun sideScroll(value: Boolean) { sideScrollable = value }

    @JavascriptInterface
    fun found(seq: Int, top: Double) { main.post { onFound(seq, top.toFloat()) } }
}

@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
private class ChatWebView(
    context: Context,
    val bridge: ChatBridge,
    onLink: (String) -> Unit,
    onGone: () -> Unit,
) : WebView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f

    init {
        setBackgroundColor(AndroidColor.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        with(settings) {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            textZoom = 100
        }
        webViewClient = ChatClient(context.applicationContext, onLink, onGone)
        addJavascriptInterface(bridge, "Bridge")
        loadUrl(PAGE)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                bridge.sideScrollable = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                if (bridge.sideScrollable && dx > slop / 2 && dx > abs(event.y - downY)) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
        }
        return super.onTouchEvent(event)
    }
}

private class ChatClient(
    private val context: Context,
    private val onLink: (String) -> Unit,
    private val onGone: () -> Unit,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        // Only a tapped link leaves the page. The app opens it; the WebView never navigates.
        if (request.hasGesture()) onLink(request.url.toString())
        return true
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val url = request.url
        val path = url.path.orEmpty().removePrefix("/")
        val stream = if (url.host != HOST) {
            null
        } else {
            runCatching {
                if (path.startsWith("font/")) {
                    FONTS[path.removePrefix("font/")]?.let { context.resources.openRawResource(it) }
                } else {
                    context.assets.open(path)
                }
            }.getOrNull()
        }
        if (stream == null) {
            return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
        val type = when (path.substringAfterLast('.')) {
            "html" -> "text/html"
            "css" -> "text/css"
            "js" -> "application/javascript"
            "woff2" -> "font/woff2"
            else -> "font/ttf"
        }
        return WebResourceResponse(type, "utf-8", stream)
    }

    /** Without this a crashed WebView renderer would take the whole app down with it. */
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onGone()
        return true
    }
}
