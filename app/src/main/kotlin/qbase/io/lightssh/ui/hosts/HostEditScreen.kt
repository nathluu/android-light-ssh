package qbase.io.lightssh.ui.hosts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import qbase.io.lightssh.R
import qbase.io.lightssh.appContainer
import qbase.io.lightssh.model.SshKey
import qbase.io.lightssh.ui.theme.LightSSHTheme

@Composable
fun HostEditScreen(hostId: String?, onDone: () -> Unit, modifier: Modifier = Modifier) {
  val container = LocalContext.current.appContainer
  val viewModel: HostEditViewModel =
    viewModel(key = "host-edit:$hostId") {
      HostEditViewModel(hostId, container.hostRepository, container.keyRepository, container.knownHostRepository, container.passwordStore)
    }
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val keys by viewModel.keys.collectAsStateWithLifecycle()

  LaunchedEffect(uiState.saved) { if (uiState.saved) onDone() }

  HostEditScreen(
    uiState = uiState,
    keys = keys,
    onFormChange = viewModel::onFormChange,
    onSave = viewModel::save,
    onBack = onDone,
    onForgetHostKey = viewModel::forgetHostKey,
    onClearSavedPassword = viewModel::clearSavedPassword,
    modifier = modifier,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HostEditScreen(
  uiState: HostEditUiState,
  keys: List<SshKey>,
  onFormChange: (HostForm) -> Unit,
  onSave: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  onForgetHostKey: () -> Unit = {},
  onClearSavedPassword: () -> Unit = {},
) {
  var confirmForget by remember { mutableStateOf(false) }
  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        title = { Text(stringResource(if (uiState.isNew) R.string.add_host else R.string.edit_host)) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
      )
    },
  ) { innerPadding ->
    if (uiState.loading) {
      Box(Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      return@Scaffold
    }
    val form = uiState.form
    Column(
      modifier = Modifier.padding(innerPadding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      OutlinedTextField(
        value = form.label,
        onValueChange = { onFormChange(form.copy(label = it)) },
        label = { Text(stringResource(R.string.field_label)) },
        placeholder = { Text(stringResource(R.string.field_label_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = form.hostname,
          onValueChange = { onFormChange(form.copy(hostname = it)) },
          label = { Text(stringResource(R.string.field_hostname)) },
          isError = HostEditViewModel.FIELD_HOSTNAME in uiState.errors,
          supportingText = uiState.errors[HostEditViewModel.FIELD_HOSTNAME]?.let { { Text(errorText(it)) } },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
          modifier = Modifier.weight(3f),
        )
        OutlinedTextField(
          value = form.port,
          onValueChange = { onFormChange(form.copy(port = it.filter(Char::isDigit).take(5))) },
          label = { Text(stringResource(R.string.field_port)) },
          isError = HostEditViewModel.FIELD_PORT in uiState.errors,
          supportingText = uiState.errors[HostEditViewModel.FIELD_PORT]?.let { { Text(errorText(it)) } },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
          modifier = Modifier.weight(1f),
        )
      }
      OutlinedTextField(
        value = form.username,
        onValueChange = { onFormChange(form.copy(username = it)) },
        label = { Text(stringResource(R.string.field_username)) },
        isError = HostEditViewModel.FIELD_USERNAME in uiState.errors,
        supportingText = uiState.errors[HostEditViewModel.FIELD_USERNAME]?.let { { Text(errorText(it)) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
      )
      Text(stringResource(R.string.field_auth))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = !form.useKey,
          onClick = { onFormChange(form.copy(useKey = false)) },
          label = { Text(stringResource(R.string.auth_password)) },
        )
        FilterChip(
          selected = form.useKey,
          onClick = { onFormChange(form.copy(useKey = true)) },
          label = { Text(stringResource(R.string.auth_key)) },
        )
      }
      if (form.useKey) {
        KeyPicker(
          keys = keys,
          selectedId = form.keyId,
          onSelect = { onFormChange(form.copy(keyId = it)) },
          error = uiState.errors[HostEditViewModel.FIELD_KEY],
        )
      } else {
        OutlinedTextField(
          value = form.password,
          onValueChange = { onFormChange(form.copy(password = it)) },
          label = { Text(stringResource(R.string.field_password)) },
          supportingText = {
            Text(stringResource(if (uiState.hasSavedPassword) R.string.field_password_saved_hint else R.string.field_password_hint))
          },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
          modifier = Modifier.fillMaxWidth(),
        )
        if (uiState.hasSavedPassword) {
          OutlinedButton(onClick = onClearSavedPassword, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.clear_saved_password))
          }
        }
        if (uiState.passwordCleared) Text(stringResource(R.string.saved_password_cleared))
      }
      Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
      if (uiState.hasSavedHostKey) {
        OutlinedButton(onClick = { confirmForget = true }, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.forget_host_key))
        }
      }
      if (uiState.hostKeyForgotten) Text(stringResource(R.string.host_key_forgotten))
    }
  }
  if (confirmForget) {
    AlertDialog(
      onDismissRequest = { confirmForget = false },
      title = { Text(stringResource(R.string.forget_host_key)) },
      text = { Text(stringResource(R.string.forget_host_key_message)) },
      confirmButton = { TextButton(onClick = { confirmForget = false; onForgetHostKey() }) { Text(stringResource(R.string.delete)) } },
      dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeyPicker(keys: List<SshKey>, selectedId: String?, onSelect: (String) -> Unit, error: FieldError?) {
  var expanded by remember { mutableStateOf(false) }
  val selected = keys.firstOrNull { it.id == selectedId }
  ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
    OutlinedTextField(
      value = selected?.name ?: "",
      onValueChange = {},
      readOnly = true,
      label = { Text(stringResource(R.string.field_key)) },
      placeholder = { Text(stringResource(if (keys.isEmpty()) R.string.no_keys_yet else R.string.choose_key)) },
      isError = error != null,
      supportingText = error?.let { { Text(errorText(it)) } },
      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
      modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
    )
    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      keys.forEach { key ->
        DropdownMenuItem(
          text = { Text("${key.name} (${key.type.id})") },
          onClick = {
            onSelect(key.id)
            expanded = false
          },
        )
      }
    }
  }
}

@Composable
private fun errorText(error: FieldError): String =
  stringResource(
    when (error) {
      FieldError.REQUIRED -> R.string.error_required
      FieldError.INVALID_PORT -> R.string.error_invalid_port
      FieldError.INVALID_HOSTNAME -> R.string.error_invalid_hostname
      FieldError.KEY_REQUIRED -> R.string.error_key_required
    }
  )

@Preview(showBackground = true)
@Composable
private fun HostEditScreenPreview() {
  LightSSHTheme {
    HostEditScreen(
      uiState = HostEditUiState(isNew = true, loading = false, form = HostForm(hostname = "example.com", username = "me")),
      keys = emptyList(),
      onFormChange = {},
      onSave = {},
      onBack = {},
    )
  }
}
