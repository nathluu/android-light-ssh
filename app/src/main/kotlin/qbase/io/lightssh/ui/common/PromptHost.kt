package qbase.io.lightssh.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import qbase.io.lightssh.R
import qbase.io.lightssh.ssh.PromptRequest
import qbase.io.lightssh.ssh.PromptResponse
import qbase.io.lightssh.ssh.UserPrompter

/** Shows the oldest pending connect-time prompt (DESIGN.md §8.3). Placed once, above navigation. */
@Composable
fun PromptHost(prompter: UserPrompter) {
  val pending by prompter.pending.collectAsStateWithLifecycle()
  val prompt = pending.firstOrNull() ?: return
  val respond = { response: PromptResponse -> prompter.respond(prompt.id, response) }
  when (val request = prompt.request) {
    is PromptRequest.UnknownHostKey -> UnknownHostKeyDialog(request, respond)
    is PromptRequest.KeyboardInteractive -> KeyboardInteractiveDialog(prompt.id, request, respond)
    is PromptRequest.KeyPassphrase -> SecretDialog(
      key = prompt.id,
      title = stringResource(R.string.key_passphrase_title),
      message = stringResource(R.string.key_passphrase_message, request.keyName),
      label = stringResource(R.string.passphrase),
      onDone = { secret -> respond(if (secret == null) PromptResponse.Reject else PromptResponse.Answers(listOf(secret))) },
    )
  }
}

@Composable
private fun UnknownHostKeyDialog(request: PromptRequest.UnknownHostKey, respond: (PromptResponse) -> Unit) {
  val hostText = if (request.port == 22) request.host else "${request.host}:${request.port}"
  AlertDialog(
    onDismissRequest = { respond(PromptResponse.Reject) },
    title = { Text(stringResource(R.string.unknown_host_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.unknown_host_message, hostText))
        Text(request.keyType, style = MaterialTheme.typography.labelLarge)
        Text(request.fingerprint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.unknown_host_hint), style = MaterialTheme.typography.bodySmall)
      }
    },
    confirmButton = { TextButton(onClick = { respond(PromptResponse.Accept) }) { Text(stringResource(R.string.trust_and_connect)) } },
    dismissButton = { TextButton(onClick = { respond(PromptResponse.Reject) }) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun KeyboardInteractiveDialog(id: Long, request: PromptRequest.KeyboardInteractive, respond: (PromptResponse) -> Unit) {
  val answers = remember(id) { mutableStateListOf(*Array(request.prompts.size) { "" }) }
  AlertDialog(
    onDismissRequest = { respond(PromptResponse.Reject) },
    title = { Text(request.name.ifBlank { stringResource(R.string.authentication_title, request.host) }) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (request.instruction.isNotBlank()) Text(request.instruction)
        request.prompts.forEachIndexed { i, label ->
          val hidden = !request.echo.getOrElse(i) { false }
          OutlinedTextField(
            value = answers[i],
            onValueChange = { answers[i] = it },
            label = { Text(label.trim()) },
            singleLine = true,
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (hidden) KeyboardType.Password else KeyboardType.Text),
          )
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { respond(PromptResponse.Answers(answers.map { it.toCharArray() })) }) { Text(stringResource(R.string.ok)) }
    },
    dismissButton = { TextButton(onClick = { respond(PromptResponse.Reject) }) { Text(stringResource(R.string.cancel)) } },
  )
}

/** A single hidden-text prompt. [onDone] gets null on cancel. */
@Composable
fun SecretDialog(key: Any, title: String, message: String, label: String, onDone: (CharArray?) -> Unit) =
  SecretDialogContent(key, title, message, label, rememberInitial = null) { secret, _ -> onDone(secret) }

/**
 * SSH password prompt with a "Remember password" checkbox (DESIGN.md §8.2.1). [onDone] gets a null
 * password on cancel; with remember = true the password is saved once the server accepts it.
 */
@Composable
fun PasswordDialog(key: Any, address: String, rememberInitial: Boolean, onDone: (password: CharArray?, remember: Boolean) -> Unit) =
  SecretDialogContent(
    key = key,
    title = stringResource(R.string.password_title),
    message = stringResource(R.string.password_message, address),
    label = stringResource(R.string.password_title),
    rememberInitial = rememberInitial,
    onDone = onDone,
  )

/** [rememberInitial] null hides the "Remember password" checkbox. */
@Composable
private fun SecretDialogContent(
  key: Any,
  title: String,
  message: String,
  label: String,
  rememberInitial: Boolean?,
  onDone: (CharArray?, Boolean) -> Unit,
) {
  var value by remember(key) { mutableStateOf("") }
  var rememberIt by remember(key) { mutableStateOf(rememberInitial == true) }
  AlertDialog(
    onDismissRequest = { onDone(null, false) },
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(message)
        OutlinedTextField(
          value = value,
          onValueChange = { value = it },
          label = { Text(label) },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        if (rememberInitial != null) {
          Row(
            Modifier.fillMaxWidth().toggleable(value = rememberIt, role = Role.Checkbox, onValueChange = { rememberIt = it }),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(checked = rememberIt, onCheckedChange = null)
            Text(stringResource(R.string.remember_password), Modifier.padding(start = 8.dp))
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = { onDone(value.toCharArray(), rememberIt) }) { Text(stringResource(R.string.ok)) } },
    dismissButton = { TextButton(onClick = { onDone(null, false) }) { Text(stringResource(R.string.cancel)) } },
  )
}
