package qbase.io.lightssh.ui.keys

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import qbase.io.lightssh.R
import qbase.io.lightssh.appContainer

@Composable
fun KeyDetailScreen(keyId: String, onDone: () -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val container = context.appContainer
  val viewModel: KeyDetailViewModel =
    viewModel(key = "key-detail:$keyId") { KeyDetailViewModel(keyId, container.keyManager, container.hostRepository) }
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val clipboard = LocalClipboard.current
  val scope = rememberCoroutineScope()

  LaunchedEffect(uiState.deleted) { if (uiState.deleted) onDone() }

  KeyDetailScreen(
    uiState = uiState,
    onBack = onDone,
    onCopyPublicKey = { text ->
      // Only the public key is ever placed on the clipboard (DESIGN.md §8.1).
      scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("public key", text))) }
    },
    onSharePublicKey = { text ->
      val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
      context.startActivity(Intent.createChooser(send, null))
    },
    onRename = viewModel::rename,
    onDelete = viewModel::delete,
    modifier = modifier,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeyDetailScreen(
  uiState: KeyDetailUiState,
  onBack: () -> Unit,
  onCopyPublicKey: (String) -> Unit,
  onSharePublicKey: (String) -> Unit,
  onRename: (String) -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var renaming by remember { mutableStateOf(false) }
  var confirmDelete by remember { mutableStateOf(false) }
  val key = uiState.key

  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        title = { Text(key?.name ?: "") },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
      )
    },
  ) { innerPadding ->
    when {
      uiState.loading -> Box(Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      key == null ->
        Box(Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.key_not_found)) }
      else ->
        Column(
          Modifier.padding(innerPadding).verticalScroll(rememberScrollState()).padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(keyTypeLabel(key), style = MaterialTheme.typography.titleMedium)
          Text(stringResource(R.string.fingerprint), style = MaterialTheme.typography.labelLarge)
          SelectionContainer { Text(key.fingerprintSha256, fontFamily = FontFamily.Monospace) }
          if (key.hasPassphrase) Text(stringResource(R.string.key_has_passphrase))
          Text(stringResource(R.string.public_key), style = MaterialTheme.typography.labelLarge)
          Card(Modifier.fillMaxWidth()) {
            SelectionContainer {
              Text(
                key.publicKeyOpenSsh,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp),
              )
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onCopyPublicKey(key.publicKeyOpenSsh) }) { Text(stringResource(R.string.copy)) }
            OutlinedButton(onClick = { onSharePublicKey(key.publicKeyOpenSsh) }) { Text(stringResource(R.string.share)) }
          }
          Text(stringResource(R.string.public_key_hint), style = MaterialTheme.typography.bodySmall)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { renaming = true }) { Text(stringResource(R.string.rename)) }
            OutlinedButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.delete)) }
          }
        }
    }
  }

  if (renaming && key != null) {
    var name by remember { mutableStateOf(key.name) }
    AlertDialog(
      onDismissRequest = { renaming = false },
      title = { Text(stringResource(R.string.rename)) },
      text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
      confirmButton = {
        TextButton(onClick = { renaming = false; onRename(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) }
      },
      dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
  if (confirmDelete && key != null) {
    AlertDialog(
      onDismissRequest = { confirmDelete = false },
      title = { Text(stringResource(R.string.delete_key_title)) },
      text = {
        Text(
          if (uiState.usedByHosts > 0) pluralStringResource(R.plurals.delete_key_in_use, uiState.usedByHosts, uiState.usedByHosts)
          else stringResource(R.string.delete_key_message)
        )
      },
      confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.delete)) } },
      dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}
