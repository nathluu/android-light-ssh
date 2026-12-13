package qbase.io.lightssh.data

import qbase.io.lightssh.model.HostProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

interface HostRepository {
  val hosts: Flow<List<HostProfile>>

  suspend fun save(host: HostProfile)

  suspend fun delete(id: String)
}

/** In-memory placeholder. TODO: replace with persistent storage (DataStore or Room). */
class InMemoryHostRepository(initial: List<HostProfile> = emptyList()) : HostRepository {
  private val state = MutableStateFlow(initial)
  override val hosts: Flow<List<HostProfile>> = state.asStateFlow()

  override suspend fun save(host: HostProfile) {
    state.update { list -> list.filterNot { it.id == host.id } + host }
  }

  override suspend fun delete(id: String) {
    state.update { list -> list.filterNot { it.id == id } }
  }
}
