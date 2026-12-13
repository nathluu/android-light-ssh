package qbase.io.lightssh

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import qbase.io.lightssh.ui.hosts.HostEditScreen
import qbase.io.lightssh.ui.hosts.HostListScreen

@Composable
fun MainNavigation() {
  val backStack = rememberNavBackStack(HostList)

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
            onConnect = { /* M5: SessionManager.open → Terminal(sessionId) */ },
          )
        }
        entry<HostEdit> { key -> HostEditScreen(hostId = key.hostId, onDone = { backStack.removeLastOrNull() }) }
      },
  )
}
