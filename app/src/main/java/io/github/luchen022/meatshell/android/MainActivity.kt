package io.github.luchen022.meatshell.android

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ShellColors = darkColorScheme(
    primary = Color(0xFF78EAC8),
    onPrimary = Color(0xFF00382B),
    secondary = Color(0xFFA8C8D7),
    background = Color(0xFF10151B),
    surface = Color(0xFF10151B),
    surfaceContainer = Color(0xFF19232C),
    surfaceContainerHigh = Color(0xFF22303A),
    onSurface = Color(0xFFDCE6ED),
    onSurfaceVariant = Color(0xFFA8BAC6),
    outline = Color(0xFF607683),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val client = ViewModelProvider(this)[ClientModel::class.java]
        setContent {
            MaterialTheme(colorScheme = ShellColors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime))) {
                        ClientScreen(client)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClientScreen(model: ClientModel) {
    val terminal = model.terminal
    if (terminal != null) {
        TerminalPane(terminal, onClose = model::disconnect)
        return
    }

    var create by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var forgetId by rememberSaveable { mutableStateOf<String?>(null) }
    val edit = model.profiles.find { it.id == editId }
    val delete = model.profiles.find { it.id == deleteId }
    val forget = model.profiles.find { it.id == forgetId }
    val canEdit = model.loaded && !model.loading

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 15.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "SSH 会话",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
            )
            Button(onClick = { create = true }, enabled = canEdit) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("新建", Modifier.padding(start = 4.dp))
            }
        }

        when {
            model.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            !model.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                OutlinedButton(onClick = model::loadProfiles) { Text("重新读取会话") }
            }
            model.profiles.isEmpty() -> Box(
                Modifier.fillMaxSize().padding(bottom = 56.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("没有已保存的会话", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "配置主机和认证信息后，点按会话即可连接。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(model.profiles, key = { it.id }) { profile ->
                    ProfileRow(
                        profile = profile,
                        onConnect = {
                            if (profile.credentials == null) editId = profile.id else model.connect(profile)
                        },
                        onEdit = { editId = profile.id },
                        onDelete = { deleteId = profile.id },
                        onForget = { forgetId = profile.id },
                    )
                }
                item { Spacer(Modifier.height(10.dp)) }
            }
        }
    }

    if (create || edit != null) {
        ProfileEditor(
            profile = edit,
            saving = model.saving,
            onDismiss = { create = false; editId = null },
            onSave = { profile, credentials ->
                model.save(profile, credentials) {
                    create = false
                    editId = null
                }
            },
        )
    }
    if (delete != null) {
        AlertDialog(
            onDismissRequest = { if (!model.saving) deleteId = null },
            title = { Text("删除会话？") },
            text = { Text(delete.name) },
            confirmButton = {
                TextButton(
                    enabled = !model.saving,
                    onClick = { model.delete(delete) { deleteId = null } },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(enabled = !model.saving, onClick = { deleteId = null }) { Text("取消") }
            },
        )
    }
    if (forget != null) {
        AlertDialog(
            onDismissRequest = { forgetId = null },
            title = { Text("清除服务器指纹？") },
            text = { Text("下次连接 ${forget.endpoint} 时需要重新核对指纹。") },
            confirmButton = {
                TextButton(onClick = { model.forget(forget) { forgetId = null } }) { Text("清除") }
            },
            dismissButton = { TextButton(onClick = { forgetId = null }) { Text("取消") } },
        )
    }
    model.storageError?.let { error ->
        AlertDialog(
            onDismissRequest = model::dismissStorageError,
            title = { Text(error) },
            confirmButton = {
                if (error == "无法读取已保存的会话") {
                    TextButton(onClick = model::loadProfiles) { Text("重试") }
                } else {
                    TextButton(onClick = model::dismissStorageError) { Text("关闭") }
                }
            },
        )
    }
}

@Composable
private fun ProfileRow(
    profile: Profile,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onForget: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable(onClick = onConnect).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(profile.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${profile.username}@${profile.endpoint}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (profile.credentials == null) {
                    Text(
                        "待配置认证",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Box(Modifier.padding(end = 4.dp)) {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "会话选项")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("编辑") }, onClick = { menuOpen = false; onEdit() })
                    DropdownMenuItem(text = { Text("清除服务器指纹") }, onClick = { menuOpen = false; onForget() })
                    DropdownMenuItem(text = { Text("删除") }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}

private val PrivateKeyMask = VisualTransformation { input ->
    val masked = buildString(input.length) {
        for (character in input.text) {
            append(if (character == '\n') '\n' else '•')
        }
    }
    TransformedText(AnnotatedString(masked), OffsetMapping.Identity)
}

@Composable
private fun ProfileEditor(
    profile: Profile?,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (Profile, CredentialInput?) -> Unit,
) {
    var name by rememberSaveable(profile?.id) { mutableStateOf(profile?.name.orEmpty()) }
    var host by rememberSaveable(profile?.id) { mutableStateOf(profile?.host.orEmpty()) }
    var port by rememberSaveable(profile?.id) { mutableStateOf(profile?.port?.toString() ?: "22") }
    var username by rememberSaveable(profile?.id) { mutableStateOf(profile?.username.orEmpty()) }
    var useKey by rememberSaveable(profile?.id) { mutableStateOf(profile?.auth == AuthMethod.PrivateKey) }
    var manualKey by rememberSaveable(profile?.id) { mutableStateOf(false) }
    var keyFile by rememberSaveable(profile?.id) { mutableStateOf<Uri?>(null) }
    var keyText by remember(profile?.id) { mutableStateOf("") }
    var password by remember(profile?.id) { mutableStateOf("") }
    var passphrase by remember(profile?.id) { mutableStateOf("") }
    var fileName by remember(keyFile) { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val keyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) keyFile = uri
    }
    LaunchedEffect(keyFile) {
        val document = keyFile ?: return@LaunchedEffect
        fileName = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.query(document, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { rows -> if (rows.moveToFirst()) rows.getString(0) else null }
            }.getOrNull()
        }
    }

    val auth = if (useKey) AuthMethod.PrivateKey else AuthMethod.Password
    val hasSavedCredentials = profile != null && profile.auth == auth && profile.credentials != null
    val keySource = when {
        !useKey -> null
        manualKey -> keyText.takeIf { it.isNotBlank() }?.let { PrivateKeySource.Text(it) }
        else -> keyFile?.let { PrivateKeySource.File(it) }
    }
    val validCredentials = hasSavedCredentials || if (useKey) keySource != null else password.isNotEmpty()
    val hostValue = host.trim().removeSurrounding("[", "]")
    val portValue = port.toIntOrNull()
    val validHost = hostValue.isNotBlank() && hostValue.none {
        it.isWhitespace() || it.isISOControl() || it in "/@?#[]"
    }
    val validUser = username.isNotBlank() && username.none { it.isWhitespace() || it.isISOControl() }
    val field = Modifier.fillMaxWidth()

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(if (profile == null) "新建会话" else "编辑会话") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(name, { name = it }, field, label = { Text("会话名称") }, singleLine = true)
                OutlinedTextField(
                    host, { host = it }, field, label = { Text("主机名或 IP 地址") },
                    singleLine = true, isError = host.isNotBlank() && !validHost,
                )
                OutlinedTextField(
                    port, { port = it }, field, label = { Text("端口") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = port.isNotBlank() && (portValue == null || portValue !in 1..65535),
                )
                OutlinedTextField(
                    username, { username = it }, field, label = { Text("用户名") },
                    singleLine = true, isError = username.isNotBlank() && !validUser,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !useKey, enabled = !saving, onClick = { useKey = false }, label = { Text("密码") })
                    FilterChip(selected = useKey, enabled = !saving, onClick = { useKey = true }, label = { Text("私钥") })
                }
                if (useKey) {
                    if (hasSavedCredentials && keySource == null) {
                        Text("已保存私钥", style = MaterialTheme.typography.labelMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !manualKey, enabled = !saving, onClick = { manualKey = false }, label = { Text("文件导入") })
                        FilterChip(selected = manualKey, enabled = !saving, onClick = { manualKey = true }, label = { Text("手动输入") })
                    }
                    if (manualKey) {
                        OutlinedTextField(
                            value = keyText,
                            onValueChange = { keyText = it },
                            modifier = field,
                            label = { Text("输入或粘贴私钥") },
                            enabled = !saving,
                            minLines = 3,
                            maxLines = 6,
                            visualTransformation = PrivateKeyMask,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        )
                    } else {
                        OutlinedButton(
                            onClick = { keyPicker.launch(arrayOf("*/*")) },
                            enabled = !saving,
                        ) {
                            Text(if (keyFile == null && !hasSavedCredentials) "选择私钥文件" else "更换私钥文件")
                        }
                        if (keyFile != null) {
                            Text(fileName ?: "已选择文件", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    val label = if (hasSavedCredentials && keySource == null) {
                        "私钥口令（留空保留）"
                    } else {
                        "私钥口令（可选）"
                    }
                    SecretField(passphrase, { passphrase = it }, label, enabled = !saving)
                } else {
                    val label = if (hasSavedCredentials) "SSH 密码（留空保留）" else "SSH 密码"
                    SecretField(password, { password = it }, label, enabled = !saving)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving && validHost && validUser && portValue != null && portValue in 1..65535 && validCredentials,
                onClick = {
                    val updated = Profile(
                        name = name.trim().ifBlank { hostValue },
                        host = hostValue,
                        port = requireNotNull(portValue),
                        username = username,
                        auth = auth,
                    )
                    val secret = if (useKey) passphrase else password
                    val input = if (secret.isNotEmpty() || keySource != null) CredentialInput(secret, keySource) else null
                    onSave(if (profile == null) updated else updated.copy(id = profile.id), input)
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun SecretField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
    )
}
