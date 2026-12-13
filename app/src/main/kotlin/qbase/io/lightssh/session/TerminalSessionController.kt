package qbase.io.lightssh.session

import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import qbase.io.lightssh.model.SessionState
import qbase.io.lightssh.ssh.SshSession

/**
 * Glues one [SshSession] to the vendored Termux [TerminalSession] / emulator (DESIGN.md §6.3).
 *
 * Threading: the emulator is not thread-safe. Remote bytes are read on a dedicated thread and
 * handed to [mainExecutor], coalesced so a flood of output can't swamp the main queue. Keystrokes
 * go through an ordered channel drained by one coroutine on [io].
 *
 * The controller (emulator + scrollback) outlives screens and can be given a new transport with
 * [attach] on reconnect.
 */
class TerminalSessionController
private constructor(
  transcriptRows: Int,
  private val forwarding: ForwardingClient,
  private val scope: CoroutineScope,
  private val mainExecutor: (Runnable) -> Unit,
  private val io: CoroutineDispatcher,
) : TerminalSession(transcriptRows, forwarding) {

  constructor(
    transcriptRows: Int,
    scope: CoroutineScope,
    mainExecutor: (Runnable) -> Unit,
    io: CoroutineDispatcher = Dispatchers.IO,
  ) : this(transcriptRows, ForwardingClient(), scope, mainExecutor, io)

  @Volatile private var transport: SshSession? = null
  @Volatile private var outgoingChannel: Channel<ByteArray>? = null
  private var writerJob: Job? = null
  private var resizeJob: Job? = null
  @Volatile private var generation = 0

  private val pendingLock = Object()
  private var pending = ByteArray(INITIAL_BUFFER)
  private var pendingSize = 0
  private var drainPosted = false

  private val lastSize = MutableStateFlow<IntArray?>(null)

  /** Set by whatever UI shows this session; null when nothing is attached. */
  var listener: TerminalSessionClient?
    get() = forwarding.delegate
    set(value) {
      forwarding.delegate = value
    }

  /** Starts (or restarts, after reconnect) I/O with [session]. */
  @OptIn(FlowPreview::class)
  fun attach(session: SshSession) {
    detachTransport()
    transport = session
    val gen = ++generation
    val outgoing = Channel<ByteArray>(Channel.UNLIMITED)
    outgoingChannel = outgoing
    writerJob = scope.launch(io) { for (bytes in outgoing) session.write(bytes) }
    resizeJob =
      scope.launch(io) {
        lastSize.filterNotNull().debounce(RESIZE_DEBOUNCE).collect { (c, r, w, h) -> session.resizePty(c, r, w, h) }
      }
    Thread({ readLoop(session, gen) }, "ssh-reader-$mHandle").apply { isDaemon = true }.start()
  }

  private fun readLoop(session: SshSession, gen: Int) {
    val buffer = ByteArray(READ_BUFFER)
    try {
      while (true) {
        val n = session.input.read(buffer)
        if (n < 0 || gen != generation) break
        enqueue(buffer, n, gen)
      }
    } catch (_: IOException) {
      // Stream closed: treated as end of session below.
    } catch (_: InterruptedException) {
      return
    }
    if (gen == generation) mainExecutor(Runnable { if (gen == generation) onTransportEnded() })
  }

  /** Coalesces output; blocks the reader (back-pressure) while more than [MAX_PENDING] is queued. */
  private fun enqueue(data: ByteArray, n: Int, gen: Int) {
    synchronized(pendingLock) {
      while (pendingSize >= MAX_PENDING && gen == generation) pendingLock.wait(WAIT_MS)
      if (pendingSize + n > pending.size) pending = pending.copyOf(maxOf(pending.size * 2, pendingSize + n))
      System.arraycopy(data, 0, pending, pendingSize, n)
      pendingSize += n
      if (drainPosted) return
      drainPosted = true
    }
    mainExecutor(Runnable { drain() })
  }

  private fun drain() {
    val chunk: ByteArray
    synchronized(pendingLock) {
      chunk = pending.copyOf(pendingSize)
      pendingSize = 0
      drainPosted = false
      pendingLock.notifyAll()
    }
    if (chunk.isNotEmpty()) appendToEmulator(chunk, chunk.size)
  }

  private fun onTransportEnded() {
    drain()
    val message = "\r\n[Disconnected]\r\n".toByteArray()
    appendToEmulator(message, message.size)
    forwarding.delegate?.onSessionFinished(this)
  }

  private fun detachTransport() {
    generation++
    outgoingChannel?.close()
    outgoingChannel = null
    writerJob = null // finishes after draining the closed channel
    resizeJob?.cancel()
    resizeJob = null
    synchronized(pendingLock) { pendingLock.notifyAll() }
    transport = null
  }

  // --- TerminalSession transport hooks (called on the main thread) ---

  override fun write(data: ByteArray, offset: Int, count: Int) {
    if (count <= 0) return
    outgoingChannel?.trySend(data.copyOfRange(offset, offset + count))
  }

  override fun onSizeChanged(columns: Int, rows: Int, cellWidthPixels: Int, cellHeightPixels: Int) {
    lastSize.value = intArrayOf(columns, rows, columns * cellWidthPixels, rows * cellHeightPixels)
  }

  override fun isRunning(): Boolean = transport?.state?.value is SessionState.Connected

  override fun finishIfRunning() {
    val t = transport
    detachTransport()
    t?.close()
  }

  /** Current terminal size, for opening a new transport with the right PTY size. */
  fun currentSize(): IntArray? = lastSize.value

  private companion object {
    const val READ_BUFFER = 8 * 1024
    const val INITIAL_BUFFER = 16 * 1024
    const val MAX_PENDING = 64 * 1024
    const val WAIT_MS = 100L
    val RESIZE_DEBOUNCE = 100.milliseconds
  }
}
