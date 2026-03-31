package com.lancommunicator.chat

import com.lancommunicator.Constants
import com.lancommunicator.Peer
import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Replicates chat.py from the PC app.
 *
 * Message format (UTF-8):  "<sender_name>|<text>"
 * Sent as UDP unicast to each peer on port 55001.
 */
class Chat(
    private val deviceName: String,
    private val onMessage: (sender: String, text: String) -> Unit,
) {
    private val scope  = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var socket: DatagramSocket? = null

    fun start() {
        scope.launch { runReceive() }
    }

    fun stop() {
        scope.cancel()
        socket?.close()
    }

    /** Send [text] to all [peers] (unicast). */
    fun send(text: String, peers: List<Peer>) {
        val payload = "$deviceName|$text".toByteArray(Charsets.UTF_8)
        scope.launch {
            val sock = try { DatagramSocket() } catch (_: Exception) { return@launch }
            peers.forEach { peer ->
                try {
                    val addr = InetAddress.getByName(peer.ip)
                    sock.send(DatagramPacket(payload, payload.size, addr,
                        Constants.PORT_CHAT))
                } catch (_: Exception) {}
            }
            sock.close()
        }
    }

    // ── receive loop ─────────────────────────────────────────

    private suspend fun runReceive() = withContext(Dispatchers.IO) {
        val sock = try {
            DatagramSocket(Constants.PORT_CHAT).also {
                it.soTimeout = 500
                socket = it
            }
        } catch (_: Exception) { return@withContext }

        val buf = ByteArray(4096)
        while (scope.isActive) {
            try {
                val pkt = DatagramPacket(buf, buf.size)
                sock.receive(pkt)
                val msg    = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                val idx    = msg.indexOf('|')
                if (idx < 0) continue
                val sender = msg.substring(0, idx)
                val text   = msg.substring(idx + 1)
                onMessage(sender, text)
            } catch (_: Exception) {}
        }
        sock.close()
    }
}
