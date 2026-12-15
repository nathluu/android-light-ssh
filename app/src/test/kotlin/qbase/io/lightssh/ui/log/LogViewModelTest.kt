package qbase.io.lightssh.ui.log

import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import qbase.io.lightssh.logging.AppLogBuffer
import qbase.io.lightssh.logging.CrashStore
import qbase.io.lightssh.logging.LogLevel
import qbase.io.lightssh.testing.MainDispatcherRule

class LogViewModelTest {
  @get:Rule val mainRule = MainDispatcherRule()

  private val buffer = AppLogBuffer().apply {
    add(LogLevel.INFO, "app", "Started")
    add(LogLevel.WARN, "network", "No network")
    add(LogLevel.ERROR, "Box", "Failed: Connection timed out")
  }
  private val crashStore = CrashStore(Files.createTempDirectory("log").toFile(), buffer, "info")

  @Test
  fun filtersToWarningsAndErrors() = runTest {
    val vm = LogViewModel(buffer, crashStore)
    vm.uiState.launchIn(backgroundScope)
    assertEquals(3, vm.uiState.first { it.entries.isNotEmpty() }.entries.size)
    vm.setProblemsOnly(true)
    val filtered = vm.uiState.first { it.problemsOnly }
    assertEquals(listOf("No network", "Failed: Connection timed out"), filtered.entries.map { it.message })
  }

  @Test
  fun export_includesCrashReportThenLines_andDismissRemovesIt() = runTest {
    crashStore.record("main", IllegalStateException("boom"))
    crashStore.install()
    val vm = LogViewModel(buffer, crashStore)
    vm.uiState.launchIn(backgroundScope)
    vm.uiState.first { it.lastCrash != null && it.entries.isNotEmpty() }
    val text = vm.exportText()
    assertTrue(text, text.indexOf("IllegalStateException: boom") < text.indexOf("[Box] Failed: Connection timed out"))
    assertTrue(text, "ERROR [Box] Failed: Connection timed out" in text)
    vm.dismissCrash()
    assertNull(vm.uiState.first { it.lastCrash == null }.lastCrash)
  }

  @Test
  fun clearEmptiesTheBuffer() = runTest {
    val vm = LogViewModel(buffer, crashStore)
    vm.uiState.launchIn(backgroundScope)
    vm.clear()
    assertTrue(vm.uiState.first { it.entries.isEmpty() }.entries.isEmpty())
  }
}
