package qbase.io.lightssh.ui.terminal

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/** Input policy for the terminal view. Logging is dropped so typed text never reaches logcat. */
internal class LightTerminalViewClient(
  private val view: () -> TerminalView?,
  private val modifiers: StickyModifiers,
  private val onFontScale: (bigger: Boolean) -> Unit,
) : TerminalViewClient {
  private var scaleAccumulator = 1f

  override fun onScale(scale: Float): Float {
    scaleAccumulator = scale
    if (scale < 0.9f || scale > 1.1f) {
      onFontScale(scale > 1f)
      scaleAccumulator = 1f
    }
    return scaleAccumulator
  }

  override fun onSingleTapUp(e: MotionEvent?) {
    val v = view() ?: return
    v.requestFocus()
    v.context.getSystemService(InputMethodManager::class.java)?.showSoftInput(v, 0)
  }

  override fun shouldBackButtonBeMappedToEscape() = false

  // Character-based input: no autocorrect/suggestions from the IME in a shell.
  override fun shouldEnforceCharBasedInput() = true

  override fun shouldUseCtrlSpaceWorkaround() = false

  override fun isTerminalViewSelected() = true

  override fun copyModeChanged(copyMode: Boolean) = Unit

  override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?) = false

  override fun onKeyUp(keyCode: Int, e: KeyEvent?) = false

  override fun onLongPress(event: MotionEvent?) = false

  override fun readControlKey() = modifiers.consumeCtrl()

  override fun readAltKey() = modifiers.consumeAlt()

  override fun readShiftKey() = false

  override fun readFnKey() = false

  override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?) = false

  override fun onEmulatorSet() = Unit

  override fun logError(tag: String?, message: String?) = Unit

  override fun logWarn(tag: String?, message: String?) = Unit

  override fun logInfo(tag: String?, message: String?) = Unit

  override fun logDebug(tag: String?, message: String?) = Unit

  override fun logVerbose(tag: String?, message: String?) = Unit

  override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit

  override fun logStackTrace(tag: String?, e: Exception?) = Unit
}
