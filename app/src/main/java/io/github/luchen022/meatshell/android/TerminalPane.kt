package io.github.luchen022.meatshell.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.math.roundToInt

private const val TerminalDomain = "appassets.androidplatform.net"
private const val TerminalPath = "/assets/terminal/"
private const val TerminalPage = "https://$TerminalDomain${TerminalPath}index.html"
private const val DefaultFontSize = 13
private const val MinFontSize = 8
private const val MaxFontSize = 32

private fun isTerminalAsset(url: Uri): Boolean =
    url.scheme == "https" && url.host == TerminalDomain && url.path?.startsWith(TerminalPath) == true

private data class TerminalKey(val title: String, val browserKey: String)
private val terminalKeys = listOf(
    TerminalKey("Ctrl", "Control"),
    TerminalKey("Esc", "Escape"),
    TerminalKey("Tab", "Tab"),
    TerminalKey("↑", "ArrowUp"),
    TerminalKey("↓", "ArrowDown"),
    TerminalKey("←", "ArrowLeft"),
    TerminalKey("→", "ArrowRight"),
)
private val extraTerminalKeys = listOf(
    TerminalKey("Home", "Home"),
    TerminalKey("End", "End"),
    TerminalKey("PgUp", "PageUp"),
    TerminalKey("PgDn", "PageDown"),
    TerminalKey("Del", "Delete"),
)

@Composable
fun TerminalPane(connection: SshTerminal, onClose: () -> Unit) {
    val status by connection.status.collectAsState()
    var browser by remember(connection) { mutableStateOf<TerminalBrowser?>(null) }
    var control by remember(connection) { mutableStateOf(false) }
    var confirmClose by remember(connection) { mutableStateOf(false) }
    var hasOutput by remember(connection) { mutableStateOf(false) }
    var command by remember(connection) { mutableStateOf(TextFieldValue()) }
    var paneHeight by remember(connection) { mutableStateOf(0) }
    val showQuickKeys = paneHeight >= with(LocalDensity.current) { 240.dp.roundToPx() }
    val focusManager = LocalFocusManager.current
    val active = status == TerminalStatus.Connected
    val requestClose = {
        if (active) confirmClose = true else onClose()
    }

    BackHandler(onBack = requestClose)

    Column(Modifier.fillMaxSize().onSizeChanged { paneHeight = it.height }) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = requestClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回会话")
                }
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(connection.profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        connection.profile.endpoint,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = {
                        focusManager.clearFocus()
                        browser?.showKeyboard()
                    },
                    enabled = active,
                ) {
                    Text("终端键盘")
                }
                if (active) {
                    ExtraTerminalKeys(includeCommon = !showQuickKeys) { key -> browser?.sendKey(key) }
                }
            }
        }
        val notice = when (val state = status) {
            TerminalStatus.Opening -> "正在加载终端"
            TerminalStatus.Connecting -> "正在连接"
            TerminalStatus.Connected -> if (hasOutput) null else "已连接，等待服务器输出"
            is TerminalStatus.VerifyHost -> "等待确认服务器指纹"
            is TerminalStatus.HostChanged -> "服务器指纹已变化，连接已中止"
            is TerminalStatus.Closed -> state.message
        }
        if (notice != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    notice,
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { context ->
                TerminalBrowser(context, connection) { armed -> control = armed }.also {
                    browser = it
                }
            },
            onRelease = { it.release() },
        )
        if (active && showQuickKeys) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (key in terminalKeys) {
                        if (key.browserKey == "Control" && control) {
                            FilledTonalButton(
                                onClick = { browser?.sendKey(key.browserKey) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text(key.title, maxLines = 1)
                            }
                        } else {
                            TextButton(
                                onClick = { browser?.sendKey(key.browserKey) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text(key.title, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        if (active || command.text.isNotEmpty()) {
            TerminalCommandInput(
                command = command,
                enabled = active,
                onCommandChange = { command = it },
                onSend = {
                    if (connection.sendLine(command.text)) command = TextFieldValue()
                },
            )
        }
    }

    LaunchedEffect(browser, active) {
        browser?.setInputEnabled(active)
    }
    LaunchedEffect(browser) {
        val terminal = browser ?: return@LaunchedEffect
        for (chunk in connection.output) {
            if (!terminal.write(chunk)) break
            hasOutput = true
        }
    }

    LaunchedEffect(connection) {
        delay(15_000)
        if (connection.status.value == TerminalStatus.Opening) {
            connection.fail(browser?.startupTimeoutMessage() ?: "终端视图创建超时，尚未连接 SSH")
        }
    }

    when (val state = status) {
        is TerminalStatus.VerifyHost -> AlertDialog(
            onDismissRequest = { connection.verifyHost(false) },
            title = { Text("确认服务器指纹") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("首次连接 ${connection.profile.endpoint}。请与服务器提供的指纹核对。")
                    Fingerprint(state.fingerprint)
                }
            },
            confirmButton = {
                Button(onClick = { connection.verifyHost(true) }) { Text("信任并连接") }
            },
            dismissButton = {
                TextButton(onClick = { connection.verifyHost(false) }) { Text("拒绝") }
            },
        )
        is TerminalStatus.HostChanged -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text("服务器指纹已变化") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("已保存")
                    Fingerprint(state.expected)
                    Text("本次收到")
                    Fingerprint(state.received)
                }
            },
            confirmButton = { TextButton(onClick = onClose) { Text("返回会话") } },
        )
        else -> Unit
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("断开 SSH 会话？") },
            confirmButton = { Button(onClick = onClose) { Text("断开") } },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("继续连接") } },
        )
    }
}

@Composable
private fun TerminalCommandInput(
    command: TextFieldValue,
    enabled: Boolean,
    onCommandChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = command,
                onValueChange = { input ->
                    val singleLine = input.text.replace('\r', ' ').replace('\n', ' ')
                    onCommandChange(if (input.text == singleLine) input else input.copy(text = singleLine))
                },
                modifier = Modifier.weight(1f).onPreviewKeyEvent { event ->
                    val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                    if (enabled && enter && event.type == KeyEventType.KeyDown && command.composition == null) {
                        if (event.nativeKeyEvent.repeatCount == 0) onSend()
                        true
                    } else {
                        false
                    }
                },
                readOnly = !enabled,
                singleLine = true,
                placeholder = { Text("输入命令") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSend = { if (enabled) onSend() }),
            )
            TextButton(onClick = onSend, enabled = enabled) { Text("发送") }
        }
    }
}

@Composable
private fun ExtraTerminalKeys(includeCommon: Boolean, onKey: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = "更多终端按键")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val keys = if (includeCommon) terminalKeys + extraTerminalKeys else extraTerminalKeys
            for (key in keys) {
                DropdownMenuItem(
                    text = { Text(key.title) },
                    onClick = {
                        expanded = false
                        onKey(key.browserKey)
                    },
                )
            }
        }
    }
}

@Composable
private fun Fingerprint(value: String) {
    Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
}

@SuppressLint("SetJavaScriptEnabled")
private class TerminalBrowser(
    context: Context,
    private val connection: SshTerminal,
    private val onControlChanged: (Boolean) -> Unit,
) : WebView(context) {
    private var renderAcknowledgment: CompletableDeferred<Unit>? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var navigationStarted = false
    private var initializationRequested = false
    private var terminalReady = false
    private var released = false
    private val terminalSettings = context.getSharedPreferences("terminal_settings", Context.MODE_PRIVATE)
    private var fontSize = terminalSettings.getInt("font_size", DefaultFontSize).coerceIn(MinFontSize, MaxFontSize)
    private var savedFontSize = fontSize
    private var scaledFontSize = fontSize.toFloat()
    private var handlingPinch = false
    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            scaledFontSize = fontSize.toFloat()
            return terminalReady
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val factor = detector.scaleFactor
            if (!factor.isFinite() || factor <= 0f) return false
            scaledFontSize = (scaledFontSize * factor).coerceIn(MinFontSize.toFloat(), MaxFontSize.toFloat())
            val newSize = scaledFontSize.roundToInt()
            if (newSize != fontSize) {
                fontSize = newSize
                setTerminalFont(preview = true)
            }
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            setTerminalFont(preview = false)
            if (fontSize != savedFontSize) {
                terminalSettings.edit().putInt("font_size", fontSize).apply()
                savedFontSize = fontSize
            }
        }
    }).apply {
        isQuickScaleEnabled = false
        isStylusScaleEnabled = false
    }
    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    init {
        setBackgroundColor(Color.rgb(13, 17, 23))
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        settings.setSupportZoom(false)
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.setSupportMultipleWindows(false)
        addJavascriptInterface(Bridge(), "TerminalBridge")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                if (isTerminalAsset(request.url)) {
                    assetLoader.shouldInterceptRequest(request.url)?.let { return it }
                    return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), null)
                }
                return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (url == TerminalPage) initializeTerminal()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (isTerminalAsset(request.url)) {
                    failStartup("无法加载终端资源 ${request.url.lastPathSegment}（错误 ${error.errorCode}）")
                }
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: WebResourceResponse,
            ) {
                if (isTerminalAsset(request.url)) {
                    failStartup("无法加载终端资源 ${request.url.lastPathSegment}（HTTP ${errorResponse.statusCode}）")
                }
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!released && !navigationStarted) {
            navigationStarted = true
            loadUrl(TerminalPage)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0 && terminalReady) {
            post {
                if (!released) evaluateJavascript("window.sshTerminal.fitToViewport()", null)
            }
        }
    }

    override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
        super.onScrollChanged(left, top, oldLeft, oldTop)
        if (left != 0) scrollTo(0, top)
    }

    private fun initializeTerminal() {
        if (!navigationStarted || released || initializationRequested) return
        if (connection.status.value != TerminalStatus.Opening) return
        initializationRequested = true
        evaluateJavascript(
            """
            (function () {
              if (typeof window.initializeSshTerminal !== "function") return { error: "无法执行终端脚本" };
              if (typeof window.TerminalBridge === "undefined") return { error: "终端无法与应用通信" };
              try {
                return window.initializeSshTerminal($fontSize);
              } catch (error) {
                return { error: error.message || String(error) };
              }
            })()
            """.trimIndent(),
        ) { result ->
            if (released || connection.status.value != TerminalStatus.Opening) return@evaluateJavascript
            val response = runCatching { JSONObject(result.orEmpty()) }.getOrNull()
            if (response == null) {
                failStartup("终端页面未返回初始化结果")
                return@evaluateJavascript
            }
            val error = response.optString("error")
            if (error.isNotEmpty()) {
                failStartup("终端初始化失败：$error")
                return@evaluateJavascript
            }
            val columns = response.optInt("columns")
            val rows = response.optInt("rows")
            if (columns < 2 || rows < 1) {
                failStartup("终端未返回有效的行列数")
                return@evaluateJavascript
            }
            terminalReady = true
            connection.resize(columns, rows, response.optInt("width"), response.optInt("height"))
            evaluateJavascript("window.sshTerminal.observeSize()", null)
        }
    }

    fun startupTimeoutMessage(): String = when {
        !navigationStarted -> "终端视图挂载超时，尚未连接 SSH"
        !initializationRequested -> "本地终端资源加载超时，尚未连接 SSH"
        else -> "终端脚本初始化超时，尚未连接 SSH"
    }

    private fun failStartup(message: String) {
        if (!released && connection.status.value == TerminalStatus.Opening) connection.fail(message)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_POINTER_DOWN && !handlingPinch) {
            handlingPinch = true
            parent?.requestDisallowInterceptTouchEvent(true)
            val cancel = MotionEvent.obtain(event)
            try {
                cancel.action = MotionEvent.ACTION_CANCEL
                super.onTouchEvent(cancel)
            } finally {
                cancel.recycle()
            }
        }

        scaleDetector.onTouchEvent(event)
        if (!handlingPinch) return super.onTouchEvent(event)

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            handlingPinch = false
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }

    private fun setTerminalFont(preview: Boolean) {
        evaluateJavascript("window.sshTerminal && window.sshTerminal.setFontSize($fontSize, $preview)", null)
    }

    fun showKeyboard() {
        requestFocus()
        evaluateJavascript("window.sshTerminal && window.sshTerminal.focus()") {
            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun sendKey(name: String) {
        evaluateJavascript("window.sshTerminal && window.sshTerminal.key(${JSONObject.quote(name)})", null)
    }

    fun setInputEnabled(enabled: Boolean) {
        evaluateJavascript("window.sshTerminal && window.sshTerminal.setEnabled($enabled)", null)
    }

    suspend fun write(chunk: ByteArray): Boolean {
        val acknowledgment = CompletableDeferred<Unit>()
        renderAcknowledgment = acknowledgment
        try {
            val encoded = Base64.encodeToString(chunk, Base64.NO_WRAP)
            evaluateJavascript("window.sshTerminal.write(${JSONObject.quote(encoded)})", null)
            if (withTimeoutOrNull(15_000) { acknowledgment.await() } == null) {
                connection.fail("终端渲染超时")
                return false
            }
            return true
        } finally {
            renderAcknowledgment = null
        }
    }

    fun release() {
        released = true
        mainHandler.removeCallbacksAndMessages(null)
        renderAcknowledgment?.cancel()
        removeJavascriptInterface("TerminalBridge")
        destroy()
    }

    inner class Bridge {
        @JavascriptInterface
        fun pageReady() {
            mainHandler.post { initializeTerminal() }
        }

        @JavascriptInterface
        fun input(data: String) {
            post { connection.send(data.toByteArray()) }
        }

        @JavascriptInterface
        fun binaryInput(data: String) {
            post { connection.send(Base64.decode(data, Base64.DEFAULT)) }
        }

        @JavascriptInterface
        fun resize(columns: Int, rows: Int, width: Int, height: Int) {
            post { connection.resize(columns, rows, width, height) }
        }

        @JavascriptInterface
        fun controlChanged(enabled: Boolean) {
            post { onControlChanged(enabled) }
        }

        @JavascriptInterface
        fun rendered() {
            post { renderAcknowledgment?.complete(Unit) }
        }
    }
}
