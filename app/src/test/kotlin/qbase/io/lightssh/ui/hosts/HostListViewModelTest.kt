package qbase.io.lightssh.ui.hosts

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.testing.FakeHostRepository
import qbase.io.lightssh.testing.MainDispatcherRule
import qbase.io.lightssh.testing.testPasswordStore

class HostListViewModelTest {
  @get:Rule val mainRule = MainDispatcherRule()

  private val host = HostProfile(id = "1", label = "A", hostname = "a.example.com", username = "me")

  @Test
  fun loadsHostsFromRepository() = runTest {
    val vm = HostListViewModel(FakeHostRepository(listOf(host)), testPasswordStore())
    vm.uiState.launchIn(backgroundScope)
    assertEquals(HostListUiState.Loaded(listOf(host)), vm.uiState.first { it is HostListUiState.Loaded })
  }

  @Test
  fun deleteRemovesHost() = runTest {
    val repo = FakeHostRepository(listOf(host))
    val passwords = testPasswordStore()
    passwords.save("1", "pw".toCharArray())
    val vm = HostListViewModel(repo, passwords)
    vm.uiState.launchIn(backgroundScope)
    vm.uiState.first { it is HostListUiState.Loaded }
    vm.delete("1")
    assertEquals(HostListUiState.Loaded(emptyList()), vm.uiState.first { it == HostListUiState.Loaded(emptyList()) })
    assertFalse(passwords.has("1"))
  }
}
