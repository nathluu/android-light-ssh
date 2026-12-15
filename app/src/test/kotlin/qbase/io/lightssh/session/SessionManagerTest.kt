package qbase.io.lightssh.session

import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import qbase.io.lightssh.model.AuthMethod
import qbase.io.lightssh.model.HostProfile
import qbase.io.lightssh.model.KeyType
import qbase.io.lightssh.model.SessionState
import qbase.io.lightssh.security.KeyManager
import qbase.io.lightssh.security.KeyVault
import qbase.io.lightssh.ssh.ConnectRequest
import qbase.io.lightssh.ssh.Credentials
import qbase.io.lightssh.ssh.PromptRequest
import qbase.io.lightssh.ssh.PromptResponse
import qbase.io.lightssh.ssh.SshClient
import qbase.io.lightssh.ssh.SshException
import qbase.io.lightssh.ssh.SshSession
import qbase.io.lightssh.ssh.UserPrompter
import qbase.io.lightssh.testing.FakeHostRepository
import qbase.io.lightssh.testing.FakeKeyRepository
import qbase.io.lightssh.testing.FakeSettingsRepository
import qbase.io.lightssh.testing.testPasswordStore

private class StubSession : SshSession {
  val remote = PipedOutputStream()
  override val input = PipedInputStream(remote)
  val stateFlow = MutableStateFlow<SessionState>(SessionState.Connected)
  override val state: StateFlow<SessionState> = stateFlow
  var closed = false

  override suspend fun write(data: ByteArray) = Unit

  override suspend fun resizePty(cols: Int, rows: Int, widthPx: Int, heightPx: Int) = Unit

  override fun close() {
    closed = true
    stateFlow.value = SessionState.Disconnected(null)
    remote.close()
  }
}

/** Records requests; each connect takes the next queued outcome. */
private class ScriptedClient : SshClient {
  val requests: MutableList<ConnectRequest> = Collections.synchronizedList(mutableListOf())
  val passwordsSeen: MutableList<String> = Collections.synchronizedList(mutableListOf())
  val outcomes = ArrayDeque<() -> SshSession>()

  override suspend fun connect(request: ConnectRequest): SshSession {
    requests += request
    (request.credentials as? Credentials.Password)?.let { passwordsSeen += String(it.value) }
    return outcomes.removeFirst()()
  }
}

private class CountingKeeper : ForegroundKeeper {
  var starts = 0
  var stops = 0

  override fun start() {
    starts++
  }

  override fun stop() {
    stops++
  }
}

private class XorVault : KeyVault {
  override val alias = "test"

  override fun encrypt(plaintext: ByteArray) = plaintext.map { (it.toInt() xor 7).toByte() }.toByteArray()

  override fun decrypt(blob: ByteArray) = encrypt(blob)
}

class SessionManagerTest {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val main = Executors.newSingleThreadExecutor()
  private val client = ScriptedClient()
  private val keeper = CountingKeeper()
  private val hosts = FakeHostRepository()
  private val prompter = UserPrompter(timeout = 2.seconds)
  private val keyDir: File = Files.createTempDirectory("keys").toFile()
  private val keyManager = KeyManager(FakeKeyRepository(), XorVault(), keyDir, io = Dispatchers.Unconfined)
  private val passwords = testPasswordStore()
  private val manager =
    SessionManager(client, keyManager, passwords, hosts, FakeSettingsRepository(), prompter, keeper, scope, { main.execute(it) }, clock = { 99L })
  private val host = HostProfile(id = "h", label = "Box", hostname = "box", username = "me")

  @After
  fun tearDown() {
    scope.cancel()
    main.shutdownNow()
  }

  private fun awaitState(id: String, predicate: (SessionState) -> Boolean): SessionState = runBlocking {
    withTimeout(5.seconds) { manager.sessions.first { list -> list.any { it.id == id && predicate(it.state) } } }.first { it.id == id }.state
  }

  @Test
  fun open_connectsAttachesAndWipesPassword() = runBlocking {
    hosts.save(host)
    val stub = StubSession()
    client.outcomes += { stub }
    val password = "pw".toCharArray()
    val id = manager.open(host, password)
    awaitState(id) { it == SessionState.Connected }
    assertEquals(listOf("pw"), client.passwordsSeen)
    assertTrue(password.all { it == '\u0000' })
    assertEquals(1, keeper.starts)
    assertEquals(99L, hosts.get("h")?.lastConnectedAt)
    assertTrue(manager.controller(id) != null)
  }

  @Test
  fun connectFailure_isReportedAndStopsService() = runBlocking {
    client.outcomes += { throw SshException.AuthFailed() }
    val id = manager.open(host, "x".toCharArray())
    val state = awaitState(id) { it is SessionState.Disconnected } as SessionState.Disconnected
    assertTrue(state.reason is SshException.AuthFailed)
    assertEquals(1, keeper.stops)
  }

  @Test
  fun connectFailure_isLoggedWithCauseChain_withoutThePassword() = runBlocking {
    client.outcomes += { throw SshException.Timeout(java.net.SocketTimeoutException("connect timed out")) }
    val id = manager.open(host, "secretpw".toCharArray())
    awaitState(id) { it is SessionState.Disconnected }
    val log = manager.connectionLog(id)
    assertSame(log, client.requests.single().log)
    val messages = log?.lines?.value.orEmpty().map { it.message }
    assertTrue(messages.toString(), "Auth: password (typed)" in messages)
    assertTrue(messages.toString(), "Failed: Connection timed out" in messages)
    assertTrue(messages.toString(), "  caused by: java.net.SocketTimeoutException: connect timed out" in messages)
    assertFalse(messages.any { "secretpw" in it })
  }

  @Test
  fun remoteLogout_marksDisconnected_thenReconnectReusesController() = runBlocking {
    val first = StubSession()
    val second = StubSession()
    client.outcomes += { first }
    client.outcomes += { second }
    val id = manager.open(host, "pw".toCharArray())
    awaitState(id) { it == SessionState.Connected }
    val controller = manager.controller(id)
    first.stateFlow.value = SessionState.Disconnected(null)
    awaitState(id) { it is SessionState.Disconnected }
    manager.reconnect(id, "pw2".toCharArray())
    awaitState(id) { it == SessionState.Connected }
    assertSame(controller, manager.controller(id))
    assertEquals(listOf("pw", "pw2"), client.passwordsSeen)
  }

  @Test
  fun networkLost_failsActiveSessions() = runBlocking {
    val stub = StubSession()
    client.outcomes += { stub }
    val id = manager.open(host, "pw".toCharArray())
    awaitState(id) { it == SessionState.Connected }
    manager.onNetworkLost()
    val state = manager.sessions.value.single().state as SessionState.Disconnected
    assertTrue(state.reason is SshException.NetworkUnavailable)
    assertTrue(stub.closed)
  }

  @Test
  fun close_removesSessionAndStopsService() = runBlocking {
    client.outcomes += { StubSession() }
    val id = manager.open(host, "pw".toCharArray())
    awaitState(id) { it == SessionState.Connected }
    manager.close(id)
    assertTrue(manager.sessions.value.isEmpty())
    assertEquals(null, manager.controller(id))
    assertTrue(keeper.stops >= 1)
  }

  @Test
  fun keyWithPassphrase_promptsAndPassesItOn() = runBlocking {
    val enc = checkNotNull(javaClass.getResource("/keys/ed25519_enc")).readBytes()
    val key = keyManager.import("laptop", enc, "secret".toCharArray(), keepPassphrase = true)
    val keyHost = host.copy(auth = AuthMethod.PublicKey(key.id))
    val asked = CompletableDeferred<PromptRequest>()
    scope.launch {
      prompter.pending.collect { list ->
        list.forEach {
          asked.complete(it.request)
          prompter.respond(it.id, PromptResponse.Answers(listOf("secret".toCharArray())))
        }
      }
    }
    var seen: Credentials.PrivateKey? = null
    var passphrase: String? = null
    client.outcomes += {
      seen = client.requests.last().credentials as Credentials.PrivateKey
      passphrase = seen?.passphrase?.let { String(it) }
      StubSession()
    }
    val id = manager.open(keyHost, null)
    awaitState(id) { it == SessionState.Connected }
    assertEquals(PromptRequest.KeyPassphrase("laptop"), asked.await())
    assertEquals("secret", passphrase)
    assertEquals(KeyType.ED25519, key.type)
  }

  @Test
  fun remember_savesPasswordOnlyAfterSuccess() = runBlocking {
    client.outcomes += { throw SshException.AuthFailed() }
    client.outcomes += { StubSession() }
    val failed = manager.open(host, "typo".toCharArray(), remember = true)
    awaitState(failed) { it is SessionState.Disconnected }
    assertFalse(passwords.has("h"))
    val password = "pw".toCharArray()
    val ok = manager.open(host, password, remember = true)
    awaitState(ok) { it == SessionState.Connected }
    assertEquals("pw", passwords.load("h")?.let(::String))
    assertTrue(password.all { it == '\u0000' })
  }

  @Test
  fun withoutRemember_nothingIsSaved() = runBlocking {
    client.outcomes += { StubSession() }
    val id = manager.open(host, "pw".toCharArray())
    awaitState(id) { it == SessionState.Connected }
    assertFalse(passwords.has("h"))
  }

  @Test
  fun nullPassword_usesSavedOne_alsoOnReconnect() = runBlocking {
    passwords.save("h", "saved-pw".toCharArray())
    val first = StubSession()
    client.outcomes += { first }
    client.outcomes += { StubSession() }
    val id = manager.open(host, null)
    awaitState(id) { it == SessionState.Connected }
    first.stateFlow.value = SessionState.Disconnected(null)
    awaitState(id) { it is SessionState.Disconnected }
    manager.reconnect(id, null)
    awaitState(id) { it == SessionState.Connected }
    assertEquals(listOf("saved-pw", "saved-pw"), client.passwordsSeen)
  }

  @Test
  fun rejectedSavedPassword_isForgotten() = runBlocking {
    passwords.save("h", "old-pw".toCharArray())
    client.outcomes += { throw SshException.AuthFailed() }
    val id = manager.open(host, null)
    val state = awaitState(id) { it is SessionState.Disconnected } as SessionState.Disconnected
    assertTrue((state.reason as SshException.AuthFailed).savedPasswordForgotten)
    assertFalse(passwords.has("h"))
  }

  @Test
  fun rejectedTypedPassword_keepsSavedOne() = runBlocking {
    passwords.save("h", "saved-pw".toCharArray())
    client.outcomes += { throw SshException.AuthFailed() }
    val id = manager.open(host, "typo".toCharArray())
    val state = awaitState(id) { it is SessionState.Disconnected } as SessionState.Disconnected
    assertFalse((state.reason as SshException.AuthFailed).savedPasswordForgotten)
    assertTrue(passwords.has("h"))
  }

  @Test
  fun noPasswordAtAll_failsAsAuthFailed_withoutConnecting() = runBlocking {
    val id = manager.open(host, null)
    val state = awaitState(id) { it is SessionState.Disconnected } as SessionState.Disconnected
    assertTrue(state.reason is SshException.AuthFailed)
    assertTrue(client.requests.isEmpty())
  }
}
