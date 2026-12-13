package qbase.io.lightssh

import android.os.Bundle
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import qbase.io.lightssh.ui.common.PromptHost
import qbase.io.lightssh.ui.theme.LightSSHTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    // FLAG_SECURE follows the setting (DESIGN.md §8.1).
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.CREATED) {
        appContainer.settingsRepository.settings.map { it.secureScreen }.distinctUntilChanged().collect { secure ->
          if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
          else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
      }
    }
    setContent {
      LightSSHTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          MainNavigation()
          PromptHost(appContainer.userPrompter)
        }
      }
    }
  }
}
