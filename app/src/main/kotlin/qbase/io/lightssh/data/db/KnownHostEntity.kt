package qbase.io.lightssh.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "known_hosts", indices = [Index(value = ["host_pattern", "key_type"], unique = true)])
class KnownHostEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  @ColumnInfo(name = "host_pattern") val hostPattern: String,
  @ColumnInfo(name = "key_type") val keyType: String,
  @ColumnInfo(name = "public_key", typeAffinity = ColumnInfo.BLOB) val publicKey: ByteArray,
  @ColumnInfo(name = "fingerprint_sha256") val fingerprintSha256: String,
  @ColumnInfo(name = "added_at") val addedAt: Long,
)
