package qbase.io.lightssh.model

sealed interface AuthMethod {
  /** Password is prompted at connect time and never persisted. */
  data object Password : AuthMethod

  /** Authenticate with a stored key (see [SshKey]); [keyId] is null if the key was deleted. */
  data class PublicKey(val keyId: String?) : AuthMethod
}
