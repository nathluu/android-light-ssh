package qbase.io.lightssh.ssh

import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.Session
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import qbase.io.lightssh.model.SessionState

internal class JschSession(
  private val session: Session,
  private val channel: ChannelShell,
  override val input: InputStream,
  private val output: OutputStream,
  private val io: CoroutineDispatcher,
) : SshSession {
  private val _state = MutableStateFlow<SessionState>(SessionState.Connected)
  override val state: StateFlow<SessionState> = _state.asStateFlow()
  private val writeLock = Mutex()
  private val scope = CoroutineScope(SupervisorJob() + io)

  init {
    // JSch has no close callback; poll cheaply for remote logout or a dropped connection.
    scope.launch {
      while (isActive) {
        if (channel.isClosed || !session.isConnected) {
          markDisconnected(if (channel.isClosed && channel.exitStatus >= 0) null else SshException.Disconnected("connection lost"))
          break
        }
        delay(POLL_MS)
      }
    }
  }

  fun markDisconnected(reason: SshException?) {
    if (_state.value !is SessionState.Disconnected) _state.value = SessionState.Disconnected(reason)
  }

  override suspend fun write(data: ByteArray) {
    if (_state.value !is SessionState.Connected) return
    withContext(io) {
      writeLock.withLock {
        try {
          output.write(data)
          output.flush()
        } catch (e: Exception) {
          markDisconnected(SshException.Disconnected(e.message))
        }
      }
    }
  }

  override suspend fun resizePty(cols: Int, rows: Int, widthPx: Int, heightPx: Int) {
    if (_state.value !is SessionState.Connected) return
    withContext(io) { runCatching { channel.setPtySize(cols, rows, widthPx, heightPx) } }
  }

  override fun close() {
    markDisconnected(null)
    scope.cancel()
    runCatching { channel.disconnect() }
    runCatching { session.disconnect() }
  }

  private companion object {
    const val POLL_MS = 500L
  }
}
