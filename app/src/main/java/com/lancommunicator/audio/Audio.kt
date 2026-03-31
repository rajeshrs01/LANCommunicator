package com.lancommunicator.audio

import android.media.*
import com.lancommunicator.Constants
import com.lancommunicator.Peer
import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Replicates audio.py from the PC app.
 *
 * Protocol: raw 16-bit PCM, mono, 44100 Hz, sent as UDP on port 55002.
 * Each packet = one 20 ms chunk = 44100 * 0.020 * 2 bytes = 1764 bytes.
 *
 * Capture → send to all peers.
 * Receive from any peer → play immediately via AudioTrack.
 */
class Audio {
    private val scope  = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var peers  = listOf<Peer>()

    val available: Boolean
        get() = AudioRecord.getMinBufferSize(
            Constants.AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ) > 0

    private val chunkSize: Int = (Constants.AUDIO_SAMPLE_RATE *
            Constants.AUDIO_CHANNELS * 2 *           // 16-bit = 2 bytes
            Constants.AUDIO_CHUNK_MS / 1000)

    fun start() {
        if (!available) return
        scope.launch { runCapture() }
        scope.launch { runPlayback() }
    }

    fun stop() {
        scope.cancel()
    }

    fun setPeers(p: List<Peer>) { peers = p }

    // ── capture & send ────────────────────────────────────────

    private suspend fun runCapture() = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            Constants.AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            Constants.AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, chunkSize * 2)
        )
        val sock = DatagramSocket()
        val buf  = ByteArray(chunkSize)
        record.startRecording()
        while (scope.isActive) {
            val read = record.read(buf, 0, chunkSize)
            if (read <= 0) continue
            val currentPeers = peers
            currentPeers.forEach { peer ->
                try {
                    val addr = InetAddress.getByName(peer.ip)
                    sock.send(DatagramPacket(buf, read, addr, Constants.PORT_AUDIO))
                } catch (_: Exception) {}
            }
        }
        record.stop()
        record.release()
        sock.close()
    }

    // ── receive & play ────────────────────────────────────────

    private suspend fun runPlayback() = withContext(Dispatchers.IO) {
        val minBuf = AudioTrack.getMinBufferSize(
            Constants.AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(Constants.AUDIO_SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, chunkSize * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        val sock = try {
            DatagramSocket(Constants.PORT_AUDIO).also { it.soTimeout = 500 }
        } catch (_: Exception) { return@withContext }

        track.play()
        val buf = ByteArray(chunkSize * 2)
        while (scope.isActive) {
            try {
                val pkt = DatagramPacket(buf, buf.size)
                sock.receive(pkt)
                track.write(buf, 0, pkt.length)
            } catch (_: Exception) {}
        }
        track.stop()
        track.release()
        sock.close()
    }
}
