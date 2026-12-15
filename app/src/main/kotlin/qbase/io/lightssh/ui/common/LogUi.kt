package qbase.io.lightssh.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import qbase.io.lightssh.logging.LogLevel

/** Shared by the connection log dialog and the Log screen (DESIGN.md §9). */
@Composable
internal fun levelColor(level: LogLevel): Color =
  when (level) {
    LogLevel.ERROR -> MaterialTheme.colorScheme.error
    LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
  }

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

internal fun formatLogTime(millis: Long): String = timeFormat.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

internal fun copyToClipboard(context: Context, label: String, text: String) {
  // The system shows its own "copied" confirmation.
  context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
}

/** Opens the share sheet with [text] as plain text. */
internal fun shareText(context: Context, subject: String, text: String, chooserTitle: String) {
  val send =
    Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, subject)
      putExtra(Intent.EXTRA_TEXT, text)
    }
  context.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
