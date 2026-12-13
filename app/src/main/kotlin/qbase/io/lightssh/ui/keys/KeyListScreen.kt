package qbase.io.lightssh.ui.keys

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import qbase.io.lightssh.R
import qbase.io.lightssh.appContainer
import qbase.io.lightssh.model.KeyType
import qbase.io.lightssh.model.SshKey
import qbase.io.lightssh.security.KeyCodec

private const val MAX_KEY_FILE_BYTES = 64 * 1024

@Composable
fun KeyListScreen(onOpenKey: (String) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val container = context.appContainer
  val viewModel: KeyListViewModel = viewModel { KeyListViewModel(container.keyManager) }
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val keys by viewModel.keys.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  var readFailed by remember { mutableStateOf(false) }

  val picker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        val result =
          withContext(Dispatchers.IO) {
            runCatching {
              val name =
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                  if (c.moveToFirst()) c.getString(0) else null
                }
              val bytes =
                context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_KEY_FILE_BYTES + 1) }
                  ?: error("unreadable")
              check(bytes.size <= MAX_KEY_FILE_BYTES) { "too large" }
              bytes to (name ?: "Imported key")
            }
          }
        result.fold(onSuccess = { (bytes, name) -> viewModel.beginImport(bytes, name) }, onFailure = { readFailed = true })
      }
    }

  KeyListScreen(
    keys = keys,
    uiState = uiState,
    onOpenKey = onOpenKey,
    onBack = onBack,
    onGenerate = viewModel::generate,
    onImportFile = { picker.launch(arrayOf("*/*")) },
    onImportText = { text -> viewModel.beginImport(text.toByteArray(Charsets.UTF_8), "Imported key") },
    onConfirmImport = viewModel::confirmImport,
    onCancelImport = viewModel::clearImport,
    onDismissGenerateError = viewModel::dismissGenerateError,
    modifier = modifier,
  )

  if (readFailed) {
    AlertDialog(
      onDismissRequest = { readFailed = false },
      text = { Text(stringResource(R.string.key_file_unreadable)) },
      confirmButton = { TextButton(onClick = { readFailed = false }) { Text(stringResource(R.string.ok)) } },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeyListScreen(
  keys: List<SshKey>?,
  uiState: KeyListUiState,
  onOpenKey: (String) -> Unit,
  onBack: () -> Unit,
  onGenerate: (String, KeyType, Int?) -> Unit,
  onImportFile: () -> Unit,
  onImportText: (String) -> Unit,
  onConfirmImport: (String, CharArray?, Boolean) -> Unit,
  onCancelImport: () -> Unit,
  onDismissGenerateError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var fabMenu by remember { mutableStateOf(false) }
  var showGenerate by remember { mutableStateOf(false) }
  var showPaste by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.keys)) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
      )
    },
    floatingActionButton = {
      Box {
        FloatingActionButton(onClick = { fabMenu = true }) {
          Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.add_key))
        }
        DropdownMenu(expanded = fabMenu, onDismissRequest = { fabMenu = false }) {
          DropdownMenuItem(text = { Text(stringResource(R.string.generate_key)) }, onClick = { fabMenu = false; showGenerate = true })
          DropdownMenuItem(text = { Text(stringResource(R.string.import_key_file)) }, onClick = { fabMenu = false; onImportFile() })
          DropdownMenuItem(text = { Text(stringResource(R.string.import_key_paste)) }, onClick = { fabMenu = false; showPaste = true })
        }
      }
    },
  ) { innerPadding ->
    Column(Modifier.padding(innerPadding).fillMaxSize()) {
      if (uiState.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
      when {
        keys == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        keys.isEmpty() ->
          Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Text(stringResource(R.string.no_keys)) }
        else ->
          LazyColumn {
            items(keys, key = { it.id }) { key ->
              ListItem(
                modifier = Modifier.clickable { onOpenKey(key.id) },
                headlineContent = { Text(key.name) },
                supportingContent = {
                  Text(key.fingerprintSha256, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                },
                trailingContent = { Text(keyTypeLabel(key)) },
              )
            }
          }
      }
    }
  }

  if (showGenerate) {
    GenerateKeyDialog(
      onDismiss = { showGenerate = false },
      onGenerate = { name, type, bits ->
        showGenerate = false
        onGenerate(name, type, bits)
      },
    )
  }
  if (showPaste) {
    PasteKeyDialog(
      onDismiss = { showPaste = false },
      onConfirm = {
        showPaste = false
        onImportText(it)
      },
    )
  }
  uiState.import?.let { request ->
    ImportKeyDialog(request = request, busy = uiState.busy, onConfirm = onConfirmImport, onCancel = onCancelImport)
  }
  if (uiState.generateFailed) {
    AlertDialog(
      onDismissRequest = onDismissGenerateError,
      text = { Text(stringResource(R.string.generate_failed)) },
      confirmButton = { TextButton(onClick = onDismissGenerateError) { Text(stringResource(R.string.ok)) } },
    )
  }
}

internal fun keyTypeLabel(key: SshKey): String =
  when (key.type) {
    KeyType.ED25519 -> "Ed25519"
    KeyType.RSA -> "RSA ${key.bits ?: ""}".trim()
    KeyType.ECDSA -> "ECDSA ${key.bits ?: ""}".trim()
  }

@Composable
private fun GenerateKeyDialog(onDismiss: () -> Unit, onGenerate: (String, KeyType, Int?) -> Unit) {
  var name by remember { mutableStateOf("") }
  var type by remember { mutableStateOf(KeyType.ED25519) }
  var rsaBits by remember { mutableIntStateOf(KeyCodec.DEFAULT_RSA_BITS) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.generate_key)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.key_name)) }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(selected = type == KeyType.ED25519, onClick = { type = KeyType.ED25519 }, label = { Text("Ed25519") })
          FilterChip(selected = type == KeyType.RSA, onClick = { type = KeyType.RSA }, label = { Text("RSA") })
        }
        if (type == KeyType.RSA) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyCodec.RSA_SIZES.forEach { bits ->
              FilterChip(selected = rsaBits == bits, onClick = { rsaBits = bits }, label = { Text("$bits") })
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { onGenerate(name, type, if (type == KeyType.RSA) rsaBits else null) }) {
        Text(stringResource(R.string.generate))
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun PasteKeyDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
  var text by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.import_key_paste)) },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(stringResource(R.string.private_key)) },
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        minLines = 6,
        maxLines = 10,
      )
    },
    confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.next)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun ImportKeyDialog(
  request: ImportRequest,
  busy: Boolean,
  onConfirm: (String, CharArray?, Boolean) -> Unit,
  onCancel: () -> Unit,
) {
  var name by remember(request) { mutableStateOf(request.name) }
  var passphrase by remember(request) { mutableStateOf("") }
  var keep by remember(request) { mutableStateOf(false) }
  AlertDialog(
    onDismissRequest = onCancel,
    title = { Text(stringResource(R.string.import_key)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.key_name)) }, singleLine = true)
        if (request.needsPassphrase) {
          OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            label = { Text(stringResource(R.string.passphrase)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            isError = request.error == ImportError.WRONG_PASSPHRASE,
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = keep, onCheckedChange = { keep = it })
            Text(stringResource(R.string.keep_passphrase))
          }
        }
        request.error?.let { Text(importErrorText(it), color = MaterialTheme.colorScheme.error) }
      }
    },
    confirmButton = {
      TextButton(
        enabled = !busy,
        onClick = { onConfirm(name, if (request.needsPassphrase) passphrase.toCharArray() else null, keep) },
      ) {
        Text(stringResource(R.string.import_action))
      }
    },
    dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun importErrorText(error: ImportError): String =
  stringResource(
    when (error) {
      ImportError.UNRECOGNIZED -> R.string.import_error_unrecognized
      ImportError.WRONG_PASSPHRASE -> R.string.import_error_wrong_passphrase
      ImportError.UNSUPPORTED -> R.string.import_error_unsupported
      ImportError.FAILED -> R.string.import_error_failed
    }
  )
