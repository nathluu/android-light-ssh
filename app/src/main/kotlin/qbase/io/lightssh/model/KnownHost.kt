package qbase.io.lightssh.model

/** A trusted host key, in the spirit of an OpenSSH known_hosts line. */
data class KnownHost(
  /** "example.com" for port 22, otherwise "[example.com]:2222" (OpenSSH form). */
  val hostPattern: String,
  /** e.g. "ssh-ed25519", "ecdsa-sha2-nistp256", "ssh-rsa". */
  val keyType: String,
  /** Raw SSH wire-format public key blob. */
  val publicKey: ByteArray,
  /** "SHA256:<base64, no padding>". */
  val fingerprintSha256: String,
  val addedAt: Long,
) {
  override fun equals(other: Any?): Boolean =
    other is KnownHost &&
      hostPattern == other.hostPattern &&
      keyType == other.keyType &&
      publicKey.contentEquals(other.publicKey) &&
      fingerprintSha256 == other.fingerprintSha256 &&
      addedAt == other.addedAt

  override fun hashCode(): Int = 31 * (31 * hostPattern.hashCode() + keyType.hashCode()) + publicKey.contentHashCode()

  companion object {
    fun patternFor(hostname: String, port: Int): String =
      if (port == HostProfile.DEFAULT_PORT) hostname.lowercase() else "[${hostname.lowercase()}]:$port"
  }
}
