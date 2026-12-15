package qbase.io.lightssh.ssh

import java.io.InputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.StateFlow
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.model.SessionState

/** Entry point for opening SSH sessions (DESIGN.md §7.2). Implementations must not block the main thread. */
interface SshClient {
  /** Connects, verifies the host key, authenticates and opens a PTY shell. Throws [SshException]. */
  suspend fun connect(request: ConnectRequest): SshSession
}

data class PtySpec(val term: String = "xterm-256color", val cols: Int = 80, val rows: Int = 24, val widthPx: Int = 0, val heightPx: Int = 0)

class ConnectRequest(
  val host: HostProfile,
  val credentials: Credentials,
  val pty: PtySpec = PtySpec(),
  val connectTimeout: Duration = 15.seconds,
  val keepAliveInterval: Duration = 30.seconds,
  val keepAliveMaxMissed: Int = 3,
  /** Receives the connection steps and JSch's protocol messages (DESIGN.md §9.1). */
  val log: ConnectionLog = ConnectionLog(),
)

/** Secrets are zeroed by the client once authentication finishes (success or failure). */
sealed interface Credentials {
  class Password(val value: CharArray) : Credentials

  /**
   * @param privateKey OpenSSH private key, decrypted from the vault.
   * @param passphrase only for keys stored with their passphrase kept.
   */
  class PrivateKey(val keyName: String, val privateKey: ByteArray, val passphrase: CharArray?) : Credentials

  fun wipe() =
    when (this) {
      is Password -> value.fill('\u0000')
      is PrivateKey -> {
        privateKey.fill(0)
        passphrase?.fill('\u0000')
      }
    }
}

/** An open, interactive shell session. */
interface SshSession : AutoCloseable {
  val state: StateFlow<SessionState>

  /** Remote → local bytes. Read from one dedicated thread; returns -1 at end of stream. */
  val input: InputStream

  suspend fun write(data: ByteArray)

  suspend fun resizePty(cols: Int, rows: Int, widthPx: Int, heightPx: Int)

  override fun close()
}
