package qbase.io.lightssh.ssh

import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkTest {
  @Test
  fun localAddresses() {
    fun local(ip: String) = LocalNetwork.isLocalAddress(InetAddress.getByName(ip))
    listOf("192.168.1.11", "10.0.0.5", "172.16.3.4", "169.254.1.1", "fe80::1", "fd12:3456::1").forEach { assertTrue(it, local(it)) }
    listOf("8.8.8.8", "127.0.0.1", "100.64.0.1", "2001:4860:4860::8888").forEach { assertFalse(it, local(it)) }
  }

  @Test
  fun localHosts_withoutNetworkLookups() {
    assertTrue(LocalNetwork.isLocalHost("192.168.1.11"))
    assertTrue(LocalNetwork.isLocalHost("dietpi.local"))
    assertTrue(LocalNetwork.isLocalHost("printer.LOCAL."))
    assertFalse(LocalNetwork.isLocalHost("8.8.8.8"))
  }
}
