package qbase.io.lightssh.model

/** A saved SSH connection target. */
data class HostProfile(
  val id: String,
  val label: String,
  val host: String,
  val port: Int = 22,
  val username: String,
  val auth: AuthMethod = AuthMethod.Password,
) {
  val displayAddress: String
    get() = if (port == 22) "$username@$host" else "$username@$host:$port"
}

sealed interface AuthMethod {
  /** Password is prompted at connect time and never persisted. */
  data object Password : AuthMethod

  /** Private key stored in app-private storage (to be backed by Android Keystore). */
  data class PublicKey(val keyAlias: String) : AuthMethod
}
