package qbase.io.lightssh.ssh

import java.net.Inet6Address
import java.net.InetAddress

/** Which hosts Android 17 local network protection applies to (DESIGN.md §8.5). */
object LocalNetwork {
  /**
   * True if [hostname] is an mDNS `.local` name or resolves (as JSch will, first address) to a
   * local network address. Blocking: may do a DNS lookup, so call it off the main thread.
   * Unresolvable names are false: the connect attempt reports them.
   */
  fun isLocalHost(hostname: String): Boolean {
    if (hostname.trimEnd('.').endsWith(".local", ignoreCase = true)) return true
    return runCatching { InetAddress.getByName(hostname) }.getOrNull()?.let(::isLocalAddress) == true
  }

  /** Private (RFC 1918), link-local and IPv6 unique-local addresses. Loopback is not "local network". */
  fun isLocalAddress(address: InetAddress): Boolean =
    address.isSiteLocalAddress ||
      address.isLinkLocalAddress ||
      (address is Inet6Address && (address.address[0].toInt() and 0xfe) == 0xfc)
}
