package qbase.io.lightssh.ui.hosts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import qbase.io.lightssh.R
import qbase.io.lightssh.appContainer
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.ui.theme.LightSSHTheme

@Composable
fun HostListScreen(
  onAddHost: () -> Unit,
  onEditHost: (String) -> Unit,
  onConnect: (HostProfile) -> Unit,
  onOpenKeys: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val container = LocalContext.current.appContainer
  val viewModel: HostListViewModel = viewModel { HostListViewModel(container.hostRepository) }
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  HostListScreen(
    uiState = uiState,
    onAddHost = onAddHost,
    onEditHost = onEditHost,
    onDeleteHost = viewModel::delete,
    onConnect = onConnect,
    onOpenKeys = onOpenKeys,
    modifier = modifier,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HostListScreen(
  uiState: HostListUiState,
  onAddHost: () -> Unit,
  onEditHost: (String) -> Unit,
  onDeleteHost: (String) -> Unit,
  onConnect: (HostProfile) -> Unit,
  onOpenKeys: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var pendingDelete by remember { mutableStateOf<HostProfile?>(null) }

  Scaffold(
    modifier = modifier,
    topBar = {
      CenterAlignedTopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        actions = {
          IconButton(onClick = onOpenKeys) {
            Icon(painterResource(R.drawable.ic_key), contentDescription = stringResource(R.string.keys))
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            titleContentColor = MaterialTheme.colorScheme.primary,
          ),
      )
    },
    floatingActionButton = {
      FloatingActionButton(onClick = onAddHost) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.add_host))
      }
    },
  ) { innerPadding ->
    val contentModifier = Modifier.padding(innerPadding).fillMaxSize()
    when (uiState) {
      HostListUiState.Loading ->
        Box(contentModifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      is HostListUiState.Error ->
        Box(contentModifier, contentAlignment = Alignment.Center) { Text(stringResource(R.string.error_loading_hosts)) }
      is HostListUiState.Loaded ->
        if (uiState.hosts.isEmpty()) {
          Box(contentModifier, contentAlignment = Alignment.Center) { Text(stringResource(R.string.no_hosts)) }
        } else {
          LazyColumn(contentModifier) {
            items(uiState.hosts, key = { it.id }) { host ->
              HostRow(
                host = host,
                onClick = { onConnect(host) },
                onEdit = { onEditHost(host.id) },
                onDelete = { pendingDelete = host },
              )
            }
          }
        }
    }
  }

  pendingDelete?.let { host ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text(stringResource(R.string.delete_host_title)) },
      text = { Text(stringResource(R.string.delete_host_message, host.label)) },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteHost(host.id)
            pendingDelete = null
          }
        ) {
          Text(stringResource(R.string.delete))
        }
      },
      dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HostRow(host: HostProfile, onClick: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
  var menuOpen by remember { mutableStateOf(false) }
  Box {
    ListItem(
      modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = { menuOpen = true }),
      headlineContent = { Text(host.label) },
      supportingContent = { Text(host.displayAddress) },
    )
    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
      DropdownMenuItem(
        text = { Text(stringResource(R.string.edit)) },
        onClick = {
          menuOpen = false
          onEdit()
        },
      )
      DropdownMenuItem(
        text = { Text(stringResource(R.string.delete)) },
        onClick = {
          menuOpen = false
          onDelete()
        },
      )
    }
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun HostListScreenPreview() {
  LightSSHTheme {
    HostListScreen(
      uiState =
        HostListUiState.Loaded(
          listOf(HostProfile(id = "1", label = "Home server", hostname = "192.168.1.10", username = "pi"))
        ),
      onAddHost = {},
      onEditHost = {},
      onDeleteHost = {},
      onConnect = {},
      onOpenKeys = {},
    )
  }
}
