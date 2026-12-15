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
import qbase.io.lightssh.logging.AppLog
import qbase.io.lightssh.logging.CrashStore
import android.os.Build
import android.os.Handler
import android.os.Looper
import qbase.io.lightssh.security.AndroidKeystoreKeyVault
import qbase.io.lightssh.session.LocalNetworkPermission
import qbase.io.lightssh.session.NetworkMonitor
import qbase.io.lightssh.session.ServiceForegroundKeeper
import qbase.io.lightssh.session.SessionManager
import qbase.io.lightssh.security.KeyManager
import qbase.io.lightssh.security.KeyVault
import qbase.io.lightssh.security.PasswordStore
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
  val passwordStore: PasswordStore by lazy { PasswordStore(keyVault, appContext.filesDir) }

  /** Last-crash report for the Log screen (DESIGN.md §9.2); installed first thing in [start]. */
  val crashStore = CrashStore(appContext.filesDir, AppLog.buffer, appInfo())

  val userPrompter = UserPrompter()
  val sshClient: SshClient by lazy {
    JschSshClient(knownHostRepository, userPrompter, localNetworkAllowed = { LocalNetworkPermission.isGranted(appContext) })
  }

  private val mainHandler = Handler(Looper.getMainLooper())

  val sessionManager: SessionManager by lazy {
    SessionManager(
      sshClient = sshClient,
      keyManager = keyManager,
      passwordStore = passwordStore,
      hostRepository = hostRepository,
      settingsRepository = settingsRepository,
      prompter = userPrompter,
      foreground = ServiceForegroundKeeper(appContext),
      scope = appScope,
      mainExecutor = { mainHandler.post(it) },
      logSink = AppLog::log,
    )
  }

  /** Called once from [LightSshApp.onCreate]. */
  fun start() {
    crashStore.install()
    AppLog.i("app", "Started: ${appInfo()}")
    if (crashStore.lastCrash.value != null) AppLog.w("app", "The previous run crashed; see the report on the Log screen")
    NetworkMonitor(appContext) { sessionManager.onNetworkLost() }.start()
  }

  private fun appInfo(): String =
    "Light SSH ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE}) on Android ${Build.VERSION.RELEASE} " +
      "(API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}"
}
