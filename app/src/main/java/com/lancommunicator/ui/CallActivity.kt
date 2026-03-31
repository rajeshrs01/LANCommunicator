package com.lancommunicator.ui

import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.lancommunicator.Constants
import com.lancommunicator.NetworkUtils
import com.lancommunicator.Peer
import com.lancommunicator.audio.Audio
import com.lancommunicator.chat.Chat
import com.lancommunicator.databinding.ActivityCallBinding
import com.lancommunicator.discovery.Discovery
import com.lancommunicator.video.Video
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CallActivity : AppCompatActivity() {

    private lateinit var binding:     ActivityCallBinding
    private lateinit var discovery:   Discovery
    private lateinit var chat:        Chat
    private lateinit var audio:       Audio
    private lateinit var video:       Video
    private lateinit var videoGrid:   VideoGridManager
    private lateinit var cameraExec:  ExecutorService

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    private var startTime  = 0L
    private var chatOpen   = false
    private var localIp    = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityCallBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val mode   = intent.getStringExtra(Constants.EXTRA_MODE) ?: "call"
        val roomId = intent.getStringExtra(Constants.EXTRA_ROOM_ID)
        localIp    = NetworkUtils.getLocalIp(this)
        val myName = android.os.Build.MODEL

        // Toolbar labels
        binding.tvMode.text = if (mode == "call") "📡 Call Mode" else "🏠 Room $roomId"
        binding.tvStatus.text = "⏳ Discovering…"

        // Video grid
        videoGrid = VideoGridManager(binding.videoGrid, this)
        videoGrid.ensureTile("__local__", "📷 $myName (you)")

        // Services
        video = Video(
            onLocalBitmap  = { bmp -> runOnUiThread { videoGrid.updateFrame("__local__", bmp) } },
            onRemoteBitmap = { ip, bmp -> runOnUiThread { videoGrid.updateFrame(ip, bmp) } },
        )

        audio = Audio()
        audio.start()
        if (!audio.available) log("⚠ Microphone not available", "error")

        chat = Chat(deviceName = myName, onMessage = { sender, text ->
            runOnUiThread { log("$sender: $text", "peer") }
        })
        chat.start()

        discovery = Discovery(
            context      = this,
            deviceName   = myName,
            mode         = mode,
            roomId       = roomId,
            onPeerFound  = { peer -> runOnUiThread { onPeerFound(peer) } },
            onPeerLost   = { peer -> runOnUiThread { onPeerLost(peer) } },
        )
        discovery.start()

        // Camera
        cameraExec = Executors.newSingleThreadExecutor()
        startCamera()
        video.start()

        // Timer
        startTime = System.currentTimeMillis()
        tickTimer()

        // Button wiring
        binding.btnEndCall.setOnClickListener { finish() }

        binding.btnChat.setOnClickListener {
            chatOpen = !chatOpen
            binding.chatPanel.visibility = if (chatOpen) View.VISIBLE else View.GONE
            binding.btnChat.text = if (chatOpen) "✕ Chat" else "💬 Chat"
        }

        binding.btnSend.setOnClickListener { sendMessage() }
        binding.etMessage.setOnEditorActionListener { _, _, _ ->
            sendMessage(); true
        }
    }

    // ── Camera ────────────────────────────────────────────────

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { ia ->
                    ia.setAnalyzer(cameraExec) { img -> video.onCameraFrame(img) }
                }
            val selector = CameraSelector.DEFAULT_FRONT_CAMERA
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, selector, analysis)
            } catch (e: Exception) {
                log("⚠ Camera error: ${e.message}", "error")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // ── Discovery callbacks ───────────────────────────────────

    private fun onPeerFound(peer: Peer) {
        log("✅ ${peer.name} (${peer.ip}) joined", "system")
        videoGrid.ensureTile(peer.ip, peer.name)
        refreshPeerList()
        updateMediaPeers()
        val n = discovery.peerCount()
        binding.tvStatus.text = "🟢 Connected ($n peer${if (n != 1) "s" else ""})"
    }

    private fun onPeerLost(peer: Peer) {
        log("❌ ${peer.name} (${peer.ip}) left", "error")
        videoGrid.removeTile(peer.ip)
        refreshPeerList()
        updateMediaPeers()
        val n = discovery.peerCount()
        binding.tvStatus.text = if (n == 0) "⏳ Waiting for peers…"
        else "🟢 Connected ($n peer${if (n != 1) "s" else ""})"
    }

    // ── Chat ──────────────────────────────────────────────────

    private fun sendMessage() {
        val text = binding.etMessage.text?.toString()?.trim() ?: return
        if (text.isEmpty()) return
        binding.etMessage.setText("")
        log("You: $text", "self")
        val peers = discovery.getPeers()
        if (peers.isEmpty()) {
            log("(no peers — message not delivered)", "error")
        } else {
            chat.send(text, peers)
        }
    }

    // ── Helpers ───────────────────────────────────────────────

    private fun log(text: String, tag: String = "peer") {
        val ts  = timeFmt.format(Date())
        val line = "[$ts] $text\n"
        binding.tvChat.append(line)
        binding.scrollChat.post { binding.scrollChat.fullScroll(View.FOCUS_DOWN) }
    }

    private fun refreshPeerList() {
        val peers = discovery.getPeers()
        binding.tvPeers.text = if (peers.isEmpty()) "No peers yet"
        else peers.joinToString("\n") { "🟢 ${it.name}  (${it.ip})" }
    }

    private fun updateMediaPeers() {
        val peers = discovery.getPeers()
        audio.setPeers(peers)
        video.setPeers(peers)
    }

    private fun tickTimer() {
        scope.launch {
            while (isActive) {
                val elapsed = (System.currentTimeMillis() - startTime) / 1000
                val h = elapsed / 3600
                val m = (elapsed % 3600) / 60
                val s = elapsed % 60
                binding.tvTimer.text = "%02d:%02d:%02d".format(h, m, s)
                delay(1000)
            }
        }
    }

    // ── Lifecycle ─────────────────────────────────────────────

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        discovery.stop()
        chat.stop()
        audio.stop()
        video.stop()
        cameraExec.shutdown()
    }
}
