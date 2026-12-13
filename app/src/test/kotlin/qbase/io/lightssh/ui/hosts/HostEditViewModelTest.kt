package qbase.io.lightssh.ui.hosts

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.testing.FakeHostRepository
import qbase.io.lightssh.testing.FakeKeyRepository
import qbase.io.lightssh.testing.FakeKnownHostRepository
import qbase.io.lightssh.testing.MainDispatcherRule

class HostEditViewModelTest {
  @get:Rule val mainRule = MainDispatcherRule()

  @Test
  fun validate_reportsMissingAndInvalidFields() {
    val errors = HostEditViewModel.validate(HostForm(hostname = "", port = "70000", username = " ", useKey = true))
    assertEquals(FieldError.REQUIRED, errors[HostEditViewModel.FIELD_HOSTNAME])
    assertEquals(FieldError.INVALID_PORT, errors[HostEditViewModel.FIELD_PORT])
    assertEquals(FieldError.REQUIRED, errors[HostEditViewModel.FIELD_USERNAME])
    assertEquals(FieldError.KEY_REQUIRED, errors[HostEditViewModel.FIELD_KEY])
  }

  @Test
  fun validate_rejectsHostnameWithSpaces() {
    val errors = HostEditViewModel.validate(HostForm(hostname = "bad host", username = "me"))
    assertEquals(FieldError.INVALID_HOSTNAME, errors[HostEditViewModel.FIELD_HOSTNAME])
  }

  @Test
  fun validate_acceptsIpv6AndPort() {
    assertTrue(HostEditViewModel.validate(HostForm(hostname = "fe80::1", port = "2222", username = "me")).isEmpty())
  }

  @Test
  fun save_newHost_trimsAndDefaultsLabel() = runTest {
    val repo = FakeHostRepository()
    val vm = HostEditViewModel(null, repo, FakeKeyRepository(), FakeKnownHostRepository())
    vm.onFormChange(HostForm(hostname = " example.com ", port = "22", username = " me "))
    vm.save()
    val saved = repo.state.value.single()
    assertEquals("example.com", saved.label)
    assertEquals("example.com", saved.hostname)
    assertEquals("me", saved.username)
    assertEquals(AuthMethod.Password, saved.auth)
    assertTrue(vm.uiState.value.saved)
  }

  @Test
  fun save_invalidForm_doesNotSave() = runTest {
    val repo = FakeHostRepository()
    val vm = HostEditViewModel(null, repo, FakeKeyRepository(), FakeKnownHostRepository())
    vm.save()
    assertTrue(repo.state.value.isEmpty())
    assertFalse(vm.uiState.value.saved)
    assertTrue(vm.uiState.value.errors.isNotEmpty())
  }

  @Test
  fun editExisting_loadsAndKeepsId() = runTest {
    val host = HostProfile(id = "h1", label = "Box", hostname = "box", port = 2200, username = "u", auth = AuthMethod.PublicKey("k1"))
    val repo = FakeHostRepository(listOf(host))
    val vm = HostEditViewModel("h1", repo, FakeKeyRepository(), FakeKnownHostRepository())
    val form = vm.uiState.value.form
    assertEquals("2200", form.port)
    assertTrue(form.useKey)
    assertEquals("k1", form.keyId)
    vm.onFormChange(form.copy(label = "Renamed"))
    vm.save()
    assertEquals(listOf(host.copy(label = "Renamed")), repo.state.value)
  }

  @Test
  fun forgetHostKey_removesSavedKeyForHostPattern() = runTest {
    val host = HostProfile(id = "h1", label = "Box", hostname = "Box", port = 2200, username = "u")
    val known = FakeKnownHostRepository(listOf(qbase.io.lightssh.model.KnownHost("[box]:2200", "ssh-ed25519", byteArrayOf(1), "SHA256:x", 1)))
    val vm = HostEditViewModel("h1", FakeHostRepository(listOf(host)), FakeKeyRepository(), known)
    assertTrue(vm.uiState.value.hasSavedHostKey)
    vm.forgetHostKey()
    assertTrue(known.state.value.isEmpty())
    assertFalse(vm.uiState.value.hasSavedHostKey)
  }
}
