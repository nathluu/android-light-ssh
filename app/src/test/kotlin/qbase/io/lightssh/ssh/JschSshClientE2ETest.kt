package qbase.io.lightssh.ssh

import java.io.ByteArrayOutputStream
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.model.KnownHost
import qbase.io.lightssh.model.SessionState
import qbase.io.lightssh.testing.FakeKnownHostRepository

/**
 * End-to-end against the throwaway Docker sshd (tools/test-sshd). Skipped unless LIGHTSSH_E2E=1.
 * This runs JSch on the JVM (JCE crypto), not on Android (Bouncy Castle); see DESIGN.md §7.1.
 */
class JschSshClientE2ETest {
  private val scope = CoroutineScope(Dispatchers.Default)
  private val knownHosts = FakeKnownHostRepository()
  private val prompter = UserPrompter(timeout = 5.seconds)
  private val client = JschSshClient(knownHosts, prompter)
  private val host = HostProfile(id = "t", label = "test", hostname = "127.0.0.1", port = 2222, username = "tester")
  private val prompts = mutableListOf<PromptRequest>()

  @Before
  fun setUp() {
    assumeTrue("set LIGHTSSH_E2E=1 and run tools/test-sshd/run.sh", System.getenv("LIGHTSSH_E2E") == "1")
    scope.launch {
      prompter.pending.collect { list ->
        list.forEach {
          prompts += it.request
          prompter.respond(it.id, PromptResponse.Accept)
        }
      }
    }
  }

  @After fun tearDown() = scope.cancel()

  private fun key(name: String) = checkNotNull(javaClass.getResource("/keys/$name")).readBytes()

  private fun password(p: String = "tester-pass") = Credentials.Password(p.toCharArray())

  private fun connect(credentials: Credentials, profile: HostProfile = host) = runBlocking { client.connect(ConnectRequest(profile, credentials)) }

  /** Sends a command and reads until its output marker appears (the echoed command line doesn't match). */
  private fun SshSession.run(command: String): String = runBlocking {
    write("$command; echo __END\$((40+2))__\n".toByteArray())
    val out = ByteArrayOutputStream()
    val buf = ByteArray(4096)
    withTimeout(10.seconds) {
      kotlinx.coroutines.withContext(Dispatchers.IO) {
        while (!out.toString().contains("__END42__")) {
          val n = input.read(buf)
          if (n < 0) break
          out.write(buf, 0, n)
        }
      }
    }
    out.toString()
  }

  @Test
  fun password_connectRunAndLogout() {
    val creds = password()
    val session = connect(creds)
    assertTrue("password must be wiped", creds.value.all { it == '\u0000' })
    assertEquals(SessionState.Connected, session.state.value)
    assertTrue(session.run("whoami").contains("tester"))
    assertTrue(session.run("echo \$TERM").contains("xterm-256color"))
    runBlocking { session.resizePty(120, 40, 0, 0) }
    assertTrue(session.run("stty size").contains("40 120"))
    // First connection prompted once for the unknown host key and stored it.
    assertEquals(1, prompts.count { it is PromptRequest.UnknownHostKey })
    assertEquals("[127.0.0.1]:2222", knownHosts.state.value.single().hostPattern)
    assertEquals("ssh-ed25519", knownHosts.state.value.single().keyType)

    runBlocking {
      session.write("exit\n".toByteArray())
      val end = withTimeout(10.seconds) { session.state.first { it is SessionState.Disconnected } }
      assertEquals(SessionState.Disconnected(null), end)
    }
    session.close()
  }

  @Test
  fun ed25519Key_connects() {
    val creds = Credentials.PrivateKey("fixture", key("ed25519"), null)
    connect(creds).use { assertTrue(it.run("whoami").contains("tester")) }
    assertTrue(creds.privateKey.all { it == 0.toByte() })
  }

  @Test
  fun rsaPemKey_connects() {
    connect(Credentials.PrivateKey("fixture", key("rsa_pem"), null)).use { assertTrue(it.run("whoami").contains("tester")) }
  }

  @Test
  fun unauthorizedKey_failsAuth() {
    val e = runCatching { connect(Credentials.PrivateKey("fixture", key("ecdsa"), null)) }.exceptionOrNull()
    assertTrue("$e", e is SshException.AuthFailed)
  }

  @Test
  fun wrongPassword_failsAuth() {
    val e = runCatching { connect(password("wrong")) }.exceptionOrNull()
    assertTrue("$e", e is SshException.AuthFailed)
  }

  @Test
  fun changedHostKey_isRefused() {
    knownHosts.state.value =
      listOf(KnownHost("[127.0.0.1]:2222", "ssh-ed25519", ByteArray(51) { 1 }.also { it[3] = 11; "ssh-ed25519".toByteArray().copyInto(it, 4) }, "SHA256:old", 1))
    val e = runCatching { connect(password()) }.exceptionOrNull()
    assertTrue("$e", e is SshException.HostKeyChanged)
    assertEquals(listOf("ssh-ed25519 SHA256:old"), (e as SshException.HostKeyChanged).expectedFingerprints)
  }

  @Test
  fun rejectedHostKey_isReported() {
    scope.cancel() // stop auto-accepting
    val rejecting = UserPrompter(timeout = 1.seconds)
    val e = runCatching { runBlocking { JschSshClient(knownHosts, rejecting).connect(ConnectRequest(host, password())) } }.exceptionOrNull()
    assertTrue("$e", e is SshException.HostKeyRejected)
    assertTrue(knownHosts.state.value.isEmpty())
  }

  @Test
  fun closedPort_isConnectionRefused() {
    val e = runCatching { connect(password(), host.copy(port = 2)) }.exceptionOrNull()
    assertTrue("$e", e is SshException.ConnectionRefused)
  }

  @Test
  fun unknownHostname_isUnknownHost() {
    val e = runCatching { connect(password(), host.copy(hostname = "no-such-host.invalid")) }.exceptionOrNull()
    assertTrue("$e", e is SshException.UnknownHost)
  }
}
