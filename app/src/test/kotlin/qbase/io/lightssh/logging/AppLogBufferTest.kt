package qbase.io.lightssh.logging

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogBufferTest {
  @Test
  fun keepsTheNewestEntries() {
    val buffer = AppLogBuffer(capacity = 2, clock = { 1 })
    buffer.add(LogLevel.INFO, "app", "a")
    buffer.add(LogLevel.WARN, "net", "b")
    buffer.add(LogLevel.ERROR, "Box", "c")
    assertEquals(listOf(AppLogBuffer.Entry(1, LogLevel.WARN, "net", "b"), AppLogBuffer.Entry(1, LogLevel.ERROR, "Box", "c")), buffer.entries.value)
    buffer.clear()
    assertTrue(buffer.entries.value.isEmpty())
  }

  @Test
  fun concurrentAddsAreNotLost() {
    val buffer = AppLogBuffer(capacity = 10_000)
    val pool = Executors.newFixedThreadPool(8)
    repeat(8) { t -> pool.execute { repeat(500) { buffer.add(LogLevel.INFO, "t$t", "$it") } } }
    pool.shutdown()
    assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
    assertEquals(4_000, buffer.entries.value.size)
  }
}
