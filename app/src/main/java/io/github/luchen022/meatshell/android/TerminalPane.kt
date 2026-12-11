package io.github.luchen022.meatshell.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.util.Base64
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

private const val TerminalPage = "https://appassets.androidplatform.net/assets/terminal/index.html"

private data class TerminalKey(val title: String, val browserKey: String)
private val terminalKeys = listOf(
    TerminalKey("Ctrl", "Control"),
    TerminalKey("Esc", "Escape"),
    TerminalKey("Tab", "Tab"),
    TerminalKey("↑", "ArrowUp"),
    TerminalKey("↓", "ArrowDown"),
    TerminalKey("←", "ArrowLeft"),
    TerminalKey("→", "ArrowRight"),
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
    val active = status == TerminalStatus.Connected
    val requestClose = {
        if (active) confirmClose = true else onClose()
    }

    BackHandler(onBack = requestClose)

    Column(Modifier.fillMaxSize()) {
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
                    )
                }
                TextButton(onClick = { browser?.showKeyboard() }, enabled = active) {
                    Text("键盘")
                }
            }
        }
        val notice = when (val state = status) {
            TerminalStatus.Opening -> "正在加载终端"
            TerminalStatus.Connecting -> "正在连接"
            TerminalStatus.Connected -> null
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
                    it.loadUrl(TerminalPage)
                }
            },
            onRelease = { it.release() },
        )
        if (active) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (key in terminalKeys) {
                        if (key.browserKey == "Control" && control) {
                            FilledTonalButton(onClick = { browser?.sendKey(key.browserKey) }) {
                                Text(key.title)
                            }
                        } else {
                            TextButton(onClick = { browser?.sendKey(key.browserKey) }) {
                                Text(key.title)
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(browser, active) {
        browser?.setInputEnabled(active)
    }
    LaunchedEffect(browser) {
        val terminal = browser ?: return@LaunchedEffect
        for (chunk in connection.output) {
            if (!terminal.write(chunk)) break
        }
    }

    LaunchedEffect(connection) {
        delay(15_000)
        if (connection.status.value == TerminalStatus.Opening) {
            connection.fail("终端初始化超时，请检查 Android System WebView")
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
    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/terminal/") { path ->
            WebViewAssetLoader.AssetsPathHandler(context).handle("terminal/$path")
        }
        .build()

    init {
        setBackgroundColor(Color.rgb(13, 17, 23))
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.setSupportMultipleWindows(false)
        addJavascriptInterface(Bridge(), "TerminalBridge")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                assetLoader.shouldInterceptRequest(request.url)
                    ?: WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) connection.fail("无法加载终端")
            }
        }
    }

    fun showKeyboard() {
        requestFocus()
        evaluateJavascript("window.sshTerminal?.focus()") {
            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun sendKey(name: String) {
        evaluateJavascript("window.sshTerminal?.key(${JSONObject.quote(name)})", null)
    }

    fun setInputEnabled(enabled: Boolean) {
        evaluateJavascript("window.sshTerminal?.setEnabled($enabled)", null)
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
        renderAcknowledgment?.cancel()
        removeJavascriptInterface("TerminalBridge")
        destroy()
    }

    inner class Bridge {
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
