package qbase.io.lightssh.ssh

import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import qbase.io.lightssh.data.KnownHostRepository
import qbase.io.lightssh.model.KnownHost
import qbase.io.lightssh.security.Fingerprints

/**
 * TOFU host key check for one connection (DESIGN.md §8.3), used with `StrictHostKeyChecking=yes` so
 * JSch never prompts by itself:
 * - known key of the same type and identical → OK
 * - nothing known for the host → ask the user; accept stores the key and returns OK
 * - anything else (different key, or only keys of other types known) → CHANGED, hard failure
 *
 * Called by JSch on the connect thread (never the main thread), so blocking on the repository is fine.
 */
class HostKeyVerifier(
  private val hostname: String,
  private val port: Int,
  private val knownHosts: KnownHostRepository,
  private val prompter: UserPrompter,
  private val clock: () -> Long = System::currentTimeMillis,
  private val log: ConnectionLog = ConnectionLog(),
) : HostKeyRepository {
  val pattern: String = KnownHost.patternFor(hostname, port)

  /** Set when [check] returned CHANGED, so the client can report the fingerprints. */
  @Volatile var mismatch: SshException.HostKeyChanged? = null
    private set

  /** Set when the user (or timeout) rejected an unknown key. */
  @Volatile var rejected: Boolean = false
    private set

  override fun check(host: String?, key: ByteArray): Int = runBlocking {
    val keyType = keyTypeOf(key)
    val fingerprint = Fingerprints.sha256(key)
    val known = knownHosts.forPattern(pattern)
    log.info("Server host key: $keyType $fingerprint")
    when {
      known.any { it.keyType == keyType && it.publicKey.contentEquals(key) } -> {
        log.info("Host key matches the saved key")
        HostKeyRepository.OK
      }
      known.isEmpty() -> {
        log.info("No saved key for $pattern; asking the user")
        val answer = prompter.ask(PromptRequest.UnknownHostKey(hostname, port, keyType, fingerprint))
        if (answer == PromptResponse.Accept) {
          knownHosts.trust(KnownHost(pattern, keyType, key, fingerprint, clock()))
          log.info("Host key trusted and saved")
          HostKeyRepository.OK
        } else {
          rejected = true
          log.warn("Host key not trusted (rejected or no answer)")
          HostKeyRepository.NOT_INCLUDED
        }
      }
      else -> {
        mismatch = SshException.HostKeyChanged(known.map { "${it.keyType} ${it.fingerprintSha256}" }, fingerprint, keyType)
        log.error("Host key does NOT match the saved key: ${known.joinToString { "${it.keyType} ${it.fingerprintSha256}" }}")
        HostKeyRepository.CHANGED
      }
    }
  }

  // Lets JSch prefer host key algorithms we already know for this host ("prefer_known_host_key_types").
  override fun getHostKey(host: String?, type: String?): Array<HostKey> = runBlocking {
    knownHosts.forPattern(pattern).filter { type == null || it.keyType == type }.mapNotNull { k ->
      runCatching { HostKey(pattern, k.publicKey) }.getOrNull()
    }.toTypedArray()
  }

  override fun getHostKey(): Array<HostKey> = getHostKey(null, null)

  // Trust decisions are made in check(); JSch must not add or remove keys on its own.
  override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit

  override fun remove(host: String?, type: String?) = Unit

  override fun remove(host: String?, type: String?, key: ByteArray?) = Unit

  override fun getKnownHostsRepositoryID(): String = "lightssh-known-hosts"

  companion object {
    /** The key type is the first SSH string in the wire-format blob, e.g. "ssh-ed25519". */
    fun keyTypeOf(blob: ByteArray): String {
      val buf = ByteBuffer.wrap(blob)
      val len = buf.int
      require(len in 1..64 && len <= buf.remaining()) { "Malformed host key" }
      return String(blob, 4, len, Charsets.US_ASCII)
    }
  }
}
