package qbase.io.lightssh.session

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Android 17 local network protection (DESIGN.md §8.5): apps targeting 37+ need the runtime
 * ACCESS_LOCAL_NETWORK permission ("Nearby devices") to reach LAN addresses. Android 16 has no
 * such permission and doesn't restrict the app.
 */
object LocalNetworkPermission {
  // A compile-time constant, so referencing it is safe on API 36.
  const val PERMISSION = Manifest.permission.ACCESS_LOCAL_NETWORK

  val applies: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN

  fun isGranted(context: Context): Boolean =
    !applies || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

  /** The app's system settings page, where Nearby devices can be turned on after "Don't allow". */
  fun settingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
}
