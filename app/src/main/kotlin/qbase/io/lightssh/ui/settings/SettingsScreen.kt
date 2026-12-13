package qbase.io.lightssh.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import qbase.io.lightssh.R
import qbase.io.lightssh.appContainer
import qbase.io.lightssh.data.Settings

private val SCROLLBACK_STEPS = listOf(1_000, 2_000, 5_000, 10_000, 20_000, 50_000)

@Composable
fun SettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
  val repository = LocalContext.current.appContainer.settingsRepository
  val settings by repository.settings.collectAsStateWithLifecycle(initialValue = null)
  val scope = rememberCoroutineScope()
  SettingsScreen(
    settings = settings,
    onChange = { transform -> scope.launch { repository.update(transform) } },
    onBack = onBack,
    modifier = modifier,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
  settings: Settings?,
  onChange: ((Settings) -> Settings) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.settings)) },
        navigationIcon = {
          IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) }
        },
      )
    },
  ) { innerPadding ->
    if (settings == null) return@Scaffold
    Column(Modifier.padding(innerPadding).verticalScroll(rememberScrollState())) {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.setting_font_size, settings.fontSizeSp), style = MaterialTheme.typography.titleSmall)
        Slider(
          value = settings.fontSizeSp.toFloat(),
          onValueChange = { v -> onChange { it.copy(fontSizeSp = v.toInt()) } },
          valueRange = Settings.FONT_SIZE_RANGE.first.toFloat()..Settings.FONT_SIZE_RANGE.last.toFloat(),
          steps = Settings.FONT_SIZE_RANGE.last - Settings.FONT_SIZE_RANGE.first - 1,
        )
        Text("user@host:~$ ls -la", fontFamily = FontFamily.Monospace, fontSize = settings.fontSizeSp.sp)
      }
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val index = SCROLLBACK_STEPS.indexOfFirst { it >= settings.scrollbackLines }.let { if (it < 0) SCROLLBACK_STEPS.lastIndex else it }
        Text(pluralStringResource(R.plurals.setting_scrollback, SCROLLBACK_STEPS[index], SCROLLBACK_STEPS[index]), style = MaterialTheme.typography.titleSmall)
        Slider(
          value = index.toFloat(),
          onValueChange = { v -> onChange { it.copy(scrollbackLines = SCROLLBACK_STEPS[v.toInt()]) } },
          valueRange = 0f..SCROLLBACK_STEPS.lastIndex.toFloat(),
          steps = SCROLLBACK_STEPS.size - 2,
        )
        Text(stringResource(R.string.setting_scrollback_hint), style = MaterialTheme.typography.bodySmall)
      }
      SwitchRow(
        title = stringResource(R.string.setting_keep_screen_on),
        checked = settings.keepScreenOn,
        onCheckedChange = { v -> onChange { it.copy(keepScreenOn = v) } },
      )
      SwitchRow(
        title = stringResource(R.string.setting_secure_screen),
        subtitle = stringResource(R.string.setting_secure_screen_hint),
        checked = settings.secureScreen,
        onCheckedChange = { v -> onChange { it.copy(secureScreen = v) } },
      )
    }
  }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, subtitle: String? = null) {
  ListItem(
    headlineContent = { Text(title) },
    supportingContent = subtitle?.let { { Text(it) } },
    trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
    modifier = Modifier.fillMaxWidth(),
  )
}
