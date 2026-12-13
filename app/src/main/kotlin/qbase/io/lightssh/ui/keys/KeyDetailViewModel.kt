package qbase.io.lightssh.ui.keys

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import qbase.io.lightssh.data.HostRepository
import qbase.io.lightssh.model.SshKey
import qbase.io.lightssh.security.KeyManager

data class KeyDetailUiState(
  val loading: Boolean = true,
  val key: SshKey? = null,
  val usedByHosts: Int = 0,
  val deleted: Boolean = false,
)

class KeyDetailViewModel(
  private val keyId: String,
  private val keyManager: KeyManager,
  private val hostRepository: HostRepository,
) : ViewModel() {
  private val _uiState = MutableStateFlow(KeyDetailUiState())
  val uiState: StateFlow<KeyDetailUiState> = _uiState.asStateFlow()

  init {
    refresh()
  }

  private fun refresh() {
    viewModelScope.launch {
      val key = keyManager.get(keyId)
      _uiState.update { it.copy(loading = false, key = key, usedByHosts = hostRepository.countUsingKey(keyId)) }
    }
  }

  fun rename(name: String) {
    if (name.isBlank()) return
    viewModelScope.launch {
      keyManager.rename(keyId, name.trim())
      refresh()
    }
  }

  fun delete() {
    viewModelScope.launch {
      keyManager.delete(keyId)
      _uiState.update { it.copy(deleted = true) }
    }
  }
}
