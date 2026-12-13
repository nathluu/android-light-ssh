package qbase.io.lightssh.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts private key blobs at rest (DESIGN.md §8.2).
 *
 * Blob format: `[version:1][iv:12][ciphertext+tag]`.
 */
interface KeyVault {
  /** Alias of the wrapping key; stored per key so future keys can use a different one. */
  val alias: String

  fun encrypt(plaintext: ByteArray): ByteArray

  /** Caller must zero the returned array after use. */
  fun decrypt(blob: ByteArray): ByteArray
}

class AndroidKeystoreKeyVault(override val alias: String = DEFAULT_ALIAS) : KeyVault {
  private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

  @Synchronized
  private fun wrappingKey(): SecretKey {
    (keyStore.getKey(alias, null) as? SecretKey)?.let {
      return it
    }
    return try {
      generate(strongBox = true)
    } catch (_: StrongBoxUnavailableException) {
      generate(strongBox = false)
    }
  }

  private fun generate(strongBox: Boolean): SecretKey {
    val spec =
      KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setIsStrongBoxBacked(strongBox)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
      init(spec)
      generateKey()
    }
  }

  override fun encrypt(plaintext: ByteArray): ByteArray {
    val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, wrappingKey()) }
    val iv = cipher.iv
    check(iv.size == IV_SIZE) { "Unexpected IV size ${iv.size}" }
    val ciphertext = cipher.doFinal(plaintext)
    return ByteBuffer.allocate(1 + IV_SIZE + ciphertext.size).put(VERSION).put(iv).put(ciphertext).array()
  }

  override fun decrypt(blob: ByteArray): ByteArray {
    require(blob.size > 1 + IV_SIZE && blob[0] == VERSION) { "Unsupported key blob" }
    val cipher =
      Cipher.getInstance(TRANSFORMATION).apply {
        init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(TAG_BITS, blob, 1, IV_SIZE))
      }
    return cipher.doFinal(blob, 1 + IV_SIZE, blob.size - 1 - IV_SIZE)
  }

  companion object {
    const val DEFAULT_ALIAS = "lightssh_key_vault_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private const val VERSION: Byte = 1
  }
}
