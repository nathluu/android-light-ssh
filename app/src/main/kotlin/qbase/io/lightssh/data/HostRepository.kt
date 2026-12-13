package qbase.io.lightssh.data

import qbase.io.lightssh.data.db.HostDao
import qbase.io.lightssh.data.db.HostEntity
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.HostProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface HostRepository {
  val hosts: Flow<List<HostProfile>>

  suspend fun get(id: String): HostProfile?

  /** Inserts or updates. New hosts (createdAt == 0) are appended to the end of the list. */
  suspend fun save(host: HostProfile)

  suspend fun delete(id: String)

  suspend fun markConnected(id: String, at: Long = System.currentTimeMillis())

  suspend fun countUsingKey(keyId: String): Int
}

class RoomHostRepository(private val dao: HostDao) : HostRepository {
  override val hosts: Flow<List<HostProfile>> = dao.observeAll().map { list -> list.map { it.toModel() } }

  override suspend fun get(id: String): HostProfile? = dao.get(id)?.toModel()

  override suspend fun save(host: HostProfile) {
    val existing = dao.get(host.id)
    val toSave =
      if (existing == null) host.copy(sortOrder = dao.nextSortOrder(), createdAt = System.currentTimeMillis())
      else host.copy(sortOrder = existing.sortOrder, createdAt = existing.createdAt)
    dao.upsert(toSave.toEntity(colorTag = existing?.colorTag))
  }

  override suspend fun delete(id: String) = dao.delete(id)

  override suspend fun markConnected(id: String, at: Long) = dao.setLastConnected(id, at)

  override suspend fun countUsingKey(keyId: String): Int = dao.countUsingKey(keyId)
}

internal fun HostEntity.toModel() =
  HostProfile(
    id = id,
    label = label,
    hostname = hostname,
    port = port,
    username = username,
    auth = if (authType == HostEntity.AUTH_KEY) AuthMethod.PublicKey(keyId) else AuthMethod.Password,
    sortOrder = sortOrder,
    createdAt = createdAt,
    lastConnectedAt = lastConnectedAt,
  )

internal fun HostProfile.toEntity(colorTag: String? = null) =
  HostEntity(
    id = id,
    label = label,
    hostname = hostname,
    port = port,
    username = username,
    authType = if (auth is AuthMethod.PublicKey) HostEntity.AUTH_KEY else HostEntity.AUTH_PASSWORD,
    keyId = (auth as? AuthMethod.PublicKey)?.keyId,
    sortOrder = sortOrder,
    createdAt = createdAt,
    lastConnectedAt = lastConnectedAt,
    colorTag = colorTag,
  )
