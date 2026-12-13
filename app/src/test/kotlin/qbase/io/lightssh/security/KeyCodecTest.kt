package qbase.io.lightssh.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import qbase.io.lightssh.model.KeyType

/** Fixtures in src/test/resources/keys were made with ssh-keygen; fingerprints.txt holds `ssh-keygen -lf` output. */
class KeyCodecTest {
  private fun fixture(name: String): ByteArray = checkNotNull(javaClass.getResource("/keys/$name")).readBytes()

  private val expectedFingerprints: Map<String, String> =
    String(fixture("fingerprints.txt")).lines().filter { it.isNotBlank() }.associate { line ->
      line.split(" ").let { it[0] to it[1] }
    }

  @Test
  fun fingerprint_matchesSshKeygen() {
    for (name in listOf("ed25519", "rsa_pem", "ecdsa")) {
      assertEquals(name, expectedFingerprints[name], Fingerprints.sha256OfOpenSshLine(String(fixture("$name.pub"))))
    }
  }

  @Test
  fun import_unencryptedKeys_allFormats() {
    val cases = mapOf("ed25519" to KeyType.ED25519, "rsa_pem" to KeyType.RSA, "rsa_pkcs8" to KeyType.RSA, "ecdsa" to KeyType.ECDSA)
    for ((name, type) in cases) {
      val m = KeyCodec.import(fixture(name), passphrase = null, keepPassphrase = false, comment = "c")
      assertEquals(name, type, m.type)
      assertEquals(name, expectedFingerprints[name], m.fingerprintSha256)
      assertFalse(m.hasPassphrase)
      assertTrue(String(m.privateKey).startsWith("-----BEGIN OPENSSH PRIVATE KEY-----"))
      assertFalse(KeyCodec.isEncrypted(m.privateKey))
    }
  }

  @Test
  fun import_encryptedKey_requiresCorrectPassphrase() {
    val key = fixture("ed25519_enc")
    assertThrows(KeyImportException.PassphraseRequired::class.java) { KeyCodec.import(key, null, false, "c") }
    assertThrows(KeyImportException.WrongPassphrase::class.java) { KeyCodec.import(key, "nope".toByteArray(), false, "c") }

    val stripped = KeyCodec.import(key, "secret".toByteArray(), keepPassphrase = false, comment = "c")
    assertEquals(expectedFingerprints["ed25519_enc"], stripped.fingerprintSha256)
    assertFalse(stripped.hasPassphrase)
    assertFalse(KeyCodec.isEncrypted(stripped.privateKey))

    val kept = KeyCodec.import(key, "secret".toByteArray(), keepPassphrase = true, comment = "c")
    assertTrue(kept.hasPassphrase)
    assertTrue(KeyCodec.isEncrypted(kept.privateKey))
    // Re-importing the kept key with the passphrase yields the same key.
    assertEquals(stripped.fingerprintSha256, KeyCodec.import(kept.privateKey, "secret".toByteArray(), false, "c").fingerprintSha256)
  }

  @Test
  fun import_garbage_isUnrecognized() {
    assertThrows(KeyImportException.Unrecognized::class.java) { KeyCodec.import("hello".toByteArray(), null, false, "c") }
  }

  @Test
  fun generate_ed25519_roundTrips() {
    val m = KeyCodec.generate(KeyType.ED25519, comment = "me@phone")
    assertNull(m.bits)
    assertTrue(m.publicKeyOpenSsh.startsWith("ssh-ed25519 "))
    assertTrue(m.publicKeyOpenSsh.endsWith(" me@phone"))
    assertEquals(m.fingerprintSha256, Fingerprints.sha256OfOpenSshLine(m.publicKeyOpenSsh))
    assertEquals(m.fingerprintSha256, KeyCodec.import(m.privateKey, null, false, "x").fingerprintSha256)
  }

  @Test
  fun generate_rsa_hasRequestedSize() {
    val m = KeyCodec.generate(KeyType.RSA, comment = "c", bits = 3072)
    assertEquals(3072, m.bits)
    assertTrue(m.publicKeyOpenSsh.startsWith("ssh-rsa "))
  }

  @Test
  fun wipe_zeroesPrivateKey() {
    val m = KeyCodec.generate(KeyType.ED25519, comment = "c")
    m.wipe()
    assertTrue(m.privateKey.all { it == 0.toByte() })
  }
}
