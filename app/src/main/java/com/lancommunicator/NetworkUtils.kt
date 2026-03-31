package com.lancommunicator

import android.content.Context
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    /**
     * Returns the device's LAN IPv4 address.
     * Tries WifiManager first (fastest on Android), then falls back to
     * enumerating NetworkInterfaces — same logic as get_local_ip() on PC.
     */
    fun getLocalIp(context: Context): String {
        // WifiManager path (works when on Wi-Fi)
        try {
            val wm = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager
            val ip = wm.connectionInfo.ipAddress
            if (ip != 0) {
                return String.format(
                    "%d.%d.%d.%d",
                    ip and 0xff,
                    ip shr 8 and 0xff,
                    ip shr 16 and 0xff,
                    ip shr 24 and 0xff
                )
            }
        } catch (_: Exception) {}

        // Fallback: enumerate interfaces (works over Ethernet / hotspot)
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
            for (iface in ifaces) {
                if (iface.isLoopback || !iface.isUp) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress ?: continue
                    }
                }
            }
        } catch (_: Exception) {}

        return "127.0.0.1"
    }

    /** Build the broadcast address from the local IP (e.g. 192.168.1.255) */
    fun getBroadcastAddress(localIp: String): String {
        val parts = localIp.split(".")
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.255"
        else Constants.BROADCAST_ADDR
    }
}
