package io.github.luchen022.meatshell.android

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ClientModel(application: Application) : AndroidViewModel(application) {
    private val store = ProfileStore(application)
    private val credentialVault = CredentialVault(application.contentResolver)
    val trustedHosts = TrustedHosts(application)
    var profiles by mutableStateOf<List<Profile>>(emptyList())
        private set
    var terminal by mutableStateOf<SshTerminal?>(null)
        private set
    var storageError by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var loaded by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    private var loadJob: Job? = null

    init {
        loadProfiles()
    }

    fun loadProfiles() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            loading = true
            storageError = null
            try {
                profiles = withContext(Dispatchers.IO) { store.load() }
                loaded = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                storageError = "无法读取已保存的会话"
            } finally {
                loading = false
            }
        }
    }

    fun save(profile: Profile, input: CredentialInput?, onSaved: () -> Unit) {
        changeProfiles(onSaved) { current ->
            val index = current.indexOfFirst { it.id == profile.id }
            val previous = current.getOrNull(index)
            val encrypted = if (input != null) {
                credentialVault.seal(profile, input, previous)
            } else {
                previous?.takeIf { it.auth == profile.auth }?.credentials
                    ?: throw CredentialException("请设置会话的认证信息")
            }
            val updated = profile.copy(credentials = encrypted)
            current.toMutableList().apply {
                if (index == -1) add(0, updated) else this[index] = updated
            }
        }
    }

    fun delete(profile: Profile, onDeleted: () -> Unit) {
        changeProfiles(onDeleted) { current -> current.filterNot { it.id == profile.id } }
    }

    private fun changeProfiles(onSaved: () -> Unit, change: (List<Profile>) -> List<Profile>) {
        if (saving || loading || !loaded) return
        saving = true
        viewModelScope.launch {
            try {
                profiles = withContext(Dispatchers.IO) { store.update(change) }
                onSaved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: CredentialException) {
                storageError = failure.message
            } catch (_: Exception) {
                storageError = "无法保存会话更改"
            } finally {
                saving = false
            }
        }
    }

    fun dismissStorageError() {
        storageError = null
    }

    fun forget(profile: Profile, onForgotten: () -> Unit) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { trustedHosts.forget(profile.endpoint) }
            if (removed) onForgotten() else storageError = "无法清除服务器指纹"
        }
    }

    fun connect(profile: Profile) {
        disconnect()
        terminal = SshTerminal(profile, credentialVault, trustedHosts, viewModelScope)
    }

    fun disconnect() {
        terminal?.close()
        terminal = null
    }

    override fun onCleared() {
        disconnect()
        super.onCleared()
    }
}
