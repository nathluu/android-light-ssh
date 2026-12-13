package qbase.io.lightssh.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class Settings(
  val fontSizeSp: Int = DEFAULT_FONT_SIZE_SP,
  val keepScreenOn: Boolean = false,
  val secureScreen: Boolean = false,
  val scrollbackLines: Int = DEFAULT_SCROLLBACK,
) {
  companion object {
    const val DEFAULT_FONT_SIZE_SP = 14
    const val DEFAULT_SCROLLBACK = 5_000
    val FONT_SIZE_RANGE = 8..32
    val SCROLLBACK_RANGE = 500..50_000
  }
}

interface SettingsRepository {
  val settings: Flow<Settings>

  suspend fun update(transform: (Settings) -> Settings)
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class DataStoreSettingsRepository(context: Context) : SettingsRepository {
  private val store = context.applicationContext.settingsDataStore

  override val settings: Flow<Settings> =
    store.data.map { p ->
      Settings(
        fontSizeSp = (p[FONT_SIZE] ?: Settings.DEFAULT_FONT_SIZE_SP).coerceIn(Settings.FONT_SIZE_RANGE),
        keepScreenOn = p[KEEP_SCREEN_ON] ?: false,
        secureScreen = p[SECURE_SCREEN] ?: false,
        scrollbackLines = (p[SCROLLBACK] ?: Settings.DEFAULT_SCROLLBACK).coerceIn(Settings.SCROLLBACK_RANGE),
      )
    }

  override suspend fun update(transform: (Settings) -> Settings) {
    store.edit { p ->
      val current =
        Settings(
          fontSizeSp = p[FONT_SIZE] ?: Settings.DEFAULT_FONT_SIZE_SP,
          keepScreenOn = p[KEEP_SCREEN_ON] ?: false,
          secureScreen = p[SECURE_SCREEN] ?: false,
          scrollbackLines = p[SCROLLBACK] ?: Settings.DEFAULT_SCROLLBACK,
        )
      val next = transform(current)
      p[FONT_SIZE] = next.fontSizeSp.coerceIn(Settings.FONT_SIZE_RANGE)
      p[KEEP_SCREEN_ON] = next.keepScreenOn
      p[SECURE_SCREEN] = next.secureScreen
      p[SCROLLBACK] = next.scrollbackLines.coerceIn(Settings.SCROLLBACK_RANGE)
    }
  }

  private companion object {
    val FONT_SIZE = intPreferencesKey("font_size_sp")
    val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    val SECURE_SCREEN = booleanPreferencesKey("secure_screen")
    val SCROLLBACK = intPreferencesKey("scrollback_lines")
  }
}
