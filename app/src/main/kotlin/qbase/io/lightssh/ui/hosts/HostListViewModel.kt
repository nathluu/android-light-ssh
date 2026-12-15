package qbase.io.lightssh.ui.hosts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import qbase.io.lightssh.data.HostRepository
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.security.PasswordStore
import qbase.io.lightssh.logging.AppLog

sealed interface HostListUiState {
  data object Loading : HostListUiState

  data class Loaded(val hosts: List<HostProfile>) : HostListUiState

  data class Error(val throwable: Throwable) : HostListUiState
}

class HostListViewModel(private val hostRepository: HostRepository, private val passwordStore: PasswordStore) : ViewModel() {
  val uiState: StateFlow<HostListUiState> =
    hostRepository.hosts
      .map<List<HostProfile>, HostListUiState> { HostListUiState.Loaded(it) }
      .catch {
        AppLog.e("hosts", "Could not load hosts", it)
        emit(HostListUiState.Error(it))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HostListUiState.Loading)

  fun delete(id: String) {
    viewModelScope.launch {
      hostRepository.delete(id)
      passwordStore.delete(id)
    }
  }
}
