package qbase.io.lightssh.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import qbase.io.lightssh.R
import qbase.io.lightssh.ssh.SshException

/** User-facing text for an SSH failure (DESIGN.md §9: never show raw exception messages). */
@Composable
fun sshErrorText(error: SshException?): String =
  when (error) {
    null -> stringResource(R.string.error_disconnected)
    is SshException.UnknownHost -> stringResource(R.string.error_unknown_host, error.host)
    is SshException.ConnectionRefused -> stringResource(R.string.error_connection_refused)
    is SshException.Timeout -> stringResource(R.string.error_timeout)
    is SshException.NetworkUnavailable -> stringResource(R.string.error_network)
    is SshException.LocalNetworkBlocked -> stringResource(R.string.error_local_network, error.host)
    is SshException.HostKeyRejected -> stringResource(R.string.error_host_key_rejected)
    is SshException.HostKeyChanged ->
      stringResource(R.string.error_host_key_changed, error.expectedFingerprints.joinToString("\n"), "${error.keyType} ${error.actualFingerprint}")
    is SshException.AuthFailed ->
      stringResource(if (error.savedPasswordForgotten) R.string.error_saved_password_rejected else R.string.error_auth_failed)
    is SshException.AuthCancelled -> stringResource(R.string.error_auth_cancelled)
    is SshException.KeyDecryptFailed -> stringResource(R.string.error_key_decrypt)
    is SshException.ProtocolError -> stringResource(R.string.error_protocol)
    is SshException.Disconnected -> stringResource(R.string.error_connection_lost)
  }
