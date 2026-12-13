package qbase.io.lightssh

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import qbase.io.lightssh.data.DataStoreSettingsRepository
import qbase.io.lightssh.data.HostRepository
import qbase.io.lightssh.data.KeyRepository
import qbase.io.lightssh.data.KnownHostRepository
import qbase.io.lightssh.data.RoomHostRepository
import qbase.io.lightssh.data.RoomKeyRepository
import qbase.io.lightssh.data.RoomKnownHostRepository
import qbase.io.lightssh.data.SettingsRepository
import qbase.io.lightssh.data.db.LightSshDatabase
import qbase.io.lightssh.security.AndroidKeystoreKeyVault
import qbase.io.lightssh.security.KeyManager
import qbase.io.lightssh.security.KeyVault
import qbase.io.lightssh.ssh.JschSshClient
import qbase.io.lightssh.ssh.SshClient
import qbase.io.lightssh.ssh.UserPrompter

/** Manual DI graph (DESIGN.md §5). One instance per process, owned by [LightSshApp]. */
class AppContainer(context: Context) {
  private val appContext = context.applicationContext
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  val database: LightSshDatabase by lazy { LightSshDatabase.build(appContext) }

  val hostRepository: HostRepository by lazy { RoomHostRepository(database.hostDao()) }
  val knownHostRepository: KnownHostRepository by lazy { RoomKnownHostRepository(database.knownHostDao()) }
  val keyRepository: KeyRepository by lazy { RoomKeyRepository(database.keyDao()) }
  val settingsRepository: SettingsRepository by lazy { DataStoreSettingsRepository(appContext) }

  val keyVault: KeyVault by lazy { AndroidKeystoreKeyVault() }
  val keyManager: KeyManager by lazy { KeyManager(keyRepository, keyVault, appContext.filesDir) }

  val userPrompter = UserPrompter()
  val sshClient: SshClient by lazy { JschSshClient(knownHostRepository, userPrompter) }
}
