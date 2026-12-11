package io.github.luchen022.meatshell.android

import android.util.Base64
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest

sealed interface TerminalStatus {
    data object Opening : TerminalStatus
    data object Connecting : TerminalStatus
    data object Connected : TerminalStatus
    data class VerifyHost(val fingerprint: String) : TerminalStatus
    data class HostChanged(val expected: String, val received: String) : TerminalStatus
    data class Closed(val message: String) : TerminalStatus
}

class SshTerminal(
    val profile: Profile,
    private val credentialVault: CredentialVault,
    private val trustedHosts: TrustedHosts,
    private val scope: CoroutineScope,
) {
    private data class Size(val columns: Int, val rows: Int, val width: Int, val height: Int)

    private sealed interface Input {
        data class Bytes(val bytes: ByteArray) : Input
        data class Resize(val size: Size) : Input
    }

    private var worker: Job? = null
    private var disposed = false
    private val input = Channel<Input>(128)
    val output = Channel<ByteArray>(8)

    @Volatile
    private var trustReply: CompletableDeferred<Boolean>? = null

    private val mutableStatus = MutableStateFlow<TerminalStatus>(TerminalStatus.Opening)
    val status: StateFlow<TerminalStatus> = mutableStatus

    fun resize(columns: Int, rows: Int, width: Int, height: Int) {
        if (disposed) return
        val size = Size(columns.coerceIn(2, 1000), rows.coerceIn(1, 1000), width, height)
        if (worker == null) {
            mutableStatus.value = TerminalStatus.Connecting
            worker = scope.launch(Dispatchers.IO) { connect(size) }
        } else if (worker?.isActive == true) {
            enqueue(Input.Resize(size))
        }
    }

    fun sendLine(command: String): Boolean = send((command + "\r").encodeToByteArray())

    fun send(bytes: ByteArray): Boolean {
        if (mutableStatus.value != TerminalStatus.Connected || bytes.isEmpty()) return false
        return enqueue(Input.Bytes(bytes))
    }

    private fun enqueue(event: Input): Boolean {
        if (input.trySend(event).isSuccess) return true
        if (worker?.isActive == true) fail("终端输入积压，请重新连接")
        return false
    }

    fun verifyHost(accepted: Boolean) {
        trustReply?.complete(accepted)
    }

    fun fail(message: String) {
        close()
        mutableStatus.value = TerminalStatus.Closed(message)
    }

    fun close() {
        disposed = true
        trustReply?.complete(false)
        worker?.cancel()
        input.close()
        output.close()
    }

    private suspend fun connect(size: Size) {
        val client = JSch().apply { hostKeyRepository = HostVerification() }
        try {
            val session = client.getSession(profile.username, profile.host, profile.port)
            try {
                session.setConfig("StrictHostKeyChecking", "yes")
                session.setServerAliveInterval(30_000)
                session.setServerAliveCountMax(3)
                runInterruptible {
                    credentialVault.open(profile).use { credentials ->
                        if (profile.auth == AuthMethod.Password) {
                            session.setConfig("PreferredAuthentications", "password")
                            session.setPassword(credentials.secret)
                        } else {
                            session.setConfig("PreferredAuthentications", "publickey")
                            credentials.addIdentity(client)
                        }
                        session.connect(15_000)
                    }
                }
                val channel = session.openChannel("shell") as ChannelShell
                try {
                    channel.setPtyType("xterm-256color", size.columns, size.rows, size.width, size.height)
                    val remoteOutput = channel.inputStream
                    val remoteInput = channel.outputStream
                    runInterruptible { channel.connect(15_000) }
                    mutableStatus.value = TerminalStatus.Connected

                    coroutineScope {
                        val writer = launch {
                            for (event in input) {
                                runInterruptible {
                                    when (event) {
                                        is Input.Bytes -> {
                                            remoteInput.write(event.bytes)
                                            remoteInput.flush()
                                        }
                                        is Input.Resize -> with(event.size) {
                                            channel.setPtySize(columns, rows, width, height)
                                        }
                                    }
                                }
                            }
                        }

                        try {
                            val buffer = ByteArray(8192)
                            while (isActive) {
                                val count = runInterruptible { remoteOutput.read(buffer) }
                                if (count == -1) break
                                if (count > 0) output.send(buffer.copyOf(count))
                            }
                        } finally {
                            writer.cancel()
                            channel.disconnect()
                        }
                    }
                    mutableStatus.value = TerminalStatus.Closed("远端已结束会话")
                } finally {
                    channel.disconnect()
                }
            } finally {
                session.disconnect()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            when (mutableStatus.value) {
                is TerminalStatus.HostChanged, is TerminalStatus.Closed -> Unit
                else -> mutableStatus.value = TerminalStatus.Closed(error.localizedMessage ?: "SSH 连接失败")
            }
        } finally {
            client.removeAllIdentity()
            output.close()
            input.close()
        }
    }

    private inner class HostVerification : HostKeyRepository {
        override fun check(host: String, key: ByteArray): Int {
            val fingerprint = "SHA256:" + Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(key),
                Base64.NO_WRAP or Base64.NO_PADDING,
            )
            val expected = trustedHosts.fingerprint(profile.endpoint)
            if (expected == fingerprint) return HostKeyRepository.OK
            if (expected != null) {
                mutableStatus.value = TerminalStatus.HostChanged(expected, fingerprint)
                return HostKeyRepository.CHANGED
            }

            // JSch checks the host key synchronously before it can start authentication.
            val reply = CompletableDeferred<Boolean>()
            trustReply = reply
            val accepted = try {
                mutableStatus.value = TerminalStatus.VerifyHost(fingerprint)
                runBlocking { withTimeoutOrNull(90_000) { reply.await() } }
            } finally {
                trustReply = null
            }
            if (accepted != true) {
                mutableStatus.value = TerminalStatus.Closed(
                    if (accepted == false) "已拒绝该服务器指纹" else "确认服务器指纹超时",
                )
                return HostKeyRepository.NOT_INCLUDED
            }
            if (!trustedHosts.remember(profile.endpoint, fingerprint)) {
                mutableStatus.value = TerminalStatus.Closed("无法保存服务器指纹")
                return HostKeyRepository.NOT_INCLUDED
            }
            mutableStatus.value = TerminalStatus.Connecting
            return HostKeyRepository.OK
        }

        override fun getKnownHostsRepositoryID(): String = "Android trusted hosts"
        override fun getHostKey(): Array<HostKey> = emptyArray()
        override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit
        override fun remove(host: String?, type: String?) = Unit
        override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
    }
}
