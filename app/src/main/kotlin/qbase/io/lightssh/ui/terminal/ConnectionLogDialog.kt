package qbase.io.lightssh.ui.terminal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import qbase.io.lightssh.R
import qbase.io.lightssh.ui.common.copyToClipboard
import qbase.io.lightssh.ui.common.formatLogTime
import qbase.io.lightssh.ui.common.levelColor
import qbase.io.lightssh.ssh.ConnectionLog

/** Shows a session's [ConnectionLog] (DESIGN.md §9.1), following new lines, with Copy. */
@Composable
fun ConnectionLogDialog(log: ConnectionLog, title: String, onDismiss: () -> Unit) {
  val lines by log.lines.collectAsStateWithLifecycle()
  val context = LocalContext.current
  ConnectionLogDialog(lines = lines, onCopy = { copyToClipboard(context, title, formatLog(title, lines)) }, onDismiss = onDismiss)
}

@Composable
internal fun ConnectionLogDialog(lines: List<ConnectionLog.Line>, onCopy: () -> Unit, onDismiss: () -> Unit) {
  val listState = rememberLazyListState()
  LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.connection_log)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.connection_log_hint), style = MaterialTheme.typography.bodySmall)
        if (lines.isEmpty()) {
          Text(stringResource(R.string.connection_log_empty))
        } else {
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), state = listState) {
            itemsIndexed(lines) { _, line ->
              Text(
                "${formatLogTime(line.timeMillis)} ${line.message}",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                color = levelColor(line.level),
              )
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onCopy, enabled = lines.isNotEmpty()) { Text(stringResource(R.string.copy)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
  )
}

internal fun formatLog(title: String, lines: List<ConnectionLog.Line>): String =
  buildString {
    appendLine("Light SSH connection log: $title")
    lines.forEach { appendLine("${formatLogTime(it.timeMillis)} ${it.level.name.padEnd(5)} ${it.message}") }
  }
