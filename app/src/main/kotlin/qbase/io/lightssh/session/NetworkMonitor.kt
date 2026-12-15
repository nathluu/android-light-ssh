package qbase.io.lightssh.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.net.NetworkCapabilities
import qbase.io.lightssh.logging.AppLog

/**
 * Fails sessions promptly when the device loses connectivity (DESIGN.md §10.3). A short grace period
 * avoids reacting to a Wi-Fi ↔ mobile handover that brings up a new default network right away.
 */
class NetworkMonitor(context: Context, private val onNoNetwork: () -> Unit) {
  private val connectivity = context.getSystemService(ConnectivityManager::class.java)
  private val handler = Handler(Looper.getMainLooper())
  private val check = Runnable {
    if (connectivity.activeNetwork == null) {
      AppLog.w("network", "No network")
      onNoNetwork()
    }
  }
  private var lastTransport: String? = null

  fun start() {
    connectivity.registerDefaultNetworkCallback(
      object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
          lastTransport = null
          AppLog.i("network", "Default network lost")
          handler.removeCallbacks(check)
          handler.postDelayed(check, GRACE_MS)
        }

        override fun onAvailable(network: Network) {
          handler.removeCallbacks(check)
        }

        // Logged here, not in onAvailable, because only this callback has reliable capabilities.
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
          val transport = transportName(caps)
          if (transport != lastTransport) {
            lastTransport = transport
            AppLog.i("network", "Default network: $transport")
          }
        }
      }
    )
  }

  private companion object {
    const val GRACE_MS = 1_500L

    fun transportName(caps: NetworkCapabilities): String =
      listOf(
          NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi",
          NetworkCapabilities.TRANSPORT_CELLULAR to "mobile data",
          NetworkCapabilities.TRANSPORT_ETHERNET to "Ethernet",
          NetworkCapabilities.TRANSPORT_VPN to "VPN",
        )
        .filter { (transport, _) -> caps.hasTransport(transport) }
        .joinToString(" + ") { it.second }
        .ifEmpty { "other" }
  }
}
