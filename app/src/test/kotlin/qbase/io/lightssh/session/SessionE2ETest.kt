package qbase.io.lightssh.session

import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.model.SessionState
import qbase.io.lightssh.security.KeyManager
import qbase.io.lightssh.ssh.JschSshClient
import qbase.io.lightssh.ssh.PromptResponse
import qbase.io.lightssh.ssh.UserPrompter
import qbase.io.lightssh.testing.FakeHostRepository
import qbase.io.lightssh.testing.FakeKeyRepository
import qbase.io.lightssh.testing.FakeKnownHostRepository
import qbase.io.lightssh.testing.FakeSettingsRepository
import qbase.io.lightssh.testing.testPasswordStore
import qbase.io.lightssh.ssh.SshException

/** Whole stack against the Docker sshd: SessionManager → JSch → controller → Termux emulator. LIGHTSSH_E2E=1 only. */
class SessionE2ETest {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val main = Executors.newSingleThreadExecutor()
  private val prompter = UserPrompter(timeout = 5.seconds)

  @Before
  fun setUp() {
    assumeTrue("set LIGHTSSH_E2E=1 and run tools/test-sshd/run.sh", System.getenv("LIGHTSSH_E2E") == "1")
    scope.launch { prompter.pending.collect { list -> list.forEach { prompter.respond(it.id, PromptResponse.Accept) } } }
  }

  @After
  fun tearDown() {
    scope.cancel()
    main.shutdownNow()
  }

  private val passwords = testPasswordStore()

  private fun newManager(): SessionManager {
    val keyManager = KeyManager(FakeKeyRepository(), object : qbase.io.lightssh.security.KeyVault {
      override val alias = "x"
      override fun encrypt(plaintext: ByteArray) = plaintext
      override fun decrypt(blob: ByteArray) = blob
    }, Files.createTempDirectory("k").toFile())
    return SessionManager(
        JschSshClient(FakeKnownHostRepository(), prompter),
        keyManager,
        passwords,
        FakeHostRepository(),
        FakeSettingsRepository(),
        prompter,
        object : ForegroundKeeper {
          override fun start() = Unit
          override fun stop() = Unit
        },
        scope,
        { main.execute(it) },
      )
  }

  @Test
  fun typeCommandAndSeeOutputInEmulator(): Unit = runBlocking {
    val manager = newManager()
    val host = HostProfile(id = "t", label = "docker", hostname = "127.0.0.1", port = 2222, username = "tester")
    val id = manager.open(host, "tester-pass".toCharArray())
    val controller = checkNotNull(manager.controller(id))
    main.submit { controller.updateSize(100, 30, 10, 20) }.get()
    withTimeout(15.seconds) { manager.sessions.first { it.single().state == SessionState.Connected } }

    main.submit { controller.write("echo hello-\$((6*7))\r") }.get()
    val deadline = System.currentTimeMillis() + 10_000
    var screen = ""
    while (System.currentTimeMillis() < deadline) {
      screen = main.submit<String> { controller.emulator.screen.transcriptText }.get(5, TimeUnit.SECONDS)
      if (screen.contains("hello-42")) break
      Thread.sleep(50)
    }
    assertTrue(screen, screen.contains("hello-42"))

    main.submit { controller.write("exit\r") }.get()
    withTimeout(10.seconds) { manager.sessions.first { it.single().state is SessionState.Disconnected } }
  }

  @Test
  fun rememberedPassword_connectsWithoutTyping_andWrongOneIsForgotten(): Unit = runBlocking {
    val manager = newManager()
    val host = HostProfile(id = "t", label = "docker", hostname = "127.0.0.1", port = 2222, username = "tester")
    suspend fun openAndWait(password: CharArray?, remember: Boolean): SessionState {
      val id = manager.open(host, password, remember)
      return withTimeout(15.seconds) {
        manager.sessions.first { list -> list.single { it.id == id }.state != SessionState.Connecting }
      }.single { it.id == id }.state.also { manager.close(id) }
    }

    assertEquals(SessionState.Connected, openAndWait("tester-pass".toCharArray(), remember = true))
    assertTrue(passwords.has("t"))
    assertEquals(SessionState.Connected, openAndWait(null, remember = false)) // saved password, nothing typed

    passwords.save("t", "wrong-pass".toCharArray())
    val failed = openAndWait(null, remember = false) as SessionState.Disconnected
    assertTrue((failed.reason as SshException.AuthFailed).savedPasswordForgotten)
    assertFalse(passwords.has("t"))
  }
}
