package qbase.io.lightssh.logging

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashStoreTest {
  private val dir: File = Files.createTempDirectory("crash").toFile()
  private val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

  @After
  fun tearDown() {
    Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    dir.deleteRecursively()
  }

  @Test
  fun recordedCrash_isLoadedOnNextInstall_withRecentLogLines_untilDismissed() {
    val buffer = AppLogBuffer()
    buffer.add(LogLevel.INFO, "Box", "Connecting to me@box:22")
    CrashStore(dir, buffer, "Light SSH test", clock = { 0 }).record("main", IllegalStateException("boom"))

    val next = CrashStore(dir, AppLogBuffer(), "Light SSH test")
    assertNull(next.lastCrash.value)
    next.install()
    val report = next.lastCrash.value.orEmpty()
    val lines = report.lines()
    assertEquals("Crash at 1970-01-01T00:00:00Z on thread \"main\"", lines[0])
    assertEquals("Light SSH test", lines[1])
    assertEquals("java.lang.IllegalStateException: boom", lines[3])
    assertTrue(report, "INFO [Box] Connecting to me@box:22" in report)

    next.dismiss()
    assertNull(next.lastCrash.value)
    assertFalse(File(dir, CrashStore.FILE_NAME).exists())
  }

  @Test
  fun installedHandler_recordsThenDelegates() {
    var delegated: Throwable? = null
    Thread.setDefaultUncaughtExceptionHandler { _, e -> delegated = e }
    CrashStore(dir, AppLogBuffer(), "info").install()
    val error = RuntimeException("uncaught")
    Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(Thread.currentThread(), error)
    assertEquals(error, delegated)
    assertTrue(File(dir, CrashStore.FILE_NAME).readText().contains("java.lang.RuntimeException: uncaught"))
  }
}
