package qbase.io.lightssh.ssh

import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

sealed interface PromptRequest {
  /** Host not in known_hosts. Accept = trust and store. */
  data class UnknownHostKey(val host: String, val port: Int, val keyType: String, val fingerprint: String) : PromptRequest

  /** Server-driven keyboard-interactive prompts (OTP, 2FA). */
  data class KeyboardInteractive(
    val host: String,
    val name: String,
    val instruction: String,
    val prompts: List<String>,
    val echo: List<Boolean>,
  ) : PromptRequest

  /** Passphrase for a key stored with its passphrase kept. */
  data class KeyPassphrase(val keyName: String) : PromptRequest
}

sealed interface PromptResponse {
  data object Accept : PromptResponse

  data object Reject : PromptResponse

  /** Answers for keyboard-interactive or a passphrase; the receiver zeroes them after use. */
  class Answers(val values: List<CharArray>) : PromptResponse
}

class PendingPrompt(val id: Long, val request: PromptRequest)

/**
 * Bridges the SSH connect thread to the UI (DESIGN.md §8.3). The UI observes [pending] and calls
 * [respond]; unanswered prompts are rejected after [timeout].
 */
class UserPrompter(private val timeout: Duration = 60.seconds) {
  private val ids = AtomicLong()
  private val waiting = mutableMapOf<Long, CompletableDeferred<PromptResponse>>()
  private val _pending = MutableStateFlow<List<PendingPrompt>>(emptyList())

  /** Oldest first; the UI shows the first one. */
  val pending: StateFlow<List<PendingPrompt>> = _pending.asStateFlow()

  suspend fun ask(request: PromptRequest): PromptResponse {
    val id = ids.incrementAndGet()
    val deferred = CompletableDeferred<PromptResponse>()
    synchronized(waiting) { waiting[id] = deferred }
    _pending.update { it + PendingPrompt(id, request) }
    try {
      return withTimeoutOrNull(timeout) { deferred.await() } ?: PromptResponse.Reject
    } finally {
      synchronized(waiting) { waiting.remove(id) }
      _pending.update { list -> list.filterNot { it.id == id } }
    }
  }

  fun respond(id: Long, response: PromptResponse) {
    val deferred = synchronized(waiting) { waiting[id] }
    if (deferred == null || !deferred.complete(response)) {
      (response as? PromptResponse.Answers)?.values?.forEach { it.fill('\u0000') }
    }
  }
}
