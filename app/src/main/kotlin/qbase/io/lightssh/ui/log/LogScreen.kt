package qbase.io.lightssh.ui.log

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import qbase.io.lightssh.R
import qbase.io.lightssh.appContainer
import qbase.io.lightssh.logging.AppLog
import qbase.io.lightssh.logging.AppLogBuffer
import qbase.io.lightssh.logging.LogLevel
import qbase.io.lightssh.ui.common.copyToClipboard
import qbase.io.lightssh.ui.common.formatLogTime
import qbase.io.lightssh.ui.common.levelColor
import qbase.io.lightssh.ui.common.shareText
import qbase.io.lightssh.ui.theme.LightSSHTheme

/** App-wide log (DESIGN.md §9.2), opened from the host list's top bar. */
@Composable
fun LogScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val container = context.appContainer
  val viewModel: LogViewModel = viewModel { LogViewModel(AppLog.buffer, container.crashStore) }
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val chooserTitle = stringResource(R.string.log_share_chooser)
  LogScreen(
    uiState = uiState,
    onBack = onBack,
    onProblemsOnlyChange = viewModel::setProblemsOnly,
    onCopy = { copyToClipboard(context, "Light SSH log", viewModel.exportText()) },
    onShare = { shareText(context, "Light SSH log", viewModel.exportText(), chooserTitle) },
    onClear = viewModel::clear,
    onDismissCrash = viewModel::dismissCrash,
    modifier = modifier,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LogScreen(
  uiState: LogUiState,
  onBack: () -> Unit,
  onProblemsOnlyChange: (Boolean) -> Unit,
  onCopy: () -> Unit,
  onShare: () -> Unit,
  onClear: () -> Unit,
  onDismissCrash: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuOpen by remember { mutableStateOf(false) }
  val hasContent = uiState.entries.isNotEmpty() || uiState.lastCrash != null
  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.log)) },
        navigationIcon = {
          IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) }
        },
        actions = {
          IconButton(onClick = onShare, enabled = hasContent) { Icon(painterResource(R.drawable.ic_share), stringResource(R.string.share)) }
          Box {
            IconButton(onClick = { menuOpen = true }) { Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.log_more)) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.copy)) },
                enabled = hasContent,
                onClick = {
                  menuOpen = false
                  onCopy()
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.log_clear)) },
                onClick = {
                  menuOpen = false
                  onClear()
                },
              )
            }
          }
        },
      )
    },
  ) { innerPadding ->
    Column(Modifier.padding(innerPadding).fillMaxSize()) {
      uiState.lastCrash?.let { CrashCard(it, onDismissCrash) }
      Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !uiState.problemsOnly, onClick = { onProblemsOnlyChange(false) }, label = { Text(stringResource(R.string.log_filter_all)) })
        FilterChip(
          selected = uiState.problemsOnly,
          onClick = { onProblemsOnlyChange(true) },
          label = { Text(stringResource(R.string.log_filter_problems)) },
        )
      }
      Text(
        stringResource(R.string.log_hint),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 16.dp),
      )
      HorizontalDivider(Modifier.padding(top = 8.dp))
      if (uiState.entries.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.log_empty)) }
      } else {
        LogLines(uiState.entries, Modifier.weight(1f))
      }
    }
  }
}

/** Follows new lines while the list is scrolled to the end. */
@Composable
private fun LogLines(entries: List<AppLogBuffer.Entry>, modifier: Modifier = Modifier) {
  val listState = rememberLazyListState()
  val atEnd by remember {
    derivedStateOf {
      val info = listState.layoutInfo
      (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 2
    }
  }
  LaunchedEffect(entries.size) { if (atEnd && entries.isNotEmpty()) listState.scrollToItem(entries.lastIndex) }
  LazyColumn(modifier.fillMaxWidth().padding(horizontal = 12.dp), state = listState) {
    items(entries) { entry ->
      Text(
        "${formatLogTime(entry.timeMillis)} [${entry.source}] ${entry.message}",
        fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.bodySmall,
        color = levelColor(entry.level),
        modifier = Modifier.padding(vertical = 2.dp),
      )
    }
  }
}

@Composable
private fun CrashCard(report: String, onDismiss: () -> Unit) {
  var expanded by rememberSaveable { mutableStateOf(false) }
  Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(stringResource(R.string.log_crash_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
      if (expanded) {
        Text(
          report,
          fontFamily = FontFamily.Monospace,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
        )
      } else {
        // The exception line: first line of the stack trace, after the two header lines.
        Text(
          report.lineSequence().drop(3).firstOrNull().orEmpty(),
          fontFamily = FontFamily.Monospace,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          maxLines = 2,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { expanded = !expanded }) { Text(stringResource(if (expanded) R.string.log_crash_hide else R.string.log_crash_show)) }
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.log_crash_dismiss)) }
      }
    }
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun LogScreenPreview() {
  LightSSHTheme {
    LogScreen(
      uiState =
        LogUiState(
          entries =
            listOf(
              AppLogBuffer.Entry(0, LogLevel.INFO, "app", "Started: Light SSH 1.0 on Android 17"),
              AppLogBuffer.Entry(0, LogLevel.INFO, "Home server", "Connecting to pi@192.168.1.11:22 (timeout 15 s)"),
              AppLogBuffer.Entry(0, LogLevel.ERROR, "Home server", "Failed: Connection timed out"),
            ),
          lastCrash = "Crash at 2026-12-15T10:00:00Z on thread \"main\"\nLight SSH 1.0\n\njava.lang.IllegalStateException: boom\n\tat x.y(z.kt:1)",
        ),
      onBack = {},
      onProblemsOnlyChange = {},
      onCopy = {},
      onShare = {},
      onClear = {},
      onDismissCrash = {},
    )
  }
}
