package qbase.io.lightssh.testing

import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import qbase.io.lightssh.data.HostRepository
import qbase.io.lightssh.data.KeyRepository
import qbase.io.lightssh.data.KnownHostRepository
import qbase.io.lightssh.data.Settings
import qbase.io.lightssh.data.SettingsRepository
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.model.KnownHost
import qbase.io.lightssh.model.SshKey
import qbase.io.lightssh.security.KeyVault
import qbase.io.lightssh.security.PasswordStore

class FakeHostRepository(initial: List<HostProfile> = emptyList()) : HostRepository {
  val state = MutableStateFlow(initial)
  override val hosts: Flow<List<HostProfile>> = state

  override suspend fun get(id: String) = state.value.firstOrNull { it.id == id }

  override suspend fun save(host: HostProfile) = state.update { list -> list.filterNot { it.id == host.id } + host }

  override suspend fun delete(id: String) = state.update { list -> list.filterNot { it.id == id } }

  override suspend fun markConnected(id: String, at: Long) =
    state.update { list -> list.map { if (it.id == id) it.copy(lastConnectedAt = at) else it } }

  override suspend fun countUsingKey(keyId: String) = state.value.count { (it.auth as? AuthMethod.PublicKey)?.keyId == keyId }
}

class FakeKeyRepository(initial: List<SshKey> = emptyList()) : KeyRepository {
  val state = MutableStateFlow(initial)
  override val keys: Flow<List<SshKey>> = state

  override suspend fun get(id: String) = state.value.firstOrNull { it.id == id }

  override suspend fun save(key: SshKey) = state.update { list -> list.filterNot { it.id == key.id } + key }

  override suspend fun delete(id: String) = state.update { list -> list.filterNot { it.id == id } }
}

class FakeKnownHostRepository(initial: List<KnownHost> = emptyList()) : KnownHostRepository {
  val state = MutableStateFlow(initial)
  override val all: Flow<List<KnownHost>> = state

  override suspend fun forPattern(hostPattern: String) = state.value.filter { it.hostPattern == hostPattern }

  override suspend fun trust(knownHost: KnownHost) =
    state.update { list ->
      list.filterNot { it.hostPattern == knownHost.hostPattern && it.keyType == knownHost.keyType } + knownHost
    }

  override suspend fun forget(hostPattern: String) = state.update { list -> list.filterNot { it.hostPattern == hostPattern } }
}

class FakeSettingsRepository(initial: Settings = Settings()) : SettingsRepository {
  val state = MutableStateFlow(initial)
  override val settings: Flow<Settings> = state

  override suspend fun update(transform: (Settings) -> Settings) = state.update(transform)
}

/** Not encryption: just makes stored bytes differ from the plaintext so tests can tell. */
class XorKeyVault : KeyVault {
  override val alias = "test"

  override fun encrypt(plaintext: ByteArray) = plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

  override fun decrypt(blob: ByteArray) = encrypt(blob)
}

/** A [PasswordStore] in a fresh temp directory, running inline. */
fun testPasswordStore(vault: KeyVault = XorKeyVault()) =
  PasswordStore(vault, Files.createTempDirectory("pw").toFile(), io = Dispatchers.Unconfined)
