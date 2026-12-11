package io.github.luchen022.meatshell.android

import android.content.ContentResolver
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import java.io.IOException
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KeystoreProvider = "AndroidKeyStore"
private const val CredentialKeyAlias = "meatshell-ssh-credentials-v1"
private const val CipherMode = "AES/GCM/NoPadding"
private const val IvBytes = 12
private const val TagBits = 128
private const val MaxPrivateKeyBytes = 256 * 1024
private val CredentialKeyLock = Any()

sealed interface PrivateKeySource {
    class File(val uri: Uri) : PrivateKeySource
    class Text(val content: String) : PrivateKeySource
}

class CredentialInput(val secret: String, val keySource: PrivateKeySource? = null)

class CredentialException(message: String, cause: Exception? = null) : Exception(message, cause)

class Credentials(val secret: ByteArray, val privateKey: ByteArray? = null) : AutoCloseable {
    fun addIdentity(client: JSch) {
        val key = requireNotNull(privateKey)
        client.addIdentity("saved-private-key", key, null, secret.takeIf { it.isNotEmpty() })
    }

    override fun close() {
        secret.fill(0)
        privateKey?.fill(0)
    }
}

class CredentialVault(private val resolver: ContentResolver) {
    fun seal(profile: Profile, input: CredentialInput, previous: Profile?): String {
        val key = if (profile.auth == AuthMethod.PrivateKey) {
            when (val source = input.keySource) {
                is PrivateKeySource.File -> readKeyFile(source.uri)
                is PrivateKeySource.Text -> (source.content.trim().replace("\r\n", "\n") + "\n").encodeToByteArray()
                null -> {
                    val saved = previous?.takeIf { it.auth == AuthMethod.PrivateKey && it.credentials != null }
                        ?: throw CredentialException("请选择私钥文件或输入私钥")
                    open(saved).use { requireNotNull(it.privateKey).copyOf() }
                }
            }
        } else {
            null
        }

        return Credentials(input.secret.encodeToByteArray(), key).use { credentials ->
            if (key != null) {
                if (key.isEmpty()) throw CredentialException("私钥文件为空")
                if (key.size > MaxPrivateKeyBytes) throw CredentialException("私钥超过 256 KiB")
                validatePrivateKey(credentials)
            } else if (credentials.secret.isEmpty()) {
                throw CredentialException("请填写 SSH 密码")
            }
            encrypt(profile, credentials)
        }
    }

    fun open(profile: Profile): Credentials {
        try {
            val encoded = requireNotNull(profile.credentials)
            val payload = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(CipherMode)
            cipher.init(
                Cipher.DECRYPT_MODE, storageKey(createIfMissing = false), GCMParameterSpec(TagBits, payload, 0, IvBytes),
            )
            cipher.updateAAD(credentialContext(profile))
            val plaintext = cipher.doFinal(payload, IvBytes, payload.size - IvBytes)
            try {
                val buffer = ByteBuffer.wrap(plaintext)
                val secretLength = buffer.int
                check(secretLength in 0..buffer.remaining())
                val keyLength = buffer.remaining() - secretLength
                check(
                    if (profile.auth == AuthMethod.PrivateKey) keyLength in 1..MaxPrivateKeyBytes
                    else secretLength > 0 && keyLength == 0,
                )
                val secret = ByteArray(secretLength).also { buffer.get(it) }
                val key = if (keyLength == 0) null else ByteArray(keyLength).also { buffer.get(it) }
                return Credentials(secret, key)
            } finally {
                plaintext.fill(0)
            }
        } catch (failure: Exception) {
            throw CredentialException("无法读取已保存的认证信息，请编辑会话重新设置", failure)
        }
    }

    private fun encrypt(profile: Profile, credentials: Credentials): String {
        val secret = credentials.secret
        val key = credentials.privateKey
        val plaintext = ByteBuffer.allocate(Int.SIZE_BYTES + secret.size + (key?.size ?: 0))
            .putInt(secret.size)
            .put(secret)
            .apply { key?.let { put(it) } }
            .array()
        try {
            val cipher = Cipher.getInstance(CipherMode)
            cipher.init(Cipher.ENCRYPT_MODE, storageKey(createIfMissing = true))
            cipher.updateAAD(credentialContext(profile))
            check(cipher.iv.size == IvBytes)
            return Base64.encodeToString(cipher.iv + cipher.doFinal(plaintext), Base64.NO_WRAP)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun credentialContext(profile: Profile): ByteArray =
        "${profile.id}:${profile.auth.name}".encodeToByteArray()

    private fun storageKey(createIfMissing: Boolean): SecretKey = synchronized(CredentialKeyLock) {
        val keystore = KeyStore.getInstance(KeystoreProvider).apply { load(null) }
        val existing = keystore.getKey(CredentialKeyAlias, null)
        if (existing is SecretKey) return@synchronized existing
        check(existing == null && createIfMissing)

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KeystoreProvider)
        generator.init(
            KeyGenParameterSpec.Builder(
                CredentialKeyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generator.generateKey()
    }

    private fun readKeyFile(uri: Uri): ByteArray {
        val buffer = ByteArray(MaxPrivateKeyBytes + 1)
        try {
            val stream = resolver.openInputStream(uri) ?: throw CredentialException("无法读取私钥文件")
            var size = 0
            stream.use {
                while (size < buffer.size) {
                    val count = it.read(buffer, size, buffer.size - size)
                    if (count == -1) break
                    size += count
                }
            }
            if (size > MaxPrivateKeyBytes) throw CredentialException("私钥超过 256 KiB")
            return buffer.copyOf(size)
        } catch (error: IOException) {
            throw CredentialException("无法读取私钥文件，请重新选择", error)
        } catch (error: SecurityException) {
            throw CredentialException("没有权限读取私钥文件，请重新选择", error)
        } finally {
            buffer.fill(0)
        }
    }

    private fun validatePrivateKey(credentials: Credentials) {
        val client = JSch()
        val key = requireNotNull(credentials.privateKey)
        try {
            Credentials(credentials.secret.copyOf(), key.copyOf()).use { it.addIdentity(client) }
            if (client.identityRepository.identities.any { it.isEncrypted }) {
                throw CredentialException("此私钥需要口令")
            }
        } catch (failure: JSchException) {
            throw CredentialException("无法使用私钥，请检查私钥格式和口令", failure)
        } finally {
            client.removeAllIdentity()
        }
    }
}
