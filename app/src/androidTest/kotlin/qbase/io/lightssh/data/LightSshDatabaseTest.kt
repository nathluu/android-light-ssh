package qbase.io.lightssh.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import qbase.io.lightssh.data.db.LightSshDatabase
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.model.KeyType
import qbase.io.lightssh.model.KnownHost
import qbase.io.lightssh.model.SshKey

class LightSshDatabaseTest {
  private lateinit var db: LightSshDatabase
  private lateinit var hosts: RoomHostRepository
  private lateinit var keys: RoomKeyRepository
  private lateinit var knownHosts: RoomKnownHostRepository

  @Before
  fun setUp() {
    db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LightSshDatabase::class.java).build()
    hosts = RoomHostRepository(db.hostDao())
    keys = RoomKeyRepository(db.keyDao())
    knownHosts = RoomKnownHostRepository(db.knownHostDao())
  }

  @After fun tearDown() = db.close()

  private fun key(id: String) = SshKey(id, "key $id", KeyType.ED25519, null, "ssh-ed25519 AAAA", "SHA256:x", false, "alias", 1)

  @Test
  fun hosts_appendInOrderAndRoundTrip() = runTest {
    keys.save(key("k1"))
    hosts.save(HostProfile(id = "a", label = "A", hostname = "a", username = "u"))
    hosts.save(HostProfile(id = "b", label = "B", hostname = "b", port = 2222, username = "u", auth = AuthMethod.PublicKey("k1")))
    val all = hosts.hosts.first()
    assertEquals(listOf("a", "b"), all.map { it.id })
    assertEquals(listOf(0, 1), all.map { it.sortOrder })
    assertEquals(AuthMethod.PublicKey("k1"), all[1].auth)
    assertEquals(1, hosts.countUsingKey("k1"))
  }

  @Test
  fun deletingKey_setsHostKeyToNull() = runTest {
    keys.save(key("k1"))
    hosts.save(HostProfile(id = "a", label = "A", hostname = "a", username = "u", auth = AuthMethod.PublicKey("k1")))
    keys.delete("k1")
    assertEquals(AuthMethod.PublicKey(null), hosts.get("a")?.auth)
  }

  @Test
  fun knownHosts_replaceSameTypeAndForget() = runTest {
    val pattern = KnownHost.patternFor("Example.com", 2222)
    assertEquals("[example.com]:2222", pattern)
    knownHosts.trust(KnownHost(pattern, "ssh-ed25519", byteArrayOf(1), "SHA256:a", 1))
    knownHosts.trust(KnownHost(pattern, "ssh-ed25519", byteArrayOf(2), "SHA256:b", 2))
    knownHosts.trust(KnownHost(pattern, "ssh-rsa", byteArrayOf(3), "SHA256:c", 3))
    val found = knownHosts.forPattern(pattern)
    assertEquals(2, found.size)
    assertEquals("SHA256:b", found.first { it.keyType == "ssh-ed25519" }.fingerprintSha256)
    knownHosts.forget(pattern)
    assertEquals(0, knownHosts.forPattern(pattern).size)
    assertNull(hosts.get("missing"))
  }
}
