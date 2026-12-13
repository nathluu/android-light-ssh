package qbase.io.lightssh.data

import qbase.io.lightssh.data.db.KnownHostDao
import qbase.io.lightssh.data.db.KnownHostEntity
import qbase.io.lightssh.model.KnownHost
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface KnownHostRepository {
  val all: Flow<List<KnownHost>>

  suspend fun forPattern(hostPattern: String): List<KnownHost>

  /** Adds or replaces the key of this type for the pattern. */
  suspend fun trust(knownHost: KnownHost)

  suspend fun forget(hostPattern: String)
}

class RoomKnownHostRepository(private val dao: KnownHostDao) : KnownHostRepository {
  override val all: Flow<List<KnownHost>> = dao.observeAll().map { list -> list.map { it.toModel() } }

  override suspend fun forPattern(hostPattern: String): List<KnownHost> = dao.forPattern(hostPattern).map { it.toModel() }

  override suspend fun trust(knownHost: KnownHost) =
    dao.insert(
      KnownHostEntity(
        hostPattern = knownHost.hostPattern,
        keyType = knownHost.keyType,
        publicKey = knownHost.publicKey,
        fingerprintSha256 = knownHost.fingerprintSha256,
        addedAt = knownHost.addedAt,
      )
    )

  override suspend fun forget(hostPattern: String) = dao.deleteForPattern(hostPattern)
}

private fun KnownHostEntity.toModel() = KnownHost(hostPattern, keyType, publicKey, fingerprintSha256, addedAt)
