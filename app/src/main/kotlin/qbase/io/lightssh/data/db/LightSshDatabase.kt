package qbase.io.lightssh.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [HostEntity::class, KnownHostEntity::class, KeyEntity::class],
  version = 1,
  exportSchema = true,
)
abstract class LightSshDatabase : RoomDatabase() {
  abstract fun hostDao(): HostDao

  abstract fun knownHostDao(): KnownHostDao

  abstract fun keyDao(): KeyDao

  companion object {
    const val NAME = "lightssh.db"

    /** Every schema change needs a Migration here; destructive migration is never allowed. */
    fun build(context: Context): LightSshDatabase =
      Room.databaseBuilder(context, LightSshDatabase::class.java, NAME).build()
  }
}
