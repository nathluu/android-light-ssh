package qbase.io.lightssh.logging

import android.util.Log
import qbase.io.lightssh.BuildConfig

/**
 * The app's logger (DESIGN.md §9.2, §14): logcat tag [TAG] plus the in-memory [buffer] shown on the
 * Log screen. DEBUG is dropped in release builds; INFO and above are kept so problems can be
 * diagnosed on users' devices. Never log secrets, key material or terminal output.
 */
object AppLog {
  const val TAG = "LightSSH"

  /** Process-wide, like logcat itself, so any class can log without plumbing. */
  val buffer = AppLogBuffer()

  fun log(level: LogLevel, source: String, message: String) {
    if (level == LogLevel.DEBUG && !BuildConfig.DEBUG) return
    val line = "[$source] $message"
    when (level) {
      LogLevel.DEBUG -> Log.d(TAG, line)
      LogLevel.INFO -> Log.i(TAG, line)
      LogLevel.WARN -> Log.w(TAG, line)
      LogLevel.ERROR -> Log.e(TAG, line)
    }
    buffer.add(level, source, message)
  }

  fun i(source: String, message: String) = log(LogLevel.INFO, source, message)

  fun w(source: String, message: String) = log(LogLevel.WARN, source, message)

  /** Logs [error] with [message] and the error's description (class and message, no stack trace). */
  fun e(source: String, message: String, error: Throwable? = null) =
    log(LogLevel.ERROR, source, if (error == null) message else "$message: ${error.javaClass.name}: ${error.message}")
}
