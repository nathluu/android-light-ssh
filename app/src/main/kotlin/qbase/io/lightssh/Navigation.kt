package qbase.io.lightssh

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.launch
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.ui.common.PasswordDialog
import qbase.io.lightssh.ui.common.rememberLocalNetworkGate
import qbase.io.lightssh.ui.hosts.HostEditScreen
import qbase.io.lightssh.ui.hosts.HostListScreen
import qbase.io.lightssh.ui.keys.KeyDetailScreen
import qbase.io.lightssh.ui.keys.KeyListScreen
import qbase.io.lightssh.ui.log.LogScreen
import qbase.io.lightssh.ui.settings.SettingsScreen
import qbase.io.lightssh.ui.terminal.TerminalScreen

@Composable
fun MainNavigation() {
  val context = LocalContext.current
  val container = context.appContainer
  val backStack = rememberNavBackStack(HostList)
  val scope = rememberCoroutineScope()
  var passwordFor by remember { mutableStateOf<HostProfile?>(null) }
  var askedNotifications by rememberSaveable { mutableStateOf(false) }
  val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  val localNetwork = rememberLocalNetworkGate()

  // DESIGN.md §12 connect flow: (saved or typed password) → SessionManager.open → Terminal(sessionId) right away.
  val open = { host: HostProfile, password: CharArray?, remember: Boolean ->
    if (!askedNotifications && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      askedNotifications = true
      notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) // the service runs either way
    }
    scope.launch {
      val id = container.sessionManager.open(host, password, remember)
      backStack.add(Terminal(id))
    }
    Unit
  }

  NavDisplay(
    backStack = backStack,
    onBack = { backStack.removeLastOrNull() },
    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
    entryProvider =
      entryProvider {
        entry<HostList> {
          HostListScreen(
            onAddHost = { backStack.add(HostEdit(null)) },
            onEditHost = { id -> backStack.add(HostEdit(id)) },
            onConnect = { host ->
              // §8.5: local network access first, so its prompt doesn't collide with the others.
              localNetwork.check(host) {
                if (host.auth != AuthMethod.Password) open(host, null, false)
                else scope.launch { if (container.passwordStore.has(host.id)) open(host, null, false) else passwordFor = host }
              }
            },
            onOpenSession = { id -> backStack.add(Terminal(id)) },
            onOpenKeys = { backStack.add(KeyList) },
            onOpenLog = { backStack.add(AppLogs) },
            onOpenSettings = { backStack.add(Settings) },
          )
        }
        entry<HostEdit> { key -> HostEditScreen(hostId = key.hostId, onDone = { backStack.removeLastOrNull() }) }
        entry<Terminal> { key -> TerminalScreen(sessionId = key.sessionId, onBack = { backStack.removeLastOrNull() }) }
        entry<KeyList> { KeyListScreen(onOpenKey = { id -> backStack.add(KeyDetail(id)) }, onBack = { backStack.removeLastOrNull() }) }
        entry<KeyDetail> { key -> KeyDetailScreen(keyId = key.keyId, onDone = { backStack.removeLastOrNull() }) }
        entry<Settings> { SettingsScreen(onBack = { backStack.removeLastOrNull() }) }
        entry<AppLogs> { LogScreen(onBack = { backStack.removeLastOrNull() }) }
      },
  )

  passwordFor?.let { host ->
    PasswordDialog(key = host.id, address = host.displayAddress, rememberInitial = false) { secret, remember ->
      passwordFor = null
      if (secret != null) open(host, secret, remember)
    }
  }
}
