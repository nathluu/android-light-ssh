package qbase.io.lightssh.ui.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalSessionClient
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView
import qbase.io.lightssh.session.TerminalSessionController

/**
 * Hosts Termux's [TerminalView] for a controller that lives in SessionManager (DESIGN.md §6.4).
 * Leaving the screen only detaches the view; the session, emulator and scrollback stay alive.
 */
@Composable
fun TerminalPane(
  controller: TerminalSessionController,
  fontSizeSp: Int,
  onFontSizeChange: (bigger: Boolean) -> Unit,
  onTitleChanged: (String?) -> Unit,
  onSessionFinished: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val modifiers = remember { StickyModifiers() }
  var terminalView by remember { mutableStateOf<TerminalView?>(null) }
  val fontPx = with(density) { fontSizeSp.sp.roundToPx() }
  val currentOnFontSizeChange by rememberUpdatedState(onFontSizeChange)
  val currentOnTitleChanged by rememberUpdatedState(onTitleChanged)
  val currentOnFinished by rememberUpdatedState(onSessionFinished)

  DisposableEffect(controller) {
    controller.listener =
      object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
          terminalView?.onScreenUpdated()
        }

        override fun onTitleChanged(changedSession: TerminalSession) = currentOnTitleChanged(changedSession.title)

        override fun onSessionFinished(finishedSession: TerminalSession) = currentOnFinished()

        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
          if (text.isNullOrEmpty()) return
          context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("terminal", text))
        }

        override fun onPasteTextFromClipboard(session: TerminalSession?) {
          val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return
          val text = clip.getItemAt(0)?.coerceToText(context)?.toString() ?: return
          controller.emulator?.paste(text)
        }

        override fun onBell(session: TerminalSession) = Unit

        override fun onColorsChanged(session: TerminalSession) {
          terminalView?.let { view ->
            view.setBackgroundColor(controller.backgroundColor())
            view.invalidate()
          }
        }

        override fun onTerminalCursorStateChange(state: Boolean) = Unit

        override fun getTerminalCursorStyle(): Int? = null

        override fun logError(tag: String?, message: String?) = Unit

        override fun logWarn(tag: String?, message: String?) = Unit

        override fun logInfo(tag: String?, message: String?) = Unit

        override fun logDebug(tag: String?, message: String?) = Unit

        override fun logVerbose(tag: String?, message: String?) = Unit

        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit

        override fun logStackTrace(tag: String?, e: Exception?) = Unit
      }
    onDispose { controller.listener = null }
  }

  Column(modifier.fillMaxSize().imePadding()) {
    AndroidView(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      factory = { ctx ->
        TerminalView(ctx, null).apply {
          setTerminalViewClient(LightTerminalViewClient({ terminalView }, modifiers) { bigger -> currentOnFontSizeChange(bigger) })
          isFocusable = true
          isFocusableInTouchMode = true
          setTextSize(fontPx)
          setBackgroundColor(controller.backgroundColor())
          attachSession(controller)
          terminalView = this
          requestFocus()
        }
      },
      update = { view -> view.setTextSize(fontPx) },
      onRelease = { terminalView = null },
    )
    ExtraKeysRow(
      modifiers = modifiers,
      onKey = { key ->
        val view = terminalView
        when (key) {
          ExtraKey.Ctrl -> modifiers.ctrl = !modifiers.ctrl
          ExtraKey.Alt -> modifiers.alt = !modifiers.alt
          is ExtraKey.Key -> view?.onKeyDown(key.keyCode, KeyEvent(KeyEvent.ACTION_DOWN, key.keyCode))
          is ExtraKey.Text -> key.text.codePoints().forEach { cp -> view?.inputCodePoint(cp, false, false) }
        }
      },
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

/**
 * Termux's renderer paints only cells whose background differs from the palette default, so the
 * view itself must carry that default (it follows OSC 11 changes via onColorsChanged). Without it
 * the app's light theme shows through and colors meant for a dark terminal become unreadable.
 */
private fun TerminalSessionController.backgroundColor(): Int =
  emulator?.mColors?.mCurrentColors?.get(TextStyle.COLOR_INDEX_BACKGROUND)
    ?: TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_BACKGROUND]
