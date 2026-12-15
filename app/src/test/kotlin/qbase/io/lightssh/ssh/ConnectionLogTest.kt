package qbase.io.lightssh.ssh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import qbase.io.lightssh.logging.LogLevel

class ConnectionLogTest {
  @Test
  fun keepsOnlyTheNewestLines_andMirrorsEveryLineToTheSink() {
    val sunk = mutableListOf<String>()
    val log = ConnectionLog(capacity = 3, clock = { 5 }) { level, message -> sunk += "$level $message" }
    (1..5).forEach { log.info("line $it") }
    assertEquals(listOf("line 3", "line 4", "line 5"), log.lines.value.map { it.message })
    assertEquals(5, sunk.size)
    assertEquals(5L, log.lines.value.first().timeMillis)
  }

  @Test
  fun failure_logsTheCauseChain() {
    val log = ConnectionLog()
    log.failure(SshException.ProtocolError(IllegalStateException("kex", java.io.IOException("socket closed"))))
    assertEquals(
      listOf(
        "Failed: Protocol error: kex",
        "  caused by: java.lang.IllegalStateException: kex",
        "  caused by: java.io.IOException: socket closed",
      ),
      log.lines.value.map { it.message },
    )
    assertTrue(log.lines.value.all { it.level == LogLevel.ERROR })
  }
}
