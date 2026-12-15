package qbase.io.lightssh.ssh

import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Diagnostic log of one session's connection steps, like `ssh -v` (DESIGN.md §9.1). In memory only,
 * bounded to [capacity] lines; every line also goes to [sink] (logcat). Thread-safe.
 *
 * Never add secrets: no passwords, passphrases, key material or terminal output.
 */
class ConnectionLog(
  private val capacity: Int = DEFAULT_CAPACITY,
  private val clock: () -> Long = System::currentTimeMillis,
  private val sink: (Level, String) -> Unit = { _, _ -> },
) {
  enum class Level { DEBUG, INFO, WARN, ERROR }

  data class Line(val timeMillis: Long, val level: Level, val message: String)

  private val _lines = MutableStateFlow<List<Line>>(emptyList())

  /** Oldest first. */
  val lines: StateFlow<List<Line>> = _lines.asStateFlow()

  fun add(level: Level, message: String) {
    val line = Line(clock(), level, message)
    _lines.update { (it + line).takeLast(capacity) }
    sink(level, message)
  }

  fun info(message: String) = add(Level.INFO, message)

  fun warn(message: String) = add(Level.WARN, message)

  fun error(message: String) = add(Level.ERROR, message)

  /** Logs [error] and its cause chain, one line per cause. */
  fun failure(error: Throwable) {
    error("Failed: ${describe(error)}")
    generateSequence(error.cause) { it.cause }.take(MAX_CAUSES).forEach { error("  caused by: ${describe(it)}") }
  }

  companion object {
    const val DEFAULT_CAPACITY = 500
    private const val MAX_CAUSES = 8

    /**
     * Our own exceptions are described by their message, since R8 renames their classes; other
     * exceptions by class name and message.
     */
    fun describe(t: Throwable): String =
      if (t is SshException) t.message.orEmpty() else listOfNotNull(t.javaClass.name, t.message).joinToString(": ")

    /**
     * True for private, link-local and unique-local addresses: the ones Android 17 local network
     * protection blocks without the local network permission.
     */
    fun isLocalNetworkAddress(address: InetAddress): Boolean =
      address.isSiteLocalAddress ||
        address.isLinkLocalAddress ||
        (address is Inet6Address && (address.address[0].toInt() and 0xfe) == 0xfc)
  }
}
