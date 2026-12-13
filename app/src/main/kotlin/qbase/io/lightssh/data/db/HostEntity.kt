package qbase.io.lightssh.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "hosts",
  foreignKeys =
    [
      ForeignKey(
        entity = KeyEntity::class,
        parentColumns = ["id"],
        childColumns = ["key_id"],
        onDelete = ForeignKey.SET_NULL,
      )
    ],
  indices = [Index("key_id")],
)
data class HostEntity(
  @PrimaryKey val id: String,
  val label: String,
  val hostname: String,
  @ColumnInfo(defaultValue = "22") val port: Int,
  val username: String,
  @ColumnInfo(name = "auth_type") val authType: String,
  @ColumnInfo(name = "key_id") val keyId: String?,
  @ColumnInfo(name = "sort_order") val sortOrder: Int,
  @ColumnInfo(name = "created_at") val createdAt: Long,
  @ColumnInfo(name = "last_connected_at") val lastConnectedAt: Long?,
  @ColumnInfo(name = "color_tag") val colorTag: String?,
) {
  companion object {
    const val AUTH_PASSWORD = "password"
    const val AUTH_KEY = "key"
  }
}
