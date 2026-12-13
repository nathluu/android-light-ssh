package qbase.io.lightssh.ui.terminal

import android.view.KeyEvent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

sealed interface ExtraKey {
  val label: String

  data class Key(override val label: String, val keyCode: Int) : ExtraKey

  data class Text(override val label: String, val text: String) : ExtraKey

  data object Ctrl : ExtraKey {
    override val label = "CTRL"
  }

  data object Alt : ExtraKey {
    override val label = "ALT"
  }
}

val DEFAULT_EXTRA_KEYS: List<ExtraKey> =
  listOf(
    ExtraKey.Key("ESC", KeyEvent.KEYCODE_ESCAPE),
    ExtraKey.Key("TAB", KeyEvent.KEYCODE_TAB),
    ExtraKey.Ctrl,
    ExtraKey.Alt,
    ExtraKey.Key("←", KeyEvent.KEYCODE_DPAD_LEFT),
    ExtraKey.Key("↓", KeyEvent.KEYCODE_DPAD_DOWN),
    ExtraKey.Key("↑", KeyEvent.KEYCODE_DPAD_UP),
    ExtraKey.Key("→", KeyEvent.KEYCODE_DPAD_RIGHT),
    ExtraKey.Key("HOME", KeyEvent.KEYCODE_MOVE_HOME),
    ExtraKey.Key("END", KeyEvent.KEYCODE_MOVE_END),
    ExtraKey.Key("PGUP", KeyEvent.KEYCODE_PAGE_UP),
    ExtraKey.Key("PGDN", KeyEvent.KEYCODE_PAGE_DOWN),
    ExtraKey.Text("|", "|"),
    ExtraKey.Text("-", "-"),
    ExtraKey.Text("/", "/"),
    ExtraKey.Text("~", "~"),
  )

@Composable
fun ExtraKeysRow(
  modifiers: StickyModifiers,
  onKey: (ExtraKey) -> Unit,
  modifier: Modifier = Modifier,
  keys: List<ExtraKey> = DEFAULT_EXTRA_KEYS,
) {
  Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainer) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
      keys.forEach { key ->
        val armed = (key == ExtraKey.Ctrl && modifiers.ctrl) || (key == ExtraKey.Alt && modifiers.alt)
        val content: @Composable () -> Unit = { Text(key.label, fontFamily = FontFamily.Monospace) }
        val m = Modifier.height(40.dp).widthIn(min = 44.dp)
        when {
          armed -> FilledTonalButton(onClick = { onKey(key) }, modifier = m) { content() }
          else -> TextButton(onClick = { onKey(key) }, modifier = m) { content() }
        }
      }
    }
  }
}
