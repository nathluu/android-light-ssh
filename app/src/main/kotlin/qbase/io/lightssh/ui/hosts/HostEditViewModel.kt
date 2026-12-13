package qbase.io.lightssh.ui.hosts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import qbase.io.lightssh.data.HostRepository
import qbase.io.lightssh.data.KeyRepository
import qbase.io.lightssh.data.KnownHostRepository
import qbase.io.lightssh.model.KnownHost
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.model.SshKey
import qbase.io.lightssh.security.PasswordStore

enum class FieldError { REQUIRED, INVALID_PORT, INVALID_HOSTNAME, KEY_REQUIRED }

data class HostForm(
  val label: String = "",
  val hostname: String = "",
  val port: String = HostProfile.DEFAULT_PORT.toString(),
  val username: String = "",
  val useKey: Boolean = false,
  val keyId: String? = null,
  /** New password to save; empty keeps the saved one (if any). Compose text fields need a String. */
  val password: String = "",
) {
  override fun toString() = "HostForm(label=$label, hostname=$hostname, port=$port, username=$username, useKey=$useKey, keyId=$keyId)"
}

data class HostEditUiState(
  val isNew: Boolean,
  val loading: Boolean,
  val form: HostForm = HostForm(),
  val errors: Map<String, FieldError> = emptyMap(),
  val saved: Boolean = false,
  /** A host key is saved for this host (shown only when editing). */
  val hasSavedHostKey: Boolean = false,
  val hostKeyForgotten: Boolean = false,
  /** A password is saved for this host (DESIGN.md §8.2.1). */
  val hasSavedPassword: Boolean = false,
  val passwordCleared: Boolean = false,
)

class HostEditViewModel(
  private val hostId: String?,
  private val hostRepository: HostRepository,
  keyRepository: KeyRepository,
  private val knownHostRepository: KnownHostRepository,
  private val passwordStore: PasswordStore,
) : ViewModel() {
  private val _uiState = MutableStateFlow(HostEditUiState(isNew = hostId == null, loading = hostId != null))
  val uiState: StateFlow<HostEditUiState> = _uiState.asStateFlow()

  val keys: StateFlow<List<SshKey>> = keyRepository.keys.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  private var original: HostProfile? = null

  init {
    if (hostId != null) {
      viewModelScope.launch {
        val host = hostRepository.get(hostId)
        original = host
        val hasKey = host != null && knownHostRepository.forPattern(KnownHost.patternFor(host.hostname, host.port)).isNotEmpty()
        val hasPassword = host != null && passwordStore.has(host.id)
        _uiState.update {
          if (host == null) it.copy(loading = false, isNew = true)
          else
            it.copy(
              loading = false,
              hasSavedHostKey = hasKey,
              hasSavedPassword = hasPassword,
              form =
                HostForm(
                  label = host.label,
                  hostname = host.hostname,
                  port = host.port.toString(),
                  username = host.username,
                  useKey = host.auth is AuthMethod.PublicKey,
                  keyId = (host.auth as? AuthMethod.PublicKey)?.keyId,
                ),
            )
        }
      }
    }
  }

  /** The only way past a changed host key (DESIGN.md §8.1): forget it, then verify the new one. */
  fun forgetHostKey() {
    val host = original ?: return
    viewModelScope.launch {
      knownHostRepository.forget(KnownHost.patternFor(host.hostname, host.port))
      _uiState.update { it.copy(hasSavedHostKey = false, hostKeyForgotten = true) }
    }
  }

  fun clearSavedPassword() {
    val host = original ?: return
    viewModelScope.launch {
      passwordStore.delete(host.id)
      _uiState.update { it.copy(hasSavedPassword = false, passwordCleared = true) }
    }
  }

  fun onFormChange(form: HostForm) {
    _uiState.update { it.copy(form = form, errors = emptyMap()) }
  }

  fun save() {
    val form = _uiState.value.form
    val errors = validate(form)
    if (errors.isNotEmpty()) {
      _uiState.update { it.copy(errors = errors) }
      return
    }
    val hostname = form.hostname.trim()
    val host =
      HostProfile(
        id = original?.id ?: hostId ?: UUID.randomUUID().toString(),
        label = form.label.trim().ifEmpty { hostname },
        hostname = hostname,
        port = form.port.trim().toInt(),
        username = form.username.trim(),
        auth = if (form.useKey) AuthMethod.PublicKey(form.keyId) else AuthMethod.Password,
        lastConnectedAt = original?.lastConnectedAt,
      )
    viewModelScope.launch {
      hostRepository.save(host)
      if (form.useKey) {
        passwordStore.delete(host.id) // a key host has no use for a saved password
      } else if (form.password.isNotEmpty()) {
        val chars = form.password.toCharArray()
        try {
          passwordStore.save(host.id, chars)
        } finally {
          chars.fill('\u0000')
        }
      }
      _uiState.update { it.copy(form = it.form.copy(password = ""), saved = true) }
    }
  }

  companion object {
    const val FIELD_HOSTNAME = "hostname"
    const val FIELD_PORT = "port"
    const val FIELD_USERNAME = "username"
    const val FIELD_KEY = "key"

    private val HOSTNAME_REGEX = Regex("""^[A-Za-z0-9.\-_:\[\]%]+$""")

    fun validate(form: HostForm): Map<String, FieldError> = buildMap {
      val hostname = form.hostname.trim()
      when {
        hostname.isEmpty() -> put(FIELD_HOSTNAME, FieldError.REQUIRED)
        !HOSTNAME_REGEX.matches(hostname) -> put(FIELD_HOSTNAME, FieldError.INVALID_HOSTNAME)
      }
      val port = form.port.trim().toIntOrNull()
      if (port == null || port !in 1..65535) put(FIELD_PORT, FieldError.INVALID_PORT)
      if (form.username.isBlank()) put(FIELD_USERNAME, FieldError.REQUIRED)
      if (form.useKey && form.keyId == null) put(FIELD_KEY, FieldError.KEY_REQUIRED)
    }
  }
}
