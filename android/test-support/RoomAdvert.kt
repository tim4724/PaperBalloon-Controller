package games.paperballoon.controller.testing

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo

/**
 * Advertises a room on the LAN as a display would (CONTRACT §8) until closed. [context]'s
 * package is the one advertising, so the one that needs Local Network access. Nothing
 * listens on the port: the launcher reads only the label and the code.
 */
fun advertiseRoom(context: Context, label: String, code: String): AutoCloseable {
  val nsd = context.getSystemService(NsdManager::class.java)
  val service = NsdServiceInfo().apply {
    serviceName = "$label · Paper Balloon"
    serviceType = "_paperballoon._tcp."
    port = 9
    setAttribute("c", code)
  }
  val registration = object : NsdManager.RegistrationListener {
    override fun onServiceRegistered(info: NsdServiceInfo) = Unit
    override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
    override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
    override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
  }
  nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, registration)
  return AutoCloseable { nsd.unregisterService(registration) }
}
