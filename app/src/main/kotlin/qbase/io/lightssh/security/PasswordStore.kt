package qbase.io.lightssh.security

import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Saved SSH passwords, one per host (DESIGN.md §8.2.1). Each is UTF-8 encoded, encrypted with the
 * same Keystore wrapping key as private keys ([KeyVault]) and stored at `<filesDir>/passwords/<hostId>.bin`.
 * Nothing about passwords goes into Room: a file existing means "saved".
 */
class PasswordStore(
  private val vault: KeyVault,
  filesDir: File,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) {
  private val dir = File(filesDir, "passwords")

  suspend fun has(hostId: String): Boolean = withContext(io) { fileFor(hostId).isFile }

  /** Encrypts and stores [password]. The caller still owns (and must wipe) [password]. */
  suspend fun save(hostId: String, password: CharArray) =
    withContext(io) {
      val plain = utf8Bytes(password)
      try {
        dir.mkdirs()
        val tmp = File(dir, "$hostId.tmp")
        tmp.writeBytes(vault.encrypt(plain))
        check(tmp.renameTo(fileFor(hostId))) { "Could not store password" }
      } finally {
        plain.fill(0)
      }
    }

  /**
   * The saved password, or null if there is none. A password that can no longer be decrypted (for
   * example the Keystore key was wiped) is deleted and reported as missing. The caller must wipe the result.
   */
  suspend fun load(hostId: String): CharArray? =
    withContext(io) {
      val file = fileFor(hostId)
      if (!file.isFile) return@withContext null
      val plain =
        try {
          vault.decrypt(file.readBytes())
        } catch (_: Exception) {
          file.delete()
          return@withContext null
        }
      try {
        utf8Chars(plain)
      } finally {
        plain.fill(0)
      }
    }

  suspend fun delete(hostId: String) =
    withContext(io) {
      fileFor(hostId).delete()
      Unit
    }

  private fun fileFor(hostId: String): File {
    require(hostId.matches(ID_REGEX)) { "Invalid host id" }
    return File(dir, "$hostId.bin")
  }

  private companion object {
    val ID_REGEX = Regex("[A-Za-z0-9-]{1,64}")
  }
}

/** Decodes UTF-8 [bytes] into a new CharArray without creating a String; wipe the result after use. */
internal fun utf8Chars(bytes: ByteArray): CharArray {
  val buffer = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes))
  val chars = CharArray(buffer.remaining())
  buffer.get(chars)
  if (buffer.hasArray()) buffer.array().fill('\u0000')
  return chars
}
