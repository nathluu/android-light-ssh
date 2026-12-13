package qbase.io.lightssh.ui.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import qbase.io.lightssh.R
import qbase.io.lightssh.data.InMemoryHostRepository
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.ui.theme.LightSSHTheme

@Composable
fun MainScreen(
  onItemClick: (NavKey) -> Unit,
  modifier: Modifier = Modifier,
  viewModel: MainScreenViewModel = viewModel { MainScreenViewModel(InMemoryHostRepository()) },
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  when (val state = uiState) {
    MainScreenUiState.Loading ->
      Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
      }
    is MainScreenUiState.Success -> MainScreen(hosts = state.hosts, modifier = modifier)
    is MainScreenUiState.Error -> Text(stringResource(R.string.error_loading_hosts, state.throwable.message.orEmpty()))
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainScreen(hosts: List<HostProfile>, modifier: Modifier = Modifier) {
  Scaffold(
    modifier = modifier,
    topBar = {
      CenterAlignedTopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            titleContentColor = MaterialTheme.colorScheme.primary,
          ),
      )
    },
    // TODO: FloatingActionButton to add a host.
  ) { innerPadding ->
    if (hosts.isEmpty()) {
      Box(Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.no_hosts))
      }
    } else {
      LazyColumn(Modifier.padding(innerPadding)) {
        items(hosts, key = { it.id }) { host ->
          // TODO: navigate to a terminal screen on click.
          ListItem(headlineContent = { Text(host.label) }, supportingContent = { Text(host.displayAddress) })
        }
      }
    }
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun MainScreenPreview() {
  LightSSHTheme {
    MainScreen(listOf(HostProfile(id = "1", label = "Home server", host = "192.168.1.10", username = "pi")))
  }
}
