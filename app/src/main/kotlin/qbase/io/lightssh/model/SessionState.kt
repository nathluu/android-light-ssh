package qbase.io.lightssh.model

import qbase.io.lightssh.ssh.SshException

sealed interface SessionState {
  data object Connecting : SessionState

  data object Connected : SessionState

  /** [reason] is null for a clean, user-requested or remote-initiated logout. */
  data class Disconnected(val reason: SshException?) : SessionState
}
