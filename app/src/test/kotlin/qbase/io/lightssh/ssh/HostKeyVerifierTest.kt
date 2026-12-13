package qbase.io.lightssh.ssh

import com.jcraft.jsch.HostKeyRepository
import java.nio.ByteBuffer
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import qbase.io.lightssh.model.KnownHost
import qbase.io.lightssh.security.Fingerprints
import qbase.io.lightssh.testing.FakeKnownHostRepository

class HostKeyVerifierTest {
  private val scope = CoroutineScope(Dispatchers.Default)

  @After fun tearDown() = scope.cancel()

  private fun blob(type: String, payload: Byte): ByteArray {
    val t = type.toByteArray()
    return ByteBuffer.allocate(4 + t.size + 4).putInt(t.size).put(t).put(byteArrayOf(0, 0, 0, payload)).array()
  }

  /** Answers every prompt with [response] and records the requests. */
  private fun autoAnswer(prompter: UserPrompter, response: PromptResponse, seen: MutableList<PromptRequest>) =
    scope.launch {
      prompter.pending.collect { list -> list.forEach { seen += it.request; prompter.respond(it.id, response) } }
    }

  @Test
  fun keyTypeOf_readsFirstString() = assertEquals("ssh-ed25519", HostKeyVerifier.keyTypeOf(blob("ssh-ed25519", 1)))

  @Test
  fun unknownHost_accepted_isStoredAndOk() {
    val repo = FakeKnownHostRepository()
    val prompter = UserPrompter()
    val seen = mutableListOf<PromptRequest>()
    autoAnswer(prompter, PromptResponse.Accept, seen)
    val v = HostKeyVerifier("Example.com", 2222, repo, prompter, clock = { 7 })
    val key = blob("ssh-ed25519", 1)
    assertEquals(HostKeyRepository.OK, v.check("[example.com]:2222", key))
    val stored = runBlocking { repo.forPattern("[example.com]:2222") }.single()
    assertEquals(Fingerprints.sha256(key), stored.fingerprintSha256)
    assertEquals(7, stored.addedAt)
    assertEquals(PromptRequest.UnknownHostKey("Example.com", 2222, "ssh-ed25519", Fingerprints.sha256(key)), seen.single())
    // Second connection: no prompt.
    assertEquals(HostKeyRepository.OK, HostKeyVerifier("example.com", 2222, repo, prompter).check(null, key))
    assertEquals(1, seen.size)
  }

  @Test
  fun unknownHost_rejected_isNotStored() {
    val repo = FakeKnownHostRepository()
    val prompter = UserPrompter()
    autoAnswer(prompter, PromptResponse.Reject, mutableListOf())
    val v = HostKeyVerifier("h", 22, repo, prompter)
    assertEquals(HostKeyRepository.NOT_INCLUDED, v.check("h", blob("ssh-ed25519", 1)))
    assertTrue(v.rejected)
    assertTrue(repo.state.value.isEmpty())
  }

  @Test
  fun unanswered_prompt_timesOutAsReject() {
    val v = HostKeyVerifier("h", 22, FakeKnownHostRepository(), UserPrompter(timeout = 50.milliseconds))
    assertEquals(HostKeyRepository.NOT_INCLUDED, v.check("h", blob("ssh-ed25519", 1)))
    assertTrue(v.rejected)
  }

  @Test
  fun changedKey_sameType_isChanged() {
    val old = blob("ssh-ed25519", 1)
    val repo = FakeKnownHostRepository(listOf(KnownHost("h", "ssh-ed25519", old, Fingerprints.sha256(old), 1)))
    val v = HostKeyVerifier("h", 22, repo, UserPrompter())
    val new = blob("ssh-ed25519", 2)
    assertEquals(HostKeyRepository.CHANGED, v.check("h", new))
    assertEquals(Fingerprints.sha256(new), v.mismatch?.actualFingerprint)
    assertEquals(listOf("ssh-ed25519 ${Fingerprints.sha256(old)}"), v.mismatch?.expectedFingerprints)
  }

  @Test
  fun onlyOtherTypeKnown_isChanged_notPrompted() {
    val rsa = blob("ssh-rsa", 1)
    val repo = FakeKnownHostRepository(listOf(KnownHost("h", "ssh-rsa", rsa, Fingerprints.sha256(rsa), 1)))
    val prompter = UserPrompter(timeout = 50.milliseconds)
    val v = HostKeyVerifier("h", 22, repo, prompter)
    assertEquals(HostKeyRepository.CHANGED, v.check("h", blob("ssh-ed25519", 1)))
    assertTrue(prompter.pending.value.isEmpty())
  }

  @Test
  fun knownKey_isOk_withoutMismatch() {
    val key = blob("ssh-ed25519", 3)
    val repo = FakeKnownHostRepository(listOf(KnownHost("h", "ssh-ed25519", key, Fingerprints.sha256(key), 1)))
    val v = HostKeyVerifier("h", 22, repo, UserPrompter())
    assertEquals(HostKeyRepository.OK, v.check("h", key))
    assertNull(v.mismatch)
  }

  @Test
  fun prompter_wipesAnswersForUnknownPrompt() = runBlocking {
    val prompter = UserPrompter()
    val secret = "otp".toCharArray()
    prompter.respond(999, PromptResponse.Answers(listOf(secret)))
    assertTrue(secret.all { it == '\u0000' })
    assertTrue(prompter.pending.first().isEmpty())
  }
}
