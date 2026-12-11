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

    fun save(profile: Profile, onSaved: () -> Unit) {
        val existing = profiles.indexOfFirst { it.id == profile.id }
        val updated = profiles.toMutableList()
        if (existing == -1) updated.add(0, profile) else updated[existing] = profile
        changeProfiles(updated, onSaved)
    }

    fun delete(profile: Profile, onDeleted: () -> Unit) {
        changeProfiles(profiles.filterNot { it.id == profile.id }, onDeleted)
    }

    private fun changeProfiles(next: List<Profile>, onSaved: () -> Unit) {
        if (saving || loading || !loaded) return
        saving = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { store.save(next) }
                profiles = next
                onSaved()
            } catch (cancelled: CancellationException) {
                throw cancelled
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

    fun connect(profile: Profile, credentials: Credentials) {
        disconnect()
        terminal = SshTerminal(
            profile, credentials, getApplication<Application>().contentResolver, trustedHosts,
            viewModelScope,
        )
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
