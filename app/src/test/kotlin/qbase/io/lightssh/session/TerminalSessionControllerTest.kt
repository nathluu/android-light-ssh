package qbase.io.lightssh.session

import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import qbase.io.lightssh.model.SessionState
import qbase.io.lightssh.ssh.SshSession

private class FakeSession : SshSession {
  val remote = PipedOutputStream()
  override val input = PipedInputStream(remote, 1 shl 16)
  val written: MutableList<String> = Collections.synchronizedList(mutableListOf())
  val resizes: MutableList<List<Int>> = Collections.synchronizedList(mutableListOf())
  override val state: StateFlow<SessionState> = MutableStateFlow(SessionState.Connected)

  override suspend fun write(data: ByteArray) {
    written += String(data)
  }

  override suspend fun resizePty(cols: Int, rows: Int, widthPx: Int, heightPx: Int) {
    resizes += listOf(cols, rows, widthPx, heightPx)
  }

  override fun close() = remote.close()
}

class TerminalSessionControllerTest {
  private val main = Executors.newSingleThreadExecutor()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val controller = TerminalSessionController(transcriptRows = 2000, scope = scope, mainExecutor = { main.execute(it) })

  @After
  fun tearDown() {
    scope.cancel()
    main.shutdownNow()
  }

  private fun <T> onMain(block: () -> T): T = main.submit(block).get(5, TimeUnit.SECONDS)

  private fun screenText(): String = onMain { controller.emulator.screen.transcriptText }

  private fun waitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
    val end = System.currentTimeMillis() + timeoutMs
    while (!condition()) {
      check(System.currentTimeMillis() < end) { "timed out" }
      Thread.sleep(20)
    }
  }

  private fun start(session: FakeSession) {
    onMain { controller.updateSize(80, 24, 10, 20) }
    controller.attach(session)
  }

  @Test
  fun remoteOutput_reachesEmulator() {
    val s = FakeSession()
    start(s)
    s.remote.write("hello \u001b[1mworld\u001b[0m\r\n".toByteArray())
    waitUntil { screenText().contains("hello world") }
  }

  @Test
  fun keystrokes_areSentInOrder() {
    val s = FakeSession()
    start(s)
    onMain {
      "ls -la".forEach { controller.writeCodePoint(false, it.code) }
      controller.write("\r")
    }
    waitUntil { s.written.joinToString("") == "ls -la\r" }
  }

  @Test
  fun resize_isDebouncedToLastSize() {
    val s = FakeSession()
    start(s)
    onMain {
      controller.updateSize(100, 30, 10, 20)
      controller.updateSize(120, 40, 10, 20)
    }
    waitUntil { s.resizes.isNotEmpty() }
    Thread.sleep(300)
    assertEquals(listOf(listOf(120, 40, 1200, 800)), s.resizes.toList())
  }

  @Test
  fun flood_isCoalescedAndComplete() {
    val s = FakeSession()
    start(s)
    val writer = Thread {
      for (i in 1..20_000) s.remote.write("line $i\r\n".toByteArray())
    }
    writer.start()
    writer.join(20_000)
    waitUntil(10_000) { screenText().contains("line 20000") }
  }

  @Test
  fun endOfStream_appendsNoticeAndNotifies() {
    val s = FakeSession()
    val finished = CountDownLatch(1)
    controller.listener = recordingClient { finished.countDown() }
    start(s)
    s.remote.write("bye\r\n".toByteArray())
    s.remote.close()
    assertTrue(finished.await(5, TimeUnit.SECONDS))
    val text = screenText()
    assertTrue(text, text.contains("bye") && text.contains("[Disconnected]"))
  }

  @Test
  fun reattach_keepsScrollback() {
    val first = FakeSession()
    start(first)
    first.remote.write("from first\r\n".toByteArray())
    waitUntil { screenText().contains("from first") }
    val second = FakeSession()
    controller.attach(second)
    second.remote.write("from second\r\n".toByteArray())
    waitUntil { screenText().contains("from second") }
    assertTrue(screenText().contains("from first"))
    onMain { controller.write("x") }
    waitUntil { second.written.contains("x") }
    assertTrue(first.written.isEmpty())
  }

  private fun recordingClient(onFinished: () -> Unit) =
    object : TerminalSessionClient {
      override fun onTextChanged(changedSession: TerminalSession) = Unit
      override fun onTitleChanged(changedSession: TerminalSession) = Unit
      override fun onSessionFinished(finishedSession: TerminalSession) = onFinished()
      override fun onCopyTextToClipboard(session: TerminalSession, text: String?) = Unit
      override fun onPasteTextFromClipboard(session: TerminalSession?) = Unit
      override fun onBell(session: TerminalSession) = Unit
      override fun onColorsChanged(session: TerminalSession) = Unit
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
}
