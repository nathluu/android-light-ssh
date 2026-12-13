package qbase.io.lightssh.ssh

import qbase.io.lightssh.model.HostProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [SshClient] backed by JSch (com.github.mwiede:jsch). */
class JschSshClient : SshClient {
  override suspend fun connect(host: HostProfile, credentials: Credentials): SshSession =
    withContext(Dispatchers.IO) {
      // TODO: open com.jcraft.jsch.Session, verify host key against known_hosts,
      //  open a "shell" ChannelShell with a PTY and wrap it in an SshSession.
      throw NotImplementedError("SSH connection not implemented yet")
    }
}
