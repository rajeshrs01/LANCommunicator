package com.lancommunicator.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.lancommunicator.Constants
import com.lancommunicator.NetworkUtils
import com.lancommunicator.databinding.ActivitySetupBinding

class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding

    private val requiredPermissions = arrayOf(
        Manifest.permission.CAMERA,
        Manifest.permission.RECORD_AUDIO,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Show device info
        val ip   = NetworkUtils.getLocalIp(this)
        val name = android.os.Build.MODEL
        binding.tvDeviceInfo.text = "Device: $name  ·  IP: $ip"

        // Mode toggle
        binding.rgMode.setOnCheckedChangeListener { _, checkedId ->
            val isRoom = checkedId == binding.rbRoom.id
            binding.etRoomId.isEnabled = isRoom
            binding.tilRoomId.alpha = if (isRoom) 1f else 0.4f
        }
        binding.tilRoomId.alpha = 0.4f

        // Start button
        binding.btnStart.setOnClickListener { tryStart() }

        // Request permissions
        requestMissingPermissions()
    }

    private fun tryStart() {
        val mode = if (binding.rbRoom.isChecked) "room" else "call"
        var roomId: String? = null

        if (mode == "room") {
            roomId = binding.etRoomId.text?.toString()?.trim() ?: ""
            if (roomId.length != 4 || !roomId.all { it.isDigit() }) {
                Toast.makeText(this, "Please enter exactly 4 digits for Room ID",
                    Toast.LENGTH_SHORT).show()
                return
            }
        }

        if (!hasAllPermissions()) {
            Toast.makeText(this, "Camera and microphone permissions are required",
                Toast.LENGTH_SHORT).show()
            requestMissingPermissions()
            return
        }

        startActivity(Intent(this, CallActivity::class.java).apply {
            putExtra(Constants.EXTRA_MODE, mode)
            putExtra(Constants.EXTRA_ROOM_ID, roomId)
        })
    }

    private fun hasAllPermissions() = requiredPermissions.all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestMissingPermissions() {
        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
        }
    }
}
