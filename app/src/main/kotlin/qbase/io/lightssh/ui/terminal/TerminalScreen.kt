package qbase.io.lightssh.ui.terminal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import qbase.io.lightssh.R
import qbase.io.lightssh.appContainer
import qbase.io.lightssh.data.Settings
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.SessionState
import qbase.io.lightssh.ui.common.PasswordDialog
import qbase.io.lightssh.ssh.SshException
import qbase.io.lightssh.ui.common.rememberLocalNetworkGate
import qbase.io.lightssh.ui.common.sshErrorText
import qbase.io.lightssh.session.LocalNetworkPermission

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(sessionId: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
  val container = LocalContext.current.appContainer
  val manager = container.sessionManager
  val sessions by manager.sessions.collectAsStateWithLifecycle()
  val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = Settings())
  val scope = rememberCoroutineScope()
  val info = sessions.firstOrNull { it.id == sessionId }
  val controller = remember(sessionId, info != null) { manager.controller(sessionId) }
  var askPassword by remember { mutableStateOf(false) }
  var showLog by remember { mutableStateOf(false) }
  val connectionLog = remember(sessionId, info != null) { manager.connectionLog(sessionId) }
  val sessionState = info?.state
  // §8.2.1: a rejected (or missing) password asks again; Remember stays ticked if a saved one was rejected.
  val savedPasswordRejected = ((sessionState as? SessionState.Disconnected)?.reason as? SshException.AuthFailed)?.savedPasswordForgotten == true
  LaunchedEffect(sessionState) {
    if (info?.host?.auth == AuthMethod.Password && (sessionState as? SessionState.Disconnected)?.reason is SshException.AuthFailed) askPassword = true
  }

  val view = LocalView.current
  androidx.compose.runtime.DisposableEffect(settings.keepScreenOn) {
    view.keepScreenOn = settings.keepScreenOn
    onDispose { view.keepScreenOn = false }
  }

  val localNetwork = rememberLocalNetworkGate()
  val reconnect: () -> Unit = {
    info?.host?.let { host ->
      localNetwork.check(host) {
        if (host.auth == AuthMethod.Password) {
          scope.launch { if (container.passwordStore.has(host.id)) manager.reconnect(sessionId, null) else askPassword = true }
        } else {
          manager.reconnect(sessionId, null)
        }
      }
    }
  }
  val context = LocalContext.current

  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        title = { Text(info?.title?.takeIf { it.isNotBlank() } ?: info?.host?.label.orEmpty(), maxLines = 1) },
        navigationIcon = {
          IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) }
        },
        actions = {
          when (info?.state) {
            SessionState.Connected, SessionState.Connecting ->
              TextButton(onClick = { manager.disconnect(sessionId) }) { Text(stringResource(R.string.disconnect)) }
            is SessionState.Disconnected -> TextButton(onClick = reconnect) { Text(stringResource(R.string.reconnect)) }
            null -> Unit
          }
          if (connectionLog != null) {
            IconButton(onClick = { showLog = true }) { Icon(painterResource(R.drawable.ic_log), stringResource(R.string.connection_log)) }
          }
          IconButton(
            onClick = {
              manager.close(sessionId)
              onBack()
            }
          ) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close_session))
          }
        },
      )
    },
  ) { innerPadding ->
    if (info == null || controller == null) {
      Box(Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.session_not_found))
      }
      return@Scaffold
    }
    Column(Modifier.padding(innerPadding).fillMaxSize()) {
      when (val state = info.state) {
        SessionState.Connecting -> {
          LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        is SessionState.Disconnected ->
          Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(sshErrorText(state.reason), color = MaterialTheme.colorScheme.onErrorContainer)
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = reconnect) { Text(stringResource(R.string.reconnect)) }
                if (state.reason is SshException.LocalNetworkBlocked) {
                  OutlinedButton(onClick = { context.startActivity(LocalNetworkPermission.settingsIntent(context)) }) {
                    Text(stringResource(R.string.app_settings))
                  }
                }
                if (connectionLog != null) OutlinedButton(onClick = { showLog = true }) { Text(stringResource(R.string.connection_log)) }
              }
            }
          }
        SessionState.Connected -> Unit
      }
      TerminalPane(
        controller = controller,
        fontSizeSp = settings.fontSizeSp,
        onFontSizeChange = { bigger ->
          scope.launch { container.settingsRepository.update { it.copy(fontSizeSp = it.fontSizeSp + if (bigger) 1 else -1) } }
        },
        onTitleChanged = { title -> manager.setTitle(sessionId, title) },
        onSessionFinished = {},
        modifier = Modifier.weight(1f),
      )
    }
  }

  if (showLog && connectionLog != null) {
    ConnectionLogDialog(connectionLog, title = info?.host?.displayAddress.orEmpty(), onDismiss = { showLog = false })
  }

  if (askPassword && info != null) {
    PasswordDialog(key = "reconnect-$sessionId", address = info.host.displayAddress, rememberInitial = savedPasswordRejected) { secret, remember ->
      askPassword = false
      if (secret != null) manager.reconnect(sessionId, secret, remember)
    }
  }
}
