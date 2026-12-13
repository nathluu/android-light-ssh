package qbase.io.lightssh.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import qbase.io.lightssh.data.HostRepository
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.ui.main.MainScreenUiState.Success
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class MainScreenViewModel(hostRepository: HostRepository) : ViewModel() {
  val uiState: StateFlow<MainScreenUiState> =
    hostRepository.hosts
      .map<List<HostProfile>, MainScreenUiState>(::Success)
      .catch { emit(MainScreenUiState.Error(it)) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MainScreenUiState.Loading)
}

sealed interface MainScreenUiState {
  data object Loading : MainScreenUiState

  data class Error(val throwable: Throwable) : MainScreenUiState

  data class Success(val hosts: List<HostProfile>) : MainScreenUiState
}
