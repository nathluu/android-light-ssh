package qbase.io.lightssh.security

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import qbase.io.lightssh.model.KeyType
import qbase.io.lightssh.testing.FakeKeyRepository

/** XOR "vault" so the file layout can be tested on the JVM; the real Keystore vault is tested on device. */
private class FakeVault : KeyVault {
  override val alias = "fake"

  override fun encrypt(plaintext: ByteArray) = byteArrayOf(9) + plaintext.map { (it.toInt() xor 0x5A).toByte() }

  override fun decrypt(blob: ByteArray) = blob.drop(1).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
}

class KeyManagerTest {
  private val dir: File = Files.createTempDirectory("keys").toFile()
  private val repo = FakeKeyRepository()
  private val manager = KeyManager(repo, FakeVault(), dir, io = Dispatchers.Unconfined, clock = { 42L })

  @Test
  fun generate_storesEncryptedFileAndMetadata() = runTest {
    val key = manager.generate("laptop", KeyType.ED25519)
    assertEquals(listOf(key), repo.keys.first())
    assertEquals("fake", key.wrapAlias)
    assertEquals(42L, key.createdAt)
    val file = File(dir, "keys/${key.id}.bin")
    assertTrue(file.exists())
    assertFalse(String(file.readBytes()).contains("OPENSSH PRIVATE KEY"))
    val plain = manager.decryptPrivateKey(key.id)
    assertTrue(String(plain).startsWith("-----BEGIN OPENSSH PRIVATE KEY-----"))
  }

  @Test
  fun delete_removesFileAndMetadata() = runTest {
    val key = manager.generate("k", KeyType.ED25519)
    manager.delete(key.id)
    assertNull(repo.get(key.id))
    assertFalse(File(dir, "keys/${key.id}.bin").exists())
  }

  @Test
  fun rename_keepsEverythingElse() = runTest {
    val key = manager.generate("old", KeyType.ED25519)
    manager.rename(key.id, "new")
    assertEquals(key.copy(name = "new"), repo.get(key.id))
  }

  @Test
  fun utf8Bytes_encodesWithoutString() {
    assertArrayEquals("pässword".toByteArray(Charsets.UTF_8), utf8Bytes("pässword".toCharArray()))
  }
}
