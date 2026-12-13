package qbase.io.lightssh.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import qbase.io.lightssh.model.HostProfile
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** UI tests for [qbase.io.lightssh.ui.main.MainScreen]. */
class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun setup() {
    composeTestRule.setContent { MainScreen(FAKE_HOSTS) }
  }

  @Test
  fun hosts_areDisplayed() {
    FAKE_HOSTS.forEach { composeTestRule.onNodeWithText(it.label).assertExists() }
  }
}

private val FAKE_HOSTS =
  listOf(
    HostProfile(id = "1", label = "Server A", host = "a.example.com", username = "me"),
    HostProfile(id = "2", label = "Server B", host = "b.example.com", port = 2222, username = "me"),
  )
