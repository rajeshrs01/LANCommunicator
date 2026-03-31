package com.lancommunicator.discovery

import android.content.Context
import com.lancommunicator.Constants
import com.lancommunicator.NetworkUtils
import com.lancommunicator.Peer
import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Replicates discovery.py from the PC app.
 *
 * Beacon format (UTF-8):
 *   CALL mode : "LAN_COMM|<name>|<ip>"
 *   ROOM mode : "LAN_COMM|<name>|<ip>|<room_id>"
 *
 * Sent to 255.255.255.255:55000 every 2 s.
 * Peers that haven't been heard from in 8 s are dropped.
 */
class Discovery(
    private val context: Context,
    private val deviceName: String,
    val mode: String,          // "call" or "room"
    val roomId: String?,
    private val onPeerFound: (Peer) -> Unit,
    private val onPeerLost:  (Peer) -> Unit,
) {
    private val scope  = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val peers  = mutableMapOf<String, Peer>()  // ip → Peer
    private var socket: DatagramSocket? = null

    val localIp: String by lazy { NetworkUtils.getLocalIp(context) }

    // ── public API ────────────────────────────────────────────

    fun start() {
        scope.launch { runSend() }
        scope.launch { runReceive() }
        scope.launch { runExpiry() }
    }

    fun stop() {
        scope.cancel()
        socket?.close()
    }

    fun getPeers(): List<Peer> = synchronized(peers) { peers.values.toList() }
    fun peerCount(): Int       = synchronized(peers) { peers.size }

    // ── internal loops ────────────────────────────────────────

    private suspend fun runSend() {
        val sock = DatagramSocket().also {
            it.broadcast = true
            socket = it
        }
        val broadcast = InetAddress.getByName(
            NetworkUtils.getBroadcastAddress(localIp)
        )
        while (scope.isActive) {
            try {
                val msg  = buildBeacon()
                val data = msg.toByteArray(Charsets.UTF_8)
                sock.send(DatagramPacket(data, data.size, broadcast,
                    Constants.PORT_DISCOVERY))
            } catch (_: Exception) {}
            delay(Constants.DISCOVERY_INTERVAL_MS)
        }
    }

    private suspend fun runReceive() = withContext(Dispatchers.IO) {
        val sock = try {
            DatagramSocket(Constants.PORT_DISCOVERY).also {
                it.broadcast = true
                it.soTimeout = 500
            }
        } catch (e: Exception) { return@withContext }

        val buf = ByteArray(512)
        while (scope.isActive) {
            try {
                val pkt = DatagramPacket(buf, buf.size)
                sock.receive(pkt)
                val msg    = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                val senderIp = pkt.address.hostAddress ?: continue
                handleBeacon(msg, senderIp)
            } catch (_: Exception) {}
        }
        sock.close()
    }

    private suspend fun runExpiry() {
        while (scope.isActive) {
            delay(1_000)
            val now  = System.currentTimeMillis()
            val lost = mutableListOf<Peer>()
            synchronized(peers) {
                val iter = peers.iterator()
                while (iter.hasNext()) {
                    val entry = iter.next()
                    if (now - entry.value.lastSeen > Constants.PEER_TIMEOUT_MS) {
                        lost.add(entry.value)
                        iter.remove()
                    }
                }
            }
            lost.forEach { onPeerLost(it) }
        }
    }

    // ── helpers ───────────────────────────────────────────────

    private fun buildBeacon(): String {
        val base = "${Constants.BEACON_PREFIX}|$deviceName|$localIp"
        return if (mode == "room" && roomId != null) "$base|$roomId" else base
    }

    private fun handleBeacon(msg: String, senderIp: String) {
        if (!msg.startsWith(Constants.BEACON_PREFIX)) return
        if (senderIp == localIp) return          // ignore ourselves

        val parts = msg.split("|")
        if (parts.size < 3) return
        val name   = parts[1]
        val ip     = parts[2]
        val rid    = if (parts.size >= 4) parts[3] else null

        // Room filter — if we're in room mode, only accept matching room IDs
        if (mode == "room" && roomId != null) {
            if (rid != roomId) return
        }

        val isNew = synchronized(peers) {
            val existing = peers[ip]
            if (existing != null) {
                existing.lastSeen = System.currentTimeMillis()
                false
            } else {
                peers[ip] = Peer(ip = ip, name = name)
                true
            }
        }
        if (isNew) onPeerFound(Peer(ip = ip, name = name))
    }
}
