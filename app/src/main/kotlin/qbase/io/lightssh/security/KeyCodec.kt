package qbase.io.lightssh.security

import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.KeyPair
import java.io.ByteArrayOutputStream
import qbase.io.lightssh.model.KeyType

/** Result of generating or importing a key. [privateKey] is OpenSSH v1 format; zero it after storing. */
class KeyMaterial(
  val type: KeyType,
  val bits: Int?,
  val privateKey: ByteArray,
  val publicKeyOpenSsh: String,
  val fingerprintSha256: String,
  val hasPassphrase: Boolean,
) {
  fun wipe() = privateKey.fill(0)
}

sealed class KeyImportException(message: String) : Exception(message) {
  class Unrecognized : KeyImportException("Not a supported private key")

  class PassphraseRequired : KeyImportException("Key is encrypted; passphrase required")

  class WrongPassphrase : KeyImportException("Wrong passphrase")

  class UnsupportedType(type: String) : KeyImportException("Unsupported key type: $type")
}

/** Key generation and parsing on top of JSch's KeyPair (DESIGN.md §8.2). Pure JVM; no Android types. */
object KeyCodec {
  const val DEFAULT_RSA_BITS = 3072
  val RSA_SIZES = listOf(3072, 4096)

  fun generate(type: KeyType, comment: String, bits: Int? = null): KeyMaterial {
    val jsch = JSch()
    val pair =
      when (type) {
        KeyType.ED25519 -> KeyPair.genKeyPair(jsch, KeyPair.ED25519)
        KeyType.RSA -> KeyPair.genKeyPair(jsch, KeyPair.RSA, bits ?: DEFAULT_RSA_BITS)
        KeyType.ECDSA -> KeyPair.genKeyPair(jsch, KeyPair.ECDSA, bits ?: 256)
      }
    try {
      return toMaterial(pair, comment, passphrase = null)
    } finally {
      pair.dispose()
    }
  }

  /**
   * Parses an OpenSSH / PEM (PKCS#1, PKCS#8) private key.
   *
   * @param passphrase needed when the key is encrypted.
   * @param keepPassphrase if true and the key was encrypted, the stored key stays encrypted with the same
   *   passphrase (prompted at every connect); otherwise it is stored unencrypted inside the Keystore wrapping.
   */
  fun import(privateKey: ByteArray, passphrase: ByteArray?, keepPassphrase: Boolean, comment: String): KeyMaterial {
    val pair =
      try {
        KeyPair.load(JSch(), privateKey, null)
      } catch (e: JSchException) {
        throw KeyImportException.Unrecognized()
      }
    try {
      if (pair.keyType == KeyPair.ERROR || pair.keyType == KeyPair.UNKNOWN) throw KeyImportException.Unrecognized()
      if (pair.isEncrypted) {
        if (passphrase == null) throw KeyImportException.PassphraseRequired()
        if (!pair.decrypt(passphrase)) throw KeyImportException.WrongPassphrase()
      }
      val keep = keepPassphrase && passphrase != null && passphrase.isNotEmpty()
      return toMaterial(pair, comment, passphrase = if (keep) passphrase else null)
    } finally {
      pair.dispose()
    }
  }

  /** True if the stored OpenSSH key is passphrase-protected. */
  fun isEncrypted(privateKey: ByteArray): Boolean = KeyPair.load(JSch(), privateKey, null).let { p -> p.isEncrypted.also { p.dispose() } }

  private fun toMaterial(pair: KeyPair, comment: String, passphrase: ByteArray?): KeyMaterial {
    val type =
      when (pair.keyType) {
        KeyPair.ED25519 -> KeyType.ED25519
        KeyPair.RSA -> KeyType.RSA
        KeyPair.ECDSA -> KeyType.ECDSA
        else -> throw KeyImportException.UnsupportedType(pair.keyTypeString)
      }
    val priv = ByteArrayOutputStream()
    pair.publicKeyComment = comment
    pair.writeOpenSSHv1PrivateKey(priv, passphrase)
    val pub = ByteArrayOutputStream()
    pair.writePublicKey(pub, comment)
    return KeyMaterial(
      type = type,
      bits = if (type == KeyType.ED25519) null else pair.keySize,
      privateKey = priv.toByteArray(),
      publicKeyOpenSsh = pub.toString(Charsets.UTF_8).trim(),
      fingerprintSha256 = Fingerprints.sha256(pair.publicKeyBlob),
      hasPassphrase = passphrase != null,
    )
  }
}
