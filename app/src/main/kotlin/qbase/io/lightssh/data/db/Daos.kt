package qbase.io.lightssh.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HostDao {
  @Query("SELECT * FROM hosts ORDER BY sort_order, label COLLATE NOCASE")
  fun observeAll(): Flow<List<HostEntity>>

  @Query("SELECT * FROM hosts WHERE id = :id") suspend fun get(id: String): HostEntity?

  @Upsert suspend fun upsert(host: HostEntity)

  @Query("DELETE FROM hosts WHERE id = :id") suspend fun delete(id: String)

  @Query("UPDATE hosts SET last_connected_at = :at WHERE id = :id")
  suspend fun setLastConnected(id: String, at: Long)

  @Query("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM hosts") suspend fun nextSortOrder(): Int

  @Query("SELECT COUNT(*) FROM hosts WHERE key_id = :keyId") suspend fun countUsingKey(keyId: String): Int
}

@Dao
interface KnownHostDao {
  @Query("SELECT * FROM known_hosts WHERE host_pattern = :pattern")
  suspend fun forPattern(pattern: String): List<KnownHostEntity>

  @Query("SELECT * FROM known_hosts ORDER BY host_pattern") fun observeAll(): Flow<List<KnownHostEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(entity: KnownHostEntity)

  @Query("DELETE FROM known_hosts WHERE host_pattern = :pattern") suspend fun deleteForPattern(pattern: String)
}

@Dao
interface KeyDao {
  @Query("SELECT * FROM keys ORDER BY name COLLATE NOCASE") fun observeAll(): Flow<List<KeyEntity>>

  @Query("SELECT * FROM keys WHERE id = :id") suspend fun get(id: String): KeyEntity?

  @Upsert suspend fun upsert(key: KeyEntity)

  @Query("DELETE FROM keys WHERE id = :id") suspend fun delete(id: String)
}
