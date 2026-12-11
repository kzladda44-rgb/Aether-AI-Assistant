package com.aether.ai.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.aether.ai.data.db.BrowserHistoryDao
import com.aether.ai.data.db.BrowserHistoryEntity
import com.aether.ai.domain.llm.InlineImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

data class BrowserUiState(
    val currentUrl: String = "https://duckduckgo.com",
    val pageTitle: String = "Aether Browser",
    val desktopMode: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val activeAiStatus: String = "",
    val latestSnapshotPath: String = "",
    val backgroundServiceActive: Boolean = false
)

data class BrowserVisualObservation(
    val url: String,
    val title: String,
    val desktopMode: Boolean,
    val visibleText: String,
    val interactiveElementsSummary: String,
    val snapshotPath: String,
    val inlineImage: InlineImage?
)

/**
 * Autonomous Visual Browser Engine powered by Android WebView.
 * - Supports live interactive viewing in the Browser tab AND autonomous offscreen background execution.
 * - Supports both Mobile and Desktop browser modes (User-Agent + viewport width).
 * - Captures live visual PNG screenshots + structured interactive DOM maps so the AI can truly SEE
 *   what it is doing in its browser and act reliably.
 */
class AutonomousBrowserEngine(
    private val context: Context,
    private val historyDao: BrowserHistoryDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var pageLoadSignal: CompletableDeferred<Boolean>? = null

    private val snapshotsDir: File
        get() = File(context.filesDir, "browser_snapshots").apply { mkdirs() }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun getOrCreateWebView(): WebView = withContext(Dispatchers.Main) {
        webView?.let { return@withContext it }

        val wv = WebView(context.applicationContext).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.mediaPlaybackRequiresUserGesture = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    _state.value = _state.value.copy(
                        progress = newProgress,
                        isLoading = newProgress < 100
                    )
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        _state.value = _state.value.copy(pageTitle = title)
                    }
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    return !(uri.scheme == "http" || uri.scheme == "https")
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    _state.value = _state.value.copy(
                        currentUrl = url ?: _state.value.currentUrl,
                        isLoading = true,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true
                    )
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val currentTitle = view?.title.orEmpty().ifBlank { url.orEmpty() }
                    _state.value = _state.value.copy(
                        currentUrl = url ?: _state.value.currentUrl,
                        pageTitle = currentTitle,
                        isLoading = false,
                        progress = 100,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true
                    )
                    if (_state.value.desktopMode) {
                        view?.evaluateJavascript(DESKTOP_VIEWPORT_JS, null)
                    }
                    pageLoadSignal?.complete(true)
                    if (!url.isNullOrBlank() && url.startsWith("http")) {
                        scope.launch {
                            historyDao.insertHistory(
                                BrowserHistoryEntity(
                                    url = url,
                                    title = currentTitle,
                                    desktopMode = _state.value.desktopMode
                                )
                            )
                        }
                    }
                }
            }
        }

        applyBrowserMode(wv, _state.value.desktopMode)
        ensureOffscreenMeasure(wv, _state.value.desktopMode)
        wv.loadUrl(_state.value.currentUrl)
        webView = wv
        wv
    }

    fun startBackgroundMode(statusLabel: String = "Browsing autonomously in background") {
        _state.value = _state.value.copy(
            activeAiStatus = statusLabel,
            backgroundServiceActive = true
        )
        runCatching {
            val intent = Intent(context, BrowserForegroundService::class.java).apply {
                putExtra(BrowserForegroundService.EXTRA_STATUS, statusLabel)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    fun stopBackgroundStatus() {
        _state.value = _state.value.copy(activeAiStatus = "", backgroundServiceActive = false)
        runCatching {
            context.stopService(Intent(context, BrowserForegroundService::class.java))
        }
    }

    suspend fun setDesktopMode(desktop: Boolean, reload: Boolean = true) = withContext(Dispatchers.Main) {
        val wv = getOrCreateWebView()
        _state.value = _state.value.copy(desktopMode = desktop)
        applyBrowserMode(wv, desktop)
        if (wv.parent == null) {
            ensureOffscreenMeasure(wv, desktop)
        }
        if (reload && !wv.url.isNullOrBlank()) {
            val signal = CompletableDeferred<Boolean>()
            pageLoadSignal = signal
            wv.reload()
            withTimeoutOrNull(12_000L) { signal.await() }
        }
    }

    suspend fun openUrl(rawUrl: String, desktopMode: Boolean? = null): String = withContext(Dispatchers.Main) {
        val normalized = normalizeUrl(rawUrl)
        val wv = getOrCreateWebView()
        if (desktopMode != null && desktopMode != _state.value.desktopMode) {
            _state.value = _state.value.copy(desktopMode = desktopMode)
            applyBrowserMode(wv, desktopMode)
        }
        if (wv.parent == null) {
            ensureOffscreenMeasure(wv, _state.value.desktopMode)
        }
        _state.value = _state.value.copy(activeAiStatus = "Opening $normalized")
        val signal = CompletableDeferred<Boolean>()
        pageLoadSignal = signal
        wv.loadUrl(normalized)
        withTimeoutOrNull(18_000L) { signal.await() }
        delay(650) // allow dynamic JS hydration
        "Loaded ${wv.url ?: normalized} (title: ${wv.title.orEmpty()}, mode=${if (_state.value.desktopMode) "DESKTOP" else "MOBILE"})"
    }

    suspend fun goBack(): String = withContext(Dispatchers.Main) {
        val wv = getOrCreateWebView()
        if (wv.canGoBack()) {
            wv.goBack()
            delay(800)
            "Navigated back to ${wv.url}"
        } else {
            "No previous page in history."
        }
    }

    suspend fun goForward(): String = withContext(Dispatchers.Main) {
        val wv = getOrCreateWebView()
        if (wv.canGoForward()) {
            wv.goForward()
            delay(800)
            "Navigated forward to ${wv.url}"
        } else {
            "No forward page in history."
        }
    }

    suspend fun reload() = withContext(Dispatchers.Main) {
        getOrCreateWebView().reload()
    }

    suspend fun scroll(direction: String, pixels: Int = 700): String = withContext(Dispatchers.Main) {
        val wv = getOrCreateWebView()
        val js = when (direction.lowercase()) {
            "up" -> "window.scrollBy(0, -${pixels.coerceAtLeast(100)});"
            "top" -> "window.scrollTo(0, 0);"
            "bottom" -> "window.scrollTo(0, document.body.scrollHeight);"
            else -> "window.scrollBy(0, ${pixels.coerceAtLeast(100)});"
        }
        evaluateJs(wv, js)
        delay(350)
        "Scrolled $direction on ${wv.url}"
    }

    suspend fun clickElement(elementId: Int?, matchText: String?): String = withContext(Dispatchers.Main) {
        val wv = getOrCreateWebView()
        _state.value = _state.value.copy(activeAiStatus = "Clicking element ${elementId ?: matchText}")
        val escapedText = JSONObject.quote(matchText.orEmpty())
        val js = """
            (function() {
                var el = null;
                var targetId = ${elementId ?: -1};
                if (targetId >= 0) {
                    el = document.querySelector('[data-aether-id="' + targetId + '"]');
                }
                if (!el && $escapedText.length > 0) {
                    var needle = $escapedText.toLowerCase();
                    var all = document.querySelectorAll('a, button, input[type=submit], input[type=button], [role=button], [onclick]');
                    for (var i = 0; i < all.length; i++) {
                        var txt = ((all[i].innerText || all[i].value || all[i].getAttribute('aria-label') || '') + '').trim().toLowerCase();
                        if (txt.indexOf(needle) !== -1) { el = all[i]; break; }
                    }
                }
                if (!el) return 'NOT_FOUND';
                el.scrollIntoView({behavior: 'instant', block: 'center'});
                el.click();
                return 'CLICKED: ' + ((el.innerText || el.value || el.getAttribute('aria-label') || el.tagName) + '').trim().slice(0, 80);
            })();
        """.trimIndent()
        val result = evaluateJs(wv, js)
        delay(1000)
        result
    }

    suspend fun typeIntoElement(elementId: Int?, hintText: String?, value: String, submit: Boolean): String = withContext(Dispatchers.Main) {
        val wv = getOrCreateWebView()
        _state.value = _state.value.copy(activeAiStatus = "Typing into field")
        val qHint = JSONObject.quote(hintText.orEmpty())
        val qVal = JSONObject.quote(value)
        val js = """
            (function() {
                var el = null;
                var targetId = ${elementId ?: -1};
                if (targetId >= 0) {
                    el = document.querySelector('[data-aether-id="' + targetId + '"]');
                }
                if (!el && $qHint.length > 0) {
                    var needle = $qHint.toLowerCase();
                    var inputs = document.querySelectorAll('input, textarea, [contenteditable=true]');
                    for (var i = 0; i < inputs.length; i++) {
                        var meta = ((inputs[i].placeholder || '') + ' ' + (inputs[i].name || '') + ' ' + (inputs[i].getAttribute('aria-label') || '') + ' ' + (inputs[i].id || '')).toLowerCase();
                        if (meta.indexOf(needle) !== -1) { el = inputs[i]; break; }
                    }
                }
                if (!el) {
                    el = document.querySelector('input[type=search], input[type=text], input:not([type=hidden]), textarea');
                }
                if (!el) return 'INPUT_NOT_FOUND';
                el.focus();
                var nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                if (el.tagName === 'INPUT' && nativeSetter && nativeSetter.set) {
                    nativeSetter.set.call(el, $qVal);
                } else if (el.tagName === 'TEXTAREA') {
                    el.value = $qVal;
                } else {
                    el.innerText = $qVal;
                }
                el.dispatchEvent(new Event('input', {bubbles: true}));
                el.dispatchEvent(new Event('change', {bubbles: true}));
                if (${if (submit) "true" else "false"}) {
                    if (el.form) {
                        el.form.submit();
                    } else {
                        el.dispatchEvent(new KeyboardEvent('keydown', {key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true}));
                        el.dispatchEvent(new KeyboardEvent('keyup', {key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true}));
                    }
                }
                return 'TYPED_OK';
            })();
        """.trimIndent()
        val result = evaluateJs(wv, js)
        if (submit) delay(1500) else delay(400)
        result
    }

    suspend fun runJavaScript(script: String): String = withContext(Dispatchers.Main) {
        val wv = getOrCreateWebView()
        evaluateJs(wv, script)
    }

    /**
     * Gives the AI genuine VISUAL SIGHT + DOM awareness of the browser!
     * Captures a rendered bitmap screenshot AND extracts all visible interactive elements with IDs.
     */
    suspend fun seeCurrentPage(includeScreenshot: Boolean = true): BrowserVisualObservation = withContext(Dispatchers.Main) {
        val wv = getOrCreateWebView()
        if (wv.parent == null) {
            ensureOffscreenMeasure(wv, _state.value.desktopMode)
        }
        _state.value = _state.value.copy(activeAiStatus = "Inspecting & seeing browser page")

        val rawJson = evaluateJs(wv, INSPECT_DOM_JS)
        val parsed = runCatching { JSONObject(rawJson) }.getOrDefault(JSONObject())
        val url = parsed.optString("url", wv.url.orEmpty())
        val title = parsed.optString("title", wv.title.orEmpty())
        val visibleText = parsed.optString("text", "").take(6000)
        val elements = parsed.optString("elements", "No interactive elements detected")

        var snapPath = ""
        var inlineImage: InlineImage? = null

        if (includeScreenshot) {
            val captured = captureWebViewBitmap(wv, _state.value.desktopMode)
            if (captured != null) {
                val outFile = File(snapshotsDir, "snap_${System.currentTimeMillis()}.jpg")
                val baos = ByteArrayOutputStream()
                captured.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                val jpegBytes = baos.toByteArray()
                withContext(Dispatchers.IO) { outFile.writeBytes(jpegBytes) }
                captured.recycle()

                snapPath = outFile.absolutePath
                _state.value = _state.value.copy(latestSnapshotPath = snapPath)
                inlineImage = InlineImage(
                    mimeType = "image/jpeg",
                    base64Data = Base64.encodeToString(jpegBytes, Base64.NO_WRAP),
                    label = "Browser Screenshot ($url)"
                )
            }
        }

        BrowserVisualObservation(
            url = url,
            title = title,
            desktopMode = _state.value.desktopMode,
            visibleText = visibleText,
            interactiveElementsSummary = elements,
            snapshotPath = snapPath,
            inlineImage = inlineImage
        )
    }

    private fun applyBrowserMode(wv: WebView, desktop: Boolean) {
        wv.settings.userAgentString = if (desktop) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
        wv.settings.useWideViewPort = desktop
        wv.settings.loadWithOverviewMode = desktop
        wv.setInitialScale(if (desktop) 55 else 0)
    }

    private fun ensureOffscreenMeasure(wv: WebView, desktop: Boolean) {
        val w = if (desktop) 1280 else 412
        val h = if (desktop) 900 else 820
        val wSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        wv.measure(wSpec, hSpec)
        wv.layout(0, 0, w, h)
    }

    private fun captureWebViewBitmap(wv: WebView, desktop: Boolean): Bitmap? {
        return runCatching {
            val width = wv.width.takeIf { it > 100 } ?: if (desktop) 1280 else 412
            val height = wv.height.takeIf { it > 100 } ?: if (desktop) 900 else 820
            if (wv.width <= 100 || wv.height <= 100) {
                ensureOffscreenMeasure(wv, desktop)
            }
            val raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(raw)
            wv.draw(canvas)

            // Scale down cleanly for efficient multimodal vision input
            val maxDim = 960
            if (width <= maxDim && height <= maxDim) {
                raw
            } else {
                val ratio = maxDim.toFloat() / maxOf(width, height).toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (width * ratio).toInt().coerceAtLeast(1),
                    (height * ratio).toInt().coerceAtLeast(1),
                    true
                )
                raw.recycle()
                scaled
            }
        }.getOrNull()
    }

    private suspend fun evaluateJs(wv: WebView, script: String): String {
        val deferred = CompletableDeferred<String>()
        wv.evaluateJavascript(script) { value ->
            val decoded = if (value == null || value == "null") {
                ""
            } else {
                runCatching { JSONObject("{\"v\":$value}").getString("v") }.getOrElse { value }
            }
            deferred.complete(decoded)
        }
        return withTimeoutOrNull(8_000L) { deferred.await() } ?: ""
    }

    companion object {
        private const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private const val DESKTOP_VIEWPORT_JS = """
            (function() {
                var meta = document.querySelector('meta[name=viewport]');
                if (!meta) {
                    meta = document.createElement('meta');
                    meta.name = 'viewport';
                    document.head.appendChild(meta);
                }
                meta.content = 'width=1280, initial-scale=0.55';
            })();
        """

        private const val INSPECT_DOM_JS = """
            (function() {
                var els = document.querySelectorAll('a, button, input, textarea, select, [role=button], [onclick]');
                var list = [];
                var idx = 0;
                for (var i = 0; i < els.length && idx < 45; i++) {
                    var el = els[i];
                    var rect = el.getBoundingClientRect();
                    if (rect.width < 2 || rect.height < 2) continue;
                    el.setAttribute('data-aether-id', String(idx));
                    var label = ((el.innerText || el.value || el.placeholder || el.getAttribute('aria-label') || el.name || '') + '')
                        .replace(/\s+/g, ' ').trim().slice(0, 70);
                    if (!label && el.tagName !== 'INPUT' && el.tagName !== 'TEXTAREA') continue;
                    var typeAttr = el.type ? ('[' + el.type + ']') : '';
                    var href = el.href ? (' -> ' + el.href.slice(0, 60)) : '';
                    list.push('#' + idx + ' <' + el.tagName.toLowerCase() + typeAttr + '> "' + label + '"' + href);
                    idx++;
                }
                var bodyText = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim().slice(0, 5500);
                return JSON.stringify({
                    url: window.location.href,
                    title: document.title || '',
                    text: bodyText,
                    elements: list.join('\n')
                });
            })();
        """

        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim()
            return when {
                trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
                trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
                else -> "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(trimmed, "UTF-8")
            }
        }
    }
}
