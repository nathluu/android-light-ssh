package qbase.io.lightssh.logging

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The app-wide in-memory log shown on the Log screen (DESIGN.md §9.2). Bounded and thread-safe. */
class AppLogBuffer(private val capacity: Int = DEFAULT_CAPACITY, private val clock: () -> Long = System::currentTimeMillis) {
  /** [source]: where the line comes from, e.g. "app", "network" or a host label. */
  data class Entry(val timeMillis: Long, val level: LogLevel, val source: String, val message: String)

  private val _entries = MutableStateFlow<List<Entry>>(emptyList())

  /** Oldest first. */
  val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

  fun add(level: LogLevel, source: String, message: String) {
    val entry = Entry(clock(), level, source, message)
    _entries.update { (it + entry).takeLast(capacity) }
  }

  fun clear() = _entries.update { emptyList() }

  companion object {
    const val DEFAULT_CAPACITY = 2_000
  }
}
