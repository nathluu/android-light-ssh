package qbase.io.lightssh.logging

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Saves the last uncaught crash to app-private storage so the next run can show it on the Log
 * screen (DESIGN.md §9.2). One file, overwritten by each crash and deleted by [dismiss].
 *
 * The report holds the stack trace and the last [contextLines] app log lines (which may name hosts
 * and users, never secrets).
 */
class CrashStore(
  dir: File,
  private val buffer: AppLogBuffer,
  private val appInfo: String,
  private val contextLines: Int = 50,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  private val file = File(dir, FILE_NAME)
  private val _lastCrash = MutableStateFlow<String?>(null)

  /** The previous run's crash report, or null. */
  val lastCrash: StateFlow<String?> = _lastCrash.asStateFlow()

  /** Loads a saved report and chains a handler in front of the current default one. */
  fun install() {
    _lastCrash.value = runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull()
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
      runCatching { record(thread.name, error) }
      previous?.uncaughtException(thread, error)
    }
  }

  /** Writes the report synchronously: the process is about to die. */
  fun record(threadName: String, error: Throwable) {
    val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
    val recent = buffer.entries.value.takeLast(contextLines)
    val report =
      buildString {
        appendLine("Crash at ${Instant.ofEpochMilli(clock())} on thread \"$threadName\"")
        appendLine(appInfo)
        appendLine()
        append(trace)
        if (recent.isNotEmpty()) {
          appendLine()
          appendLine("Last ${recent.size} log lines:")
          recent.forEach { appendLine("${Instant.ofEpochMilli(it.timeMillis)} ${it.level} [${it.source}] ${it.message}") }
        }
      }
    file.writeText(report)
  }

  fun dismiss() {
    file.delete()
    _lastCrash.value = null
  }

  companion object {
    const val FILE_NAME = "last_crash.txt"
  }
}
