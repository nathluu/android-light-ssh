package qbase.io.lightssh.security

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import qbase.io.lightssh.model.KeyType

/**
 * DESIGN.md §7.1 spike: on Android JSch must use its Bouncy Castle classes for Ed25519 and X25519.
 * These run on the device's ART runtime, unlike the JVM unit tests.
 */
class JschAndroidCryptoTest {
  @Test
  fun jschSelectsBouncyCastleImplementations() {
    assertEquals("com.jcraft.jsch.bc.KeyPairGenEdDSA", JSch.getConfig("keypairgen.eddsa"))
    assertEquals("com.jcraft.jsch.bc.XDH", JSch.getConfig("xdh"))
  }

  @Test
  fun ed25519_generateSignVerify() {
    val material = KeyCodec.generate(KeyType.ED25519, comment = "device")
    val pair = KeyPair.load(JSch(), material.privateKey, null)
    val data = "hello".toByteArray()
    val sig = pair.getSignature(data)
    val verifier = pair.verifier
    verifier.update(data)
    assertTrue(verifier.verify(sig))
  }

  @Test
  fun x25519_keyAgreementWorks() {
    fun newXdh() = (Class.forName(JSch.getConfig("xdh")).getDeclaredConstructor().newInstance() as com.jcraft.jsch.XDH).apply { init("X25519", 32) }
    val alice = newXdh()
    val bob = newXdh()
    val a = alice.q
    val b = bob.q
    assertEquals(32, a.size)
    assertTrue(alice.validate(b))
    assertTrue(alice.getSecret(b).contentEquals(bob.getSecret(a)))
  }
}
