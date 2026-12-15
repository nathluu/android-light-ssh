package qbase.io.lightssh

import android.util.Log
import qbase.io.lightssh.ssh.ConnectionLog

/**
 * Thin logcat wrapper (DESIGN.md §14), tag [TAG]. DEBUG is dropped in release builds; INFO and above
 * are kept so `adb logcat -s LightSSH` can diagnose connection problems on a user's device.
 * Never log secrets, key material or terminal output.
 */
object AppLog {
  const val TAG = "LightSSH"

  fun log(level: ConnectionLog.Level, message: String) {
    when (level) {
      ConnectionLog.Level.DEBUG -> if (BuildConfig.DEBUG) Log.d(TAG, message)
      ConnectionLog.Level.INFO -> Log.i(TAG, message)
      ConnectionLog.Level.WARN -> Log.w(TAG, message)
      ConnectionLog.Level.ERROR -> Log.e(TAG, message)
    }
  }
}
