package qbase.io.lightssh

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object HostList : NavKey

/** [hostId] null = create a new host. */
@Serializable data class HostEdit(val hostId: String?) : NavKey

@Serializable data class Terminal(val sessionId: String) : NavKey

@Serializable data object KeyList : NavKey

@Serializable data class KeyDetail(val keyId: String) : NavKey

@Serializable data object Settings : NavKey

@Serializable data object AppLogs : NavKey
