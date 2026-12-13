package qbase.io.lightssh.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "keys")
data class KeyEntity(
  @PrimaryKey val id: String,
  val name: String,
  val type: String,
  val bits: Int?,
  @ColumnInfo(name = "public_key_openssh") val publicKeyOpenSsh: String,
  @ColumnInfo(name = "fingerprint_sha256") val fingerprintSha256: String,
  @ColumnInfo(name = "has_passphrase") val hasPassphrase: Boolean,
  @ColumnInfo(name = "wrap_alias") val wrapAlias: String,
  @ColumnInfo(name = "created_at") val createdAt: Long,
)
