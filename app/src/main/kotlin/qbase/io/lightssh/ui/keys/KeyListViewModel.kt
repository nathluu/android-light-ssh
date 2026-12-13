package qbase.io.lightssh.ui.keys

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import qbase.io.lightssh.model.KeyType
import qbase.io.lightssh.model.SshKey
import qbase.io.lightssh.security.KeyImportException
import qbase.io.lightssh.security.KeyManager

/** State of the import dialog. [keyBytes] is held only while the dialog is open and wiped afterwards. */
data class ImportRequest(
  val name: String,
  val keyBytes: ByteArray,
  val needsPassphrase: Boolean = false,
  val error: ImportError? = null,
) {
  override fun equals(other: Any?) = this === other

  override fun hashCode() = System.identityHashCode(this)
}

enum class ImportError { UNRECOGNIZED, WRONG_PASSPHRASE, UNSUPPORTED, FAILED }

data class KeyListUiState(
  val keys: List<SshKey>? = null,
  val busy: Boolean = false,
  val import: ImportRequest? = null,
  val generateFailed: Boolean = false,
)

class KeyListViewModel(private val keyManager: KeyManager) : ViewModel() {
  private val local = MutableStateFlow(KeyListUiState())
  val uiState: StateFlow<KeyListUiState> = local.asStateFlow()

  val keys: StateFlow<List<SshKey>?> = keyManager.keys.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  fun generate(name: String, type: KeyType, bits: Int?) {
    local.update { it.copy(busy = true, generateFailed = false) }
    viewModelScope.launch {
      val ok = runCatching { keyManager.generate(name.trim().ifEmpty { defaultName(type) }, type, bits) }.isSuccess
      local.update { it.copy(busy = false, generateFailed = !ok) }
    }
  }

  /** Starts an import; the dialog then collects a name and (if needed) a passphrase. */
  fun beginImport(keyBytes: ByteArray, suggestedName: String) {
    clearImport()
    local.update { it.copy(import = ImportRequest(name = suggestedName, keyBytes = keyBytes)) }
  }

  fun confirmImport(name: String, passphrase: CharArray?, keepPassphrase: Boolean) {
    val request = local.value.import ?: return
    local.update { it.copy(busy = true) }
    viewModelScope.launch {
      val result = runCatching { keyManager.import(name.trim().ifEmpty { "Imported key" }, request.keyBytes, passphrase, keepPassphrase) }
      passphrase?.fill('\u0000')
      val error = result.exceptionOrNull()
      if (error == null) {
        clearImport()
        local.update { it.copy(busy = false) }
      } else {
        val next =
          when (error) {
            is KeyImportException.PassphraseRequired -> request.copy(name = name, needsPassphrase = true, error = null)
            is KeyImportException.WrongPassphrase -> request.copy(name = name, needsPassphrase = true, error = ImportError.WRONG_PASSPHRASE)
            is KeyImportException.Unrecognized -> request.copy(name = name, error = ImportError.UNRECOGNIZED)
            is KeyImportException.UnsupportedType -> request.copy(name = name, error = ImportError.UNSUPPORTED)
            else -> request.copy(name = name, error = ImportError.FAILED)
          }
        local.update { it.copy(busy = false, import = next) }
      }
    }
  }

  fun clearImport() {
    local.value.import?.keyBytes?.fill(0)
    local.update { it.copy(import = null) }
  }

  fun dismissGenerateError() = local.update { it.copy(generateFailed = false) }

  override fun onCleared() {
    local.value.import?.keyBytes?.fill(0)
  }

  private fun defaultName(type: KeyType) = "${type.id} key"
}
