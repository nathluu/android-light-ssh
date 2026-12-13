package qbase.io.lightssh

import android.app.Application
import android.content.Context

class LightSshApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }
}

val Context.appContainer: AppContainer
  get() = (applicationContext as LightSshApp).container
