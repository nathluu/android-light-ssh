package qbase.io.lightssh.session

import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient

/**
 * Session callbacks forwarded to whichever UI is attached ([delegate]); dropped while detached.
 * Termux log calls are ignored so terminal content never reaches logcat (DESIGN.md §14).
 */
internal class ForwardingClient : TerminalSessionClient {
  @Volatile var delegate: TerminalSessionClient? = null

  override fun onTextChanged(changedSession: TerminalSession) {
    delegate?.onTextChanged(changedSession)
  }

  override fun onTitleChanged(changedSession: TerminalSession) {
    delegate?.onTitleChanged(changedSession)
  }

  override fun onSessionFinished(finishedSession: TerminalSession) {
    delegate?.onSessionFinished(finishedSession)
  }

  override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
    delegate?.onCopyTextToClipboard(session, text)
  }

  override fun onPasteTextFromClipboard(session: TerminalSession?) {
    delegate?.onPasteTextFromClipboard(session)
  }

  override fun onBell(session: TerminalSession) {
    delegate?.onBell(session)
  }

  override fun onColorsChanged(session: TerminalSession) {
    delegate?.onColorsChanged(session)
  }

  override fun onTerminalCursorStateChange(state: Boolean) {
    delegate?.onTerminalCursorStateChange(state)
  }

  override fun getTerminalCursorStyle(): Int? = delegate?.terminalCursorStyle

  override fun logError(tag: String?, message: String?) = Unit

  override fun logWarn(tag: String?, message: String?) = Unit

  override fun logInfo(tag: String?, message: String?) = Unit

  override fun logDebug(tag: String?, message: String?) = Unit

  override fun logVerbose(tag: String?, message: String?) = Unit

  override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit

  override fun logStackTrace(tag: String?, e: Exception?) = Unit
}
