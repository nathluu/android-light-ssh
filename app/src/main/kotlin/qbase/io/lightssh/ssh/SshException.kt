package qbase.io.lightssh.ssh

/** Every failure the SSH layer reports (DESIGN.md §9). Only [JschSshClient] creates these from JSch errors. */
sealed class SshException(message: String, cause: Throwable? = null) : Exception(message, cause) {
  class UnknownHost(val host: String, cause: Throwable?) : SshException("Unknown host $host", cause)

  class ConnectionRefused(cause: Throwable?) : SshException("Connection refused", cause)

  class Timeout(cause: Throwable?) : SshException("Connection timed out", cause)

  class NetworkUnavailable(cause: Throwable? = null) : SshException("Network unavailable", cause)

  /** Android 17 local network protection: the app may not reach [host] (DESIGN.md §8.5). */
  class LocalNetworkBlocked(val host: String) : SshException("Local network access not allowed for $host")

  class HostKeyRejected : SshException("Host key not accepted")

  class HostKeyChanged(val expectedFingerprints: List<String>, val actualFingerprint: String, val keyType: String) :
    SshException("Host key changed")

  /** [savedPasswordForgotten]: the server rejected a saved password, which has been deleted. */
  class AuthFailed(val savedPasswordForgotten: Boolean = false) : SshException("Authentication failed")

  class AuthCancelled : SshException("Authentication cancelled")

  class KeyDecryptFailed(cause: Throwable?) : SshException("Could not decrypt key", cause)

  class ProtocolError(cause: Throwable?) : SshException("Protocol error: ${cause?.message}", cause)

  class Disconnected(val reason: String?) : SshException("Disconnected${reason?.let { ": $it" } ?: ""}")
}
