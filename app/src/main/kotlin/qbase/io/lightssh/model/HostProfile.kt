package qbase.io.lightssh.model

/** A saved SSH connection target. */
data class HostProfile(
  val id: String,
  val label: String,
  val hostname: String,
  val port: Int = DEFAULT_PORT,
  val username: String,
  val auth: AuthMethod = AuthMethod.Password,
  val sortOrder: Int = 0,
  val createdAt: Long = 0,
  val lastConnectedAt: Long? = null,
) {
  val displayAddress: String
    get() = if (port == DEFAULT_PORT) "$username@$hostname" else "$username@$hostname:$port"

  companion object {
    const val DEFAULT_PORT = 22
  }
}
