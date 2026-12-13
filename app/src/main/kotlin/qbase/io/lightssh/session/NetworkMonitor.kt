package qbase.io.lightssh.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper

/**
 * Fails sessions promptly when the device loses connectivity (DESIGN.md §10.3). A short grace period
 * avoids reacting to a Wi-Fi ↔ mobile handover that brings up a new default network right away.
 */
class NetworkMonitor(context: Context, private val onNoNetwork: () -> Unit) {
  private val connectivity = context.getSystemService(ConnectivityManager::class.java)
  private val handler = Handler(Looper.getMainLooper())
  private val check = Runnable { if (connectivity.activeNetwork == null) onNoNetwork() }

  fun start() {
    connectivity.registerDefaultNetworkCallback(
      object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
          handler.removeCallbacks(check)
          handler.postDelayed(check, GRACE_MS)
        }

        override fun onAvailable(network: Network) {
          handler.removeCallbacks(check)
        }
      }
    )
  }

  private companion object {
    const val GRACE_MS = 1_500L
  }
}
