package qbase.io.lightssh.session

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import qbase.io.lightssh.data.HostRepository
import qbase.io.lightssh.data.SettingsRepository
import qbase.io.lightssh.logging.LogLevel
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.model.SessionState
import qbase.io.lightssh.security.KeyManager
import qbase.io.lightssh.security.PasswordStore
import qbase.io.lightssh.ssh.ConnectRequest
import qbase.io.lightssh.ssh.ConnectionLog
import qbase.io.lightssh.ssh.Credentials
import qbase.io.lightssh.ssh.PromptRequest
import qbase.io.lightssh.ssh.PromptResponse
import qbase.io.lightssh.ssh.PtySpec
import qbase.io.lightssh.ssh.SshClient
import qbase.io.lightssh.ssh.SshException
import qbase.io.lightssh.ssh.SshSession
import qbase.io.lightssh.ssh.UserPrompter

data class SessionInfo(
  val id: String,
  val host: HostProfile,
  val state: SessionState,
  val title: String? = null,
  val startedAt: Long,
)

/** Keeps the process at foreground priority while sessions exist (DESIGN.md §10.2). */
interface ForegroundKeeper {
  fun start()

  fun stop()
}

/**
 * Process-scoped registry of live sessions (DESIGN.md §10.1). Sessions outlive screens: UI attaches to
 * [controller]s by id. All public methods are safe to call from the main thread.
 */
class SessionManager(
  private val sshClient: SshClient,
  private val keyManager: KeyManager,
  private val passwordStore: PasswordStore,
  private val hostRepository: HostRepository,
  private val settingsRepository: SettingsRepository,
  private val prompter: UserPrompter,
  private val foreground: ForegroundKeeper,
  private val scope: CoroutineScope,
  private val mainExecutor: (Runnable) -> Unit,
  private val clock: () -> Long = System::currentTimeMillis,
  /** Where every session's connection log is mirrored as (level, source, message): the app log (§9.2). */
  private val logSink: (LogLevel, String, String) -> Unit = { _, _, _ -> },
) {
  private class Entry(val controller: TerminalSessionController, val log: ConnectionLog) {
    @Volatile var transport: SshSession? = null
    var job: Job? = null
    var watcher: Job? = null
  }

  private val entries = mutableMapOf<String, Entry>()
  private val _sessions = MutableStateFlow<List<SessionInfo>>(emptyList())
  val sessions: StateFlow<List<SessionInfo>> = _sessions.asStateFlow()

  fun controller(id: String): TerminalSessionController? = synchronized(entries) { entries[id]?.controller }

  /** The session's connection log (DESIGN.md §9.1); kept across reconnects, dropped on [close]. */
  fun connectionLog(id: String): ConnectionLog? = synchronized(entries) { entries[id]?.log }

  /**
   * Opens a session and returns its id right away; the connection proceeds in the background and
   * [sessions] reports its state. For password hosts, a null [password] means "use the saved one".
   * A typed [password] is wiped after use; with [remember] it is saved once the server accepts it.
   */
  suspend fun open(host: HostProfile, password: CharArray?, remember: Boolean = false): String {
    val rows = settingsRepository.settings.first().scrollbackLines
    val id = UUID.randomUUID().toString()
    val controller = TerminalSessionController(rows, scope, mainExecutor).apply { mSessionName = host.label }
    val log = ConnectionLog(clock = clock) { level, message -> logSink(level, host.label, message) }
    synchronized(entries) { entries[id] = Entry(controller, log) }
    _sessions.update { it + SessionInfo(id, host, SessionState.Connecting, startedAt = clock()) }
    foreground.start()
    connect(id, host, password, remember)
    return id
  }

  /** Reconnects a disconnected session into the same terminal (scrollback is kept). */
  fun reconnect(id: String, password: CharArray?, remember: Boolean = false) {
    val info = _sessions.value.firstOrNull { it.id == id } ?: return
    if (info.state !is SessionState.Disconnected) return
    connectionLog(id)?.info("Reconnecting")
    setState(id, SessionState.Connecting)
    foreground.start()
    connect(id, info.host, password, remember)
  }

  fun setTitle(id: String, title: String?) = _sessions.update { list -> list.map { if (it.id == id) it.copy(title = title) else it } }

  /** Disconnects but keeps the session (and its scrollback) listed. */
  fun disconnect(id: String) {
    val entry = synchronized(entries) { entries[id] } ?: return
    if (_sessions.value.firstOrNull { it.id == id }?.state !is SessionState.Disconnected) entry.log.info("Disconnected by the user")
    entry.job?.cancel()
    entry.watcher?.cancel()
    entry.controller.finishIfRunning()
    entry.transport = null
    setState(id, SessionState.Disconnected(null))
  }

  /** Disconnects and forgets the session. */
  fun close(id: String) {
    disconnect(id)
    synchronized(entries) { entries.remove(id) }
    _sessions.update { list -> list.filterNot { it.id == id } }
    updateForeground()
  }

  fun closeAll() = _sessions.value.map { it.id }.forEach(::close)

  /** Network gone: fail connected sessions now instead of waiting for keep-alive timeouts (§10.3). */
  fun onNetworkLost() {
    _sessions.value.filter { it.state == SessionState.Connected || it.state == SessionState.Connecting }.forEach { info ->
      val entry = synchronized(entries) { entries[info.id] } ?: return@forEach
      entry.log.warn("Network lost")
      entry.job?.cancel()
      entry.watcher?.cancel()
      entry.controller.finishIfRunning()
      entry.transport = null
      setState(info.id, SessionState.Disconnected(SshException.NetworkUnavailable()))
    }
    updateForeground()
  }

  private fun connect(id: String, host: HostProfile, password: CharArray?, remember: Boolean) {
    val entry = synchronized(entries) { entries[id] } ?: return
    val usesSavedPassword = host.auth == AuthMethod.Password && password == null
    entry.job =
      scope.launch {
        val log = entry.log
        val result = runCatching {
          val credentials = credentialsFor(host, password, log)
          val size = entry.controller.currentSize()
          val pty = if (size != null) PtySpec(cols = size[0], rows = size[1], widthPx = size[2], heightPx = size[3]) else PtySpec()
          sshClient.connect(ConnectRequest(host, credentials, pty, log = log))
        }
        // §8.2.1: save only a password the server accepted; forget a saved one it rejected.
        try {
          if (password != null && remember && result.isSuccess) runCatching { passwordStore.save(host.id, password) }
        } finally {
          password?.fill('\u0000')
        }
        val savedRejected = usesSavedPassword && result.exceptionOrNull() is SshException.AuthFailed
        if (savedRejected) runCatching { passwordStore.delete(host.id) }
        val session = result.getOrElse { error ->
          val reason =
            when {
              savedRejected -> SshException.AuthFailed(savedPasswordForgotten = true)
              error is SshException -> error
              else -> SshException.ProtocolError(error)
            }
          if (error is CancellationException) log.info("Connect cancelled") else log.failure(reason)
          if (savedRejected) log.warn("The server rejected the saved password, so it has been forgotten")
          if (synchronized(entries) { entries.containsKey(id) }) setState(id, SessionState.Disconnected(reason))
          updateForeground()
          return@launch
        }
        if (synchronized(entries) { !entries.containsKey(id) }) {
          session.close() // closed while connecting
          return@launch
        }
        entry.transport = session
        entry.controller.attach(session)
        log.info("Connected")
        setState(id, SessionState.Connected)
        hostRepository.markConnected(host.id, clock())
        entry.watcher = scope.launch {
          val end = session.state.first { it is SessionState.Disconnected } as SessionState.Disconnected
          if (entry.transport === session) {
            end.reason?.let(log::failure) ?: log.info("Session ended")
            setState(id, end)
            updateForeground()
          }
        }
      }
  }

  private suspend fun credentialsFor(host: HostProfile, password: CharArray?, log: ConnectionLog): Credentials =
    when (val auth = host.auth) {
      // The client wipes the credentials after connect; a missing password surfaces as AuthFailed so the UI asks.
      AuthMethod.Password -> {
        log.info(if (password != null) "Auth: password (typed)" else "Auth: password (saved)")
        Credentials.Password(password?.copyOf() ?: passwordStore.load(host.id) ?: throw SshException.AuthFailed())
      }
      is AuthMethod.PublicKey -> {
        val keyId = auth.keyId ?: throw SshException.KeyDecryptFailed(IllegalStateException("host has no key"))
        val key = keyManager.get(keyId) ?: throw SshException.KeyDecryptFailed(IllegalStateException("key deleted"))
        log.info("Auth: key \"${key.name}\"")
        val bytes =
          try {
            keyManager.decryptPrivateKey(keyId)
          } catch (e: Exception) {
            throw SshException.KeyDecryptFailed(e)
          }
        val passphrase =
          if (key.hasPassphrase) {
            when (val answer = prompter.ask(PromptRequest.KeyPassphrase(key.name))) {
              is PromptResponse.Answers -> answer.values.firstOrNull()
              else -> {
                bytes.fill(0)
                throw SshException.AuthCancelled()
              }
            }
          } else null
        Credentials.PrivateKey(key.name, bytes, passphrase)
      }
    }

  private fun setState(id: String, state: SessionState) =
    _sessions.update { list -> list.map { if (it.id == id) it.copy(state = state) else it } }

  /** The service runs while any session is connecting or connected. */
  private fun updateForeground() {
    val active = _sessions.value.any { it.state == SessionState.Connected || it.state == SessionState.Connecting }
    if (!active) foreground.stop()
  }
}
