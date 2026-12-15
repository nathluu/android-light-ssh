package qbase.io.lightssh.ui.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import qbase.io.lightssh.logging.AppLogBuffer
import qbase.io.lightssh.logging.CrashStore
import qbase.io.lightssh.logging.LogLevel
import qbase.io.lightssh.ui.common.formatLogTime

data class LogUiState(
  val entries: List<AppLogBuffer.Entry> = emptyList(),
  val problemsOnly: Boolean = false,
  val lastCrash: String? = null,
)

/** The Log screen (DESIGN.md §9.2): the app log, filtered, plus the previous run's crash report. */
class LogViewModel(private val buffer: AppLogBuffer, private val crashStore: CrashStore) : ViewModel() {
  private val problemsOnly = MutableStateFlow(false)

  val uiState: StateFlow<LogUiState> =
    combine(buffer.entries, problemsOnly, crashStore.lastCrash) { entries, onlyProblems, crash ->
        LogUiState(if (onlyProblems) entries.filter { it.level >= LogLevel.WARN } else entries, onlyProblems, crash)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LogUiState())

  fun setProblemsOnly(value: Boolean) {
    problemsOnly.value = value
  }

  fun clear() = buffer.clear()

  fun dismissCrash() = crashStore.dismiss()

  /** Plain text for Copy/Share: the crash report (if any), then the shown lines. */
  fun exportText(): String = formatExport(uiState.value)

  companion object {
    fun formatExport(state: LogUiState): String =
      buildString {
        appendLine("Light SSH log")
        state.lastCrash?.let {
          appendLine()
          appendLine("== Previous run crashed ==")
          appendLine(it.trimEnd())
          appendLine("== End of crash report ==")
        }
        appendLine()
        state.entries.forEach { appendLine("${formatLogTime(it.timeMillis)} ${it.level.name.padEnd(5)} [${it.source}] ${it.message}") }
      }
  }
}
