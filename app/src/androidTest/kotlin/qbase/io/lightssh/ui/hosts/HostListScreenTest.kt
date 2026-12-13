package qbase.io.lightssh.ui.hosts

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import qbase.io.lightssh.model.HostProfile

class HostListScreenTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val hosts =
    listOf(
      HostProfile(id = "1", label = "Server A", hostname = "a.example.com", username = "me"),
      HostProfile(id = "2", label = "Server B", hostname = "b.example.com", port = 2222, username = "me"),
    )

  @Test
  fun showsHostsAndConnectsOnTap() {
    var connected: HostProfile? = null
    rule.setContent {
      HostListScreen(HostListUiState.Loaded(hosts), onAddHost = {}, onEditHost = {}, onDeleteHost = {}, onConnect = { connected = it }, onOpenKeys = {})
    }
    rule.onNodeWithText("Server A").assertExists()
    rule.onNodeWithText("me@b.example.com:2222").assertExists()
    rule.onNodeWithText("Server B").performClick()
    assertEquals("2", connected?.id)
  }

  @Test
  fun showsEmptyState() {
    rule.setContent {
      HostListScreen(HostListUiState.Loaded(emptyList()), onAddHost = {}, onEditHost = {}, onDeleteHost = {}, onConnect = {}, onOpenKeys = {})
    }
    rule.onNodeWithText("No saved hosts yet. Tap + to add one.").assertExists()
  }
}
