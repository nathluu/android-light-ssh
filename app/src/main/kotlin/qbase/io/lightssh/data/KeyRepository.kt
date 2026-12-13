package qbase.io.lightssh.data

import qbase.io.lightssh.data.db.KeyDao
import qbase.io.lightssh.data.db.KeyEntity
import qbase.io.lightssh.model.KeyType
import qbase.io.lightssh.model.SshKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Key metadata only. Private key material is handled by [qbase.io.lightssh.security.KeyManager]. */
interface KeyRepository {
  val keys: Flow<List<SshKey>>

  suspend fun get(id: String): SshKey?

  suspend fun save(key: SshKey)

  suspend fun delete(id: String)
}

class RoomKeyRepository(private val dao: KeyDao) : KeyRepository {
  override val keys: Flow<List<SshKey>> = dao.observeAll().map { list -> list.map { it.toModel() } }

  override suspend fun get(id: String): SshKey? = dao.get(id)?.toModel()

  override suspend fun save(key: SshKey) =
    dao.upsert(
      KeyEntity(
        id = key.id,
        name = key.name,
        type = key.type.id,
        bits = key.bits,
        publicKeyOpenSsh = key.publicKeyOpenSsh,
        fingerprintSha256 = key.fingerprintSha256,
        hasPassphrase = key.hasPassphrase,
        wrapAlias = key.wrapAlias,
        createdAt = key.createdAt,
      )
    )

  override suspend fun delete(id: String) = dao.delete(id)
}

private fun KeyEntity.toModel() =
  SshKey(id, name, KeyType.fromId(type), bits, publicKeyOpenSsh, fingerprintSha256, hasPassphrase, wrapAlias, createdAt)
