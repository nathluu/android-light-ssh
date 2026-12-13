package qbase.io.lightssh.ui.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * One-shot Ctrl/Alt from the extra-keys row: armed by a tap, cleared when the next key reads it.
 * TerminalView reads each modifier once per key and passes the result along, so clear-on-read is safe.
 */
class StickyModifiers {
  var ctrl by mutableStateOf(false)
  var alt by mutableStateOf(false)

  fun consumeCtrl(): Boolean = ctrl.also { ctrl = false }

  fun consumeAlt(): Boolean = alt.also { alt = false }
}
