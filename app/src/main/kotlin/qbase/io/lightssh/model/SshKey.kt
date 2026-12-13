package qbase.io.lightssh.model

/** Metadata about a stored private key. Never contains private key material. */
data class SshKey(
  val id: String,
  val name: String,
  val type: KeyType,
  val bits: Int?,
  /** One-line OpenSSH public key, e.g. "ssh-ed25519 AAAA... name". */
  val publicKeyOpenSsh: String,
  val fingerprintSha256: String,
  val hasPassphrase: Boolean,
  val wrapAlias: String,
  val createdAt: Long,
)

enum class KeyType(val id: String) {
  ED25519("ed25519"),
  RSA("rsa"),
  ECDSA("ecdsa");

  companion object {
    fun fromId(id: String): KeyType = entries.first { it.id == id }
  }
}
