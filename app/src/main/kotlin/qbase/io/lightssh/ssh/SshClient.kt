package qbase.io.lightssh.ssh

import qbase.io.lightssh.model.HostProfile
import kotlinx.coroutines.flow.Flow

/** Entry point for opening SSH sessions. Implementations must not block the main thread. */
interface SshClient {
  suspend fun connect(host: HostProfile, credentials: Credentials): SshSession
}

sealed interface Credentials {
  class Password(val value: CharArray) : Credentials

  class PrivateKey(val pem: ByteArray, val passphrase: CharArray? = null) : Credentials
}

/** An open, interactive shell session. */
interface SshSession : AutoCloseable {
  /** Raw bytes coming from the remote PTY. */
  val output: Flow<ByteArray>

  val isConnected: Boolean

  suspend fun write(data: ByteArray)

  suspend fun resizePty(columns: Int, rows: Int)
}
