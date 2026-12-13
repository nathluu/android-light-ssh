package qbase.io.lightssh.ui.main

import qbase.io.lightssh.data.InMemoryHostRepository
import junit.framework.TestCase.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MainScreenViewModelTest {
  @Test
  fun uiState_initiallyLoading() = runTest {
    val viewModel = MainScreenViewModel(InMemoryHostRepository())
    assertEquals(MainScreenUiState.Loading, viewModel.uiState.first())
  }
}
