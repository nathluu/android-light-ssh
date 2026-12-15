package qbase.io.lightssh.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import qbase.io.lightssh.MainActivity
import qbase.io.lightssh.R
import qbase.io.lightssh.appContainer
import qbase.io.lightssh.model.SessionState
import qbase.io.lightssh.logging.AppLog

/**
 * Keeps the process at foreground priority while sessions are open (DESIGN.md §10.2).
 * Holds no session logic: all state lives in [SessionManager].
 */
class SshConnectionService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var observing = false

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    getSystemService(NotificationManager::class.java)
      .createNotificationChannel(
        NotificationChannel(CHANNEL_ID, getString(R.string.notification_channel_sessions), NotificationManager.IMPORTANCE_LOW)
      )
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val manager = appContainer.sessionManager
    // startForeground must be called for every startForegroundService, even when stopping right after.
    startForeground(NOTIFICATION_ID, buildNotification(activeCount(manager.sessions.value)), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    if (intent?.action == ACTION_DISCONNECT_ALL) {
      manager.closeAll()
      stopSelf()
      return START_NOT_STICKY
    }
    if (!observing) {
      observing = true
      scope.launch {
        manager.sessions.collect { sessions ->
          val count = activeCount(sessions)
          if (count == 0) stopSelf()
          else getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(count))
        }
      }
    }
    return START_NOT_STICKY
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }

  private fun activeCount(sessions: List<SessionInfo>) =
    sessions.count { it.state == SessionState.Connected || it.state == SessionState.Connecting }

  private fun buildNotification(count: Int): Notification {
    val open =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
      )
    val disconnect =
      PendingIntent.getService(
        this,
        1,
        Intent(this, SshConnectionService::class.java).setAction(ACTION_DISCONNECT_ALL),
        PendingIntent.FLAG_IMMUTABLE,
      )
    return Notification.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_notification)
      .setContentTitle(resources.getQuantityString(R.plurals.notification_active_sessions, count, count))
      .setContentIntent(open)
      .setOngoing(true)
      .setCategory(Notification.CATEGORY_SERVICE)
      .addAction(Notification.Action.Builder(null, getString(R.string.disconnect_all), disconnect).build())
      .build()
  }

  companion object {
    private const val CHANNEL_ID = "sessions"
    private const val NOTIFICATION_ID = 1
    const val ACTION_DISCONNECT_ALL = "qbase.io.lightssh.DISCONNECT_ALL"
  }
}

/** Starts/stops [SshConnectionService]. Starting happens on a user action, so it's allowed from the foreground. */
class ServiceForegroundKeeper(private val context: Context) : ForegroundKeeper {
  override fun start() {
    runCatching { context.startForegroundService(Intent(context, SshConnectionService::class.java)) }
      .onFailure { AppLog.e("service", "Could not start the foreground service; sessions may stop in the background", it) }
  }

  override fun stop() {
    if (context.stopService(Intent(context, SshConnectionService::class.java))) AppLog.i("service", "Foreground service stopped")
  }
}
