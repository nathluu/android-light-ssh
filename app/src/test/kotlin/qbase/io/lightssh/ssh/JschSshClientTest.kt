package qbase.io.lightssh.ssh

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.testing.FakeKnownHostRepository

class JschSshClientTest {
  @Test
  fun localHost_withoutLocalNetworkAccess_failsFast_andWipesCredentials() = runBlocking {
    val client = JschSshClient(FakeKnownHostRepository(), UserPrompter(), localNetworkAllowed = { false })
    val password = "pw".toCharArray()
    val log = ConnectionLog()
    val started = System.nanoTime()
    try {
      client.connect(ConnectRequest(HostProfile(id = "h", label = "Pi", hostname = "192.168.1.11", username = "me"), Credentials.Password(password), log = log))
      fail("expected LocalNetworkBlocked")
    } catch (e: SshException.LocalNetworkBlocked) {
      assertEquals("192.168.1.11", e.host)
    }
    assertTrue("should not wait for a connect timeout", System.nanoTime() - started < 2_000_000_000L)
    assertTrue(password.all { it == '\u0000' })
    assertTrue(log.lines.value.any { "local network" in it.message })
  }
}
