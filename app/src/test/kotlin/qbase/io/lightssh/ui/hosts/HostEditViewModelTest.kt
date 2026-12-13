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
import qbase.io.lightssh.testing.testPasswordStore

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
    val vm = HostEditViewModel(null, repo, FakeKeyRepository(), FakeKnownHostRepository(), testPasswordStore())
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
    val vm = HostEditViewModel(null, repo, FakeKeyRepository(), FakeKnownHostRepository(), testPasswordStore())
    vm.save()
    assertTrue(repo.state.value.isEmpty())
    assertFalse(vm.uiState.value.saved)
    assertTrue(vm.uiState.value.errors.isNotEmpty())
  }

  @Test
  fun editExisting_loadsAndKeepsId() = runTest {
    val host = HostProfile(id = "h1", label = "Box", hostname = "box", port = 2200, username = "u", auth = AuthMethod.PublicKey("k1"))
    val repo = FakeHostRepository(listOf(host))
    val vm = HostEditViewModel("h1", repo, FakeKeyRepository(), FakeKnownHostRepository(), testPasswordStore())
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
    val vm = HostEditViewModel("h1", FakeHostRepository(listOf(host)), FakeKeyRepository(), known, testPasswordStore())
    assertTrue(vm.uiState.value.hasSavedHostKey)
    vm.forgetHostKey()
    assertTrue(known.state.value.isEmpty())
    assertFalse(vm.uiState.value.hasSavedHostKey)
  }

  @Test
  fun save_withPassword_storesIt_andEmptyKeepsIt() = runTest {
    val repo = FakeHostRepository()
    val passwords = testPasswordStore()
    val vm = HostEditViewModel(null, repo, FakeKeyRepository(), FakeKnownHostRepository(), passwords)
    vm.onFormChange(HostForm(hostname = "box", username = "me", password = "s3cret"))
    vm.save()
    val id = repo.state.value.single().id
    assertEquals("s3cret", passwords.load(id)?.let(::String))
    assertEquals("", vm.uiState.value.form.password)

    val again = HostEditViewModel(id, repo, FakeKeyRepository(), FakeKnownHostRepository(), passwords)
    assertTrue(again.uiState.value.hasSavedPassword)
    again.save() // empty field keeps the saved password
    assertEquals("s3cret", passwords.load(id)?.let(::String))
  }

  @Test
  fun clearSavedPassword_deletesIt() = runTest {
    val host = HostProfile(id = "h1", label = "Box", hostname = "box", username = "u")
    val passwords = testPasswordStore()
    passwords.save("h1", "pw".toCharArray())
    val vm = HostEditViewModel("h1", FakeHostRepository(listOf(host)), FakeKeyRepository(), FakeKnownHostRepository(), passwords)
    vm.clearSavedPassword()
    assertFalse(passwords.has("h1"))
    assertFalse(vm.uiState.value.hasSavedPassword)
    assertTrue(vm.uiState.value.passwordCleared)
  }

  @Test
  fun switchingToKeyAuth_deletesSavedPassword() = runTest {
    val host = HostProfile(id = "h1", label = "Box", hostname = "box", username = "u")
    val passwords = testPasswordStore()
    passwords.save("h1", "pw".toCharArray())
    val vm = HostEditViewModel("h1", FakeHostRepository(listOf(host)), FakeKeyRepository(), FakeKnownHostRepository(), passwords)
    vm.onFormChange(vm.uiState.value.form.copy(useKey = true, keyId = "k1"))
    vm.save()
    assertFalse(passwords.has("h1"))
  }

  @Test
  fun formToString_hidesPassword() {
    assertFalse(HostForm(password = "s3cret").toString().contains("s3cret"))
  }
}
