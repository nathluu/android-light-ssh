package qbase.io.lightssh.ui.common

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import qbase.io.lightssh.R
import qbase.io.lightssh.logging.AppLog
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.session.LocalNetworkPermission
import qbase.io.lightssh.ssh.LocalNetwork

/** Asks for local network access before connecting to a LAN host (DESIGN.md §8.5). */
fun interface LocalNetworkGate {
  /**
   * Runs [proceed] right away if [host] needs no permission. Otherwise explains why, shows the
   * system prompt and then runs [proceed] whatever the answer (a denial fails fast with
   * `LocalNetworkBlocked`, whose banner offers the app settings). Cancel skips [proceed].
   */
  fun check(host: HostProfile, proceed: () -> Unit)
}

@Composable
fun rememberLocalNetworkGate(): LocalNetworkGate {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var asking by remember { mutableStateOf<Pair<HostProfile, () -> Unit>?>(null) }
  var afterPrompt by remember { mutableStateOf<(() -> Unit)?>(null) }
  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      AppLog.i("permission", if (granted) "Local network access allowed" else "Local network access denied")
      afterPrompt?.invoke()
      afterPrompt = null
    }

  asking?.let { (host, proceed) ->
    AlertDialog(
      onDismissRequest = { asking = null },
      title = { Text(stringResource(R.string.local_network_title)) },
      text = { Text(stringResource(R.string.local_network_message, host.hostname)) },
      confirmButton = {
        TextButton(
          onClick = {
            asking = null
            afterPrompt = proceed
            launcher.launch(LocalNetworkPermission.PERMISSION)
          }
        ) {
          Text(stringResource(R.string.local_network_continue))
        }
      },
      dismissButton = { TextButton(onClick = { asking = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }

  val currentContext by rememberUpdatedState(context)
  return remember {
    LocalNetworkGate { host, proceed ->
      if (LocalNetworkPermission.isGranted(currentContext)) {
        proceed()
      } else {
        scope.launch {
          val local = withContext(Dispatchers.IO) { LocalNetwork.isLocalHost(host.hostname) }
          if (local) asking = host to proceed else proceed()
        }
      }
    }
  }
}
