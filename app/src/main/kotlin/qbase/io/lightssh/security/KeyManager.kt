package qbase.io.lightssh.security

import java.io.File
import java.nio.CharBuffer
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import qbase.io.lightssh.data.KeyRepository
import qbase.io.lightssh.model.KeyType
import qbase.io.lightssh.model.SshKey

/**
 * Owns private key material: generation, import, encrypted files and deletion (DESIGN.md §8.2).
 * Metadata lives in [KeyRepository]; encrypted private keys live in `<keysDir>/<id>.bin`.
 */
class KeyManager(
  private val repository: KeyRepository,
  private val vault: KeyVault,
  filesDir: File,
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  private val keysDir = File(filesDir, "keys")

  val keys: Flow<List<SshKey>> = repository.keys

  suspend fun get(id: String): SshKey? = repository.get(id)

  suspend fun generate(name: String, type: KeyType, bits: Int? = null): SshKey =
    withContext(io) { store(name, KeyCodec.generate(type, comment = name, bits = bits)) }

  /** @throws KeyImportException */
  suspend fun import(name: String, privateKey: ByteArray, passphrase: CharArray?, keepPassphrase: Boolean): SshKey =
    withContext(io) {
      val pass = passphrase?.let(::utf8Bytes)
      try {
        store(name, KeyCodec.import(privateKey, pass, keepPassphrase, comment = name))
      } finally {
        pass?.fill(0)
      }
    }

  suspend fun rename(id: String, name: String) {
    val key = repository.get(id) ?: return
    repository.save(key.copy(name = name))
  }

  suspend fun delete(id: String) =
    withContext(io) {
      repository.delete(id)
      fileFor(id).delete()
      Unit
    }

  /**
   * Decrypts the stored private key (OpenSSH format; may itself be passphrase-protected, see
   * [SshKey.hasPassphrase]). The caller must zero the result right after use.
   */
  suspend fun decryptPrivateKey(id: String): ByteArray = withContext(io) { vault.decrypt(fileFor(id).readBytes()) }

  private suspend fun store(name: String, material: KeyMaterial): SshKey {
    try {
      val id = UUID.randomUUID().toString()
      keysDir.mkdirs()
      val file = fileFor(id)
      val tmp = File(keysDir, "$id.tmp")
      tmp.writeBytes(vault.encrypt(material.privateKey))
      check(tmp.renameTo(file)) { "Could not store key" }
      val key =
        SshKey(
          id = id,
          name = name,
          type = material.type,
          bits = material.bits,
          publicKeyOpenSsh = material.publicKeyOpenSsh,
          fingerprintSha256 = material.fingerprintSha256,
          hasPassphrase = material.hasPassphrase,
          wrapAlias = vault.alias,
          createdAt = clock(),
        )
      try {
        repository.save(key)
      } catch (e: Exception) {
        file.delete()
        throw e
      }
      return key
    } finally {
      material.wipe()
    }
  }

  private fun fileFor(id: String): File {
    require(id.matches(Regex("[0-9a-fA-F-]{36}"))) { "Invalid key id" }
    return File(keysDir, "$id.bin")
  }
}

/** UTF-8 encodes [chars] without creating an immutable String; zero the result after use. */
internal fun utf8Bytes(chars: CharArray): ByteArray {
  val buffer = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(chars))
  val bytes = ByteArray(buffer.remaining())
  buffer.get(bytes)
  if (buffer.hasArray()) buffer.array().fill(0)
  return bytes
}
