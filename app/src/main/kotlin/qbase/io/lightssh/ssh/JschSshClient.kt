package qbase.io.lightssh.ssh

import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Logger
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import java.net.ConnectException
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.CharBuffer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import qbase.io.lightssh.data.KnownHostRepository
import qbase.io.lightssh.logging.LogLevel

/** [SshClient] backed by JSch (DESIGN.md §7.3). The only place that sees [JSchException]. */
class JschSshClient(
  private val knownHosts: KnownHostRepository,
  private val prompter: UserPrompter,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : SshClient {

  override suspend fun connect(request: ConnectRequest): SshSession =
    withContext(io) {
      val host = request.host
      val log = request.log
      val verifier = HostKeyVerifier(host.hostname, host.port, knownHosts, prompter, log = log)
      val jsch =
        JSch().apply {
          hostKeyRepository = verifier
          instanceLogger = JschLogger(log)
        }
      log.info("Connecting to ${host.username}@${host.hostname}:${host.port} (timeout ${request.connectTimeout.inWholeSeconds} s)")
      var session: Session? = null
      try {
        val credentials = request.credentials
        if (credentials is Credentials.PrivateKey) {
          val pass = credentials.passphrase?.let(::utf8)
          try {
            jsch.addIdentity(credentials.keyName, credentials.privateKey.copyOf(), null as ByteArray?, pass)
          } catch (e: JSchException) {
            throw SshException.KeyDecryptFailed(e)
          } finally {
            pass?.fill(0)
          }
        }
        val s = jsch.getSession(host.username, host.hostname, host.port)
        session = s
        algorithmConfig(credentials).forEach { (k, v) -> s.setConfig(k, v) }
        s.setServerAliveInterval(request.keepAliveInterval.inWholeMilliseconds.toInt())
        s.setServerAliveCountMax(request.keepAliveMaxMissed)
        val passwordBytes = (credentials as? Credentials.Password)?.value?.let(::utf8)
        if (passwordBytes != null) s.setPassword(passwordBytes)
        s.userInfo = PromptingUserInfo(host.hostname, passwordBytes, prompter)
        try {
          s.connect(request.connectTimeout.inWholeMilliseconds.toInt())
          log.info("Authenticated; opening shell (${request.pty.term}, ${request.pty.cols}x${request.pty.rows})")
        } finally {
          passwordBytes?.fill(0)
          s.setPassword(null as ByteArray?)
          // Identities are only needed during authentication.
          jsch.removeAllIdentity()
        }

        val channel = s.openChannel("shell") as ChannelShell
        with(request.pty) { channel.setPtyType(term, cols, rows, widthPx, heightPx) }
        channel.setAgentForwarding(false)
        val input = channel.inputStream
        val output = channel.outputStream
        channel.connect(request.connectTimeout.inWholeMilliseconds.toInt())
        log.info("Shell open")
        JschSession(s, channel, input, output, io)
      } catch (e: Throwable) {
        session?.disconnect()
        val error = mapError(e, verifier, host.hostname)
        if (error is SshException.Timeout || error is SshException.ConnectionRefused || error is SshException.NetworkUnavailable) {
          localNetworkHint(host.hostname)?.let(log::warn)
        }
        throw error
      } finally {
        request.credentials.wipe()
      }
    }

  private fun algorithmConfig(credentials: Credentials): Map<String, String> =
    mapOf(
      // Strictest mode: unknown keys are handled in HostKeyVerifier.check(); never "no" (CLAUDE.md).
      "StrictHostKeyChecking" to "yes",
      "HashKnownHosts" to "no",
      "prefer_known_host_key_types" to "yes",
      "PreferredAuthentications" to
        if (credentials is Credentials.PrivateKey) "publickey,keyboard-interactive" else "password,keyboard-interactive",
      "kex" to KEX,
      "server_host_key" to HOST_KEY_ALGORITHMS,
      "PubkeyAcceptedAlgorithms" to HOST_KEY_ALGORITHMS,
      "cipher.c2s" to CIPHERS,
      "cipher.s2c" to CIPHERS,
      "mac.c2s" to MACS,
      "mac.s2c" to MACS,
      "compression.c2s" to "none",
      "compression.s2c" to "none",
      "enable_auth_none" to "no",
    )

  private fun mapError(e: Throwable, verifier: HostKeyVerifier, hostname: String): SshException {
    if (e is SshException) return e
    verifier.mismatch?.let {
      return it
    }
    if (verifier.rejected) return SshException.HostKeyRejected()
    val cause = generateSequence(e) { it.cause }.firstOrNull { it !is JSchException } ?: e
    val message = e.message.orEmpty()
    return when {
      cause is UnknownHostException -> SshException.UnknownHost(hostname, cause)
      cause is ConnectException -> SshException.ConnectionRefused(cause)
      cause is NoRouteToHostException -> SshException.NetworkUnavailable(cause)
      cause is SocketTimeoutException || message.startsWith("timeout") -> SshException.Timeout(e)
      message == "Auth cancel" -> SshException.AuthCancelled()
      message.startsWith("Auth fail") || message.contains("USERAUTH fail") -> SshException.AuthFailed()
      else -> SshException.ProtocolError(e)
    }
  }

  /** Already resolved by the failed connect, so this hits the DNS cache. */
  private fun localNetworkHint(hostname: String): String? {
    val local = runCatching { InetAddress.getAllByName(hostname) }.getOrNull()?.firstOrNull(ConnectionLog::isLocalNetworkAddress) ?: return null
    return "${local.hostAddress} is a local network address. Android 17 blocks local network connections " +
      "for apps without the local network permission: check the app's permissions in Settings."
  }

  companion object {
    // Post-quantum hybrids and curve25519 first; no SHA-1 or group1/group14-sha1 (DESIGN.md §7.3).
    const val KEX =
      "mlkem768x25519-sha256,sntrup761x25519-sha512,sntrup761x25519-sha512@openssh.com,curve25519-sha256," +
        "curve25519-sha256@libssh.org,ecdh-sha2-nistp256,ecdh-sha2-nistp384,ecdh-sha2-nistp521," +
        "diffie-hellman-group16-sha512,diffie-hellman-group18-sha512,diffie-hellman-group14-sha256"
    const val HOST_KEY_ALGORITHMS =
      "ssh-ed25519,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256"
    const val CIPHERS =
      "chacha20-poly1305@openssh.com,aes256-gcm@openssh.com,aes128-gcm@openssh.com,aes256-ctr,aes192-ctr,aes128-ctr"
    const val MACS = "hmac-sha2-256-etm@openssh.com,hmac-sha2-512-etm@openssh.com,hmac-sha2-256,hmac-sha2-512"

    private fun utf8(chars: CharArray): ByteArray {
      val buffer = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(chars))
      return ByteArray(buffer.remaining()).also {
        buffer.get(it)
        if (buffer.hasArray()) buffer.array().fill(0)
      }
    }
  }
}

/** Forwards JSch's own protocol messages (INFO and above) to the session's [ConnectionLog]. */
private class JschLogger(private val log: ConnectionLog) : Logger {
  override fun isEnabled(level: Int) = level >= Logger.INFO

  override fun log(level: Int, message: String?) =
    log.add(
      when (level) {
        Logger.INFO -> LogLevel.INFO
        Logger.WARN -> LogLevel.WARN
        else -> LogLevel.ERROR
      },
      message.orEmpty(),
    )
}

/**
 * JSch callbacks. Host keys never reach promptYesNo (StrictHostKeyChecking=yes), so it always says no.
 * Keyboard-interactive: a single hidden "password" prompt is answered with the password we already have;
 * anything else (OTP, 2FA) goes to the user.
 */
private class PromptingUserInfo(
  private val hostname: String,
  private val password: ByteArray?,
  private val prompter: UserPrompter,
) : UserInfo, UIKeyboardInteractive {
  private var passwordUsed = false

  override fun getPassphrase(): String? = null

  override fun getPassword(): String? = null

  override fun promptPassword(message: String?) = false

  override fun promptPassphrase(message: String?) = false

  override fun promptYesNo(message: String?) = false

  override fun showMessage(message: String?) = Unit

  override fun promptKeyboardInteractive(
    destination: String?,
    name: String?,
    instruction: String?,
    prompt: Array<out String>,
    echo: BooleanArray,
  ): Array<String>? {
    if (password != null && !passwordUsed && prompt.size == 1 && !echo[0] && prompt[0].contains("password", ignoreCase = true)) {
      passwordUsed = true
      return arrayOf(String(password, Charsets.UTF_8))
    }
    val response =
      runBlocking {
        prompter.ask(PromptRequest.KeyboardInteractive(hostname, name.orEmpty(), instruction.orEmpty(), prompt.toList(), echo.toList()))
      }
    if (response !is PromptResponse.Answers || response.values.size != prompt.size) return null
    return response.values.map { chars -> String(chars).also { chars.fill('\u0000') } }.toTypedArray()
  }
}
