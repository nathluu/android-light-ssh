package qbase.io.lightssh.security

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import qbase.io.lightssh.testing.XorKeyVault

class PasswordStoreTest {
  private val dir: File = Files.createTempDirectory("pw").toFile()
  private val store = PasswordStore(XorKeyVault(), dir, io = Dispatchers.Unconfined)

  @Test
  fun saveLoadDelete_roundTripsUnicode() = runBlocking {
    val password = "pässwörd-🔑".toCharArray()
    assertFalse(store.has("h1"))
    store.save("h1", password)
    assertTrue(store.has("h1"))
    assertArrayEquals("pässwörd-🔑".toCharArray(), store.load("h1"))
    store.delete("h1")
    assertFalse(store.has("h1"))
    assertNull(store.load("h1"))
  }

  @Test
  fun storedFileIsVaultOutput_notPlaintext() = runBlocking {
    store.save("h1", "plain-secret".toCharArray())
    val bytes = File(dir, "passwords/h1.bin").readBytes()
    assertFalse(String(bytes).contains("plain-secret"))
    assertFalse(File(dir, "passwords/h1.tmp").exists())
  }

  @Test
  fun save_leavesCallerArrayToCaller() = runBlocking {
    val password = "pw".toCharArray()
    store.save("h1", password)
    assertEquals("pw", String(password))
  }

  @Test
  fun undecryptable_isDeletedAndReportedMissing() = runBlocking {
    store.save("h1", "pw".toCharArray())
    val broken = PasswordStore(object : KeyVault {
      override val alias = "broken"
      override fun encrypt(plaintext: ByteArray) = plaintext
      override fun decrypt(blob: ByteArray): ByteArray = throw javax.crypto.AEADBadTagException()
    }, dir, io = Dispatchers.Unconfined)
    assertNull(broken.load("h1"))
    assertFalse(store.has("h1"))
  }

  @Test(expected = IllegalArgumentException::class)
  fun rejectsPathLikeIds(): Unit = runBlocking { store.has("../keys/x") }

  @Test
  fun utf8Chars_decodes() {
    assertArrayEquals("äb".toCharArray(), utf8Chars("äb".toByteArray()))
  }
}
