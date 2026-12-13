package qbase.io.lightssh.security

import java.security.MessageDigest
import java.util.Base64

object Fingerprints {
  /** OpenSSH-style fingerprint of an SSH wire-format public key blob: `SHA256:<base64, no padding>`. */
  fun sha256(publicKeyBlob: ByteArray): String =
    "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(publicKeyBlob))

  /** Fingerprint of a one-line OpenSSH public key ("type base64 [comment]"). */
  fun sha256OfOpenSshLine(line: String): String {
    val parts = line.trim().split(Regex("\\s+"))
    require(parts.size >= 2) { "Not an OpenSSH public key line" }
    return sha256(Base64.getDecoder().decode(parts[1]))
  }
}
