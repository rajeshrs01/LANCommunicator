package com.lancommunicator.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.*
import com.lancommunicator.Constants
import com.lancommunicator.Peer
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer

/**
 * Replicates video.py from the PC app.
 *
 * Protocol: JPEG bytes sent as UDP datagrams on port 55003.
 * Each frame is prefixed with a 4-byte little-endian sender-IP hash so
 * the receiver can associate frames with the correct peer tile.
 *
 *  Packet layout:
 *    [4 bytes: IP hash LE int32] [JPEG bytes ...]
 *
 * The PC video.py sends raw JPEG without a header; we handle both:
 *  - packets ≥ 5 bytes starting with 0xFF 0xD8 (JPEG magic) → no header
 *  - otherwise → first 4 bytes = IP hash, rest = JPEG
 *
 * Local camera frames are flipped horizontally before display so the
 * preview is NOT mirrored (matches the PC fix).
 */
class Video(
    private val onLocalBitmap:  (Bitmap) -> Unit,
    private val onRemoteBitmap: (ip: String, Bitmap) -> Unit,
) {
    private val scope  = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var peers  = listOf<Peer>()
    private var sendSocket: DatagramSocket? = null

    val available = true   // CameraX handles availability checks

    fun start() {
        scope.launch { runReceive() }
    }

    fun stop() {
        scope.cancel()
        sendSocket?.close()
    }

    fun setPeers(p: List<Peer>) { peers = p }

    /**
     * Called by CameraX ImageAnalysis on a background thread.
     * Converts YUV → JPEG, flips horizontally for local display,
     * sends compressed JPEG to all peers.
     */
    fun onCameraFrame(image: ImageProxy) {
        val bmp = image.toBitmap() ?: run { image.close(); return }
        image.close()

        // Rotate to upright if needed (CameraX gives rotation metadata)
        val rotated = bmp.rotate(image.imageInfo.rotationDegrees.toFloat())

        // ── local preview: flip horizontally so it's NOT mirrored ──
        val forDisplay = rotated.flipHorizontal()
        onLocalBitmap(forDisplay)

        // ── network: send the non-flipped frame so remote peers see
        //    correct orientation (they receive what the camera actually
        //    captures, not the mirror-corrected version) ──
        val jpeg = rotated.toJpegBytes(Constants.VIDEO_JPEG_QUALITY)
        sendToAllPeers(jpeg)
    }

    // ── send ──────────────────────────────────────────────────

    private fun sendToAllPeers(jpeg: ByteArray) {
        if (jpeg.size > Constants.MAX_UDP_PAYLOAD) return
        val sock = sendSocket ?: DatagramSocket().also { sendSocket = it }
        val currentPeers = peers
        currentPeers.forEach { peer ->
            try {
                val addr = InetAddress.getByName(peer.ip)
                sock.send(DatagramPacket(jpeg, jpeg.size, addr, Constants.PORT_VIDEO))
            } catch (_: Exception) {}
        }
    }

    // ── receive ───────────────────────────────────────────────

    private suspend fun runReceive() = withContext(Dispatchers.IO) {
        val sock = try {
            DatagramSocket(Constants.PORT_VIDEO).also { it.soTimeout = 500 }
        } catch (_: Exception) { return@withContext }

        val buf = ByteArray(Constants.MAX_UDP_PAYLOAD + 16)
        while (scope.isActive) {
            try {
                val pkt = DatagramPacket(buf, buf.size)
                sock.receive(pkt)
                val senderIp = pkt.address.hostAddress ?: continue
                val len      = pkt.length
                if (len < 2) continue

                // Detect JPEG magic (0xFF 0xD8) to handle both PC and mobile senders
                val jpegOffset = if (buf[0] == 0xFF.toByte() && buf[1] == 0xD8.toByte()) 0 else 4

                val bmp = BitmapFactory.decodeByteArray(buf, jpegOffset,
                    len - jpegOffset) ?: continue
                onRemoteBitmap(senderIp, bmp)
            } catch (_: Exception) {}
        }
        sock.close()
    }
}

// ── Bitmap / ImageProxy extensions ───────────────────────────

private fun ImageProxy.toBitmap(): Bitmap? {
    val yBuffer = planes[0].buffer
    val uBuffer = planes[1].buffer
    val vBuffer = planes[2].buffer
    val ySize   = yBuffer.remaining()
    val uSize   = uBuffer.remaining()
    val vSize   = vBuffer.remaining()
    val nv21    = ByteArray(ySize + uSize + vSize)
    yBuffer.get(nv21, 0, ySize)
    vBuffer.get(nv21, ySize, vSize)
    uBuffer.get(nv21, ySize + vSize, uSize)
    val yuvImg  = android.graphics.YuvImage(
        nv21, android.graphics.ImageFormat.NV21, width, height, null)
    val out     = ByteArrayOutputStream()
    yuvImg.compressToJpeg(android.graphics.Rect(0, 0, width, height), 100, out)
    val bytes   = out.toByteArray()
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}

private fun Bitmap.rotate(degrees: Float): Bitmap {
    if (degrees == 0f) return this
    val m = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(this, 0, 0, width, height, m, true)
}

private fun Bitmap.flipHorizontal(): Bitmap {
    val m = Matrix().apply { postScale(-1f, 1f, width / 2f, height / 2f) }
    return Bitmap.createBitmap(this, 0, 0, width, height, m, true)
}

private fun Bitmap.toJpegBytes(quality: Int): ByteArray {
    val out = ByteArrayOutputStream()
    compress(Bitmap.CompressFormat.JPEG, quality, out)
    return out.toByteArray()
}
