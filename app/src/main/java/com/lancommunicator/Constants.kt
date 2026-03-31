package com.lancommunicator

/**
 * Shared protocol constants — must match the PC app exactly.
 *
 * PC app ports (discovery.py / chat.py / audio.py / video.py):
 *   55000  UDP  Discovery beacons
 *   55001  UDP  Chat messages
 *   55002  UDP  Audio frames
 *   55003  UDP  Video frames
 */
object Constants {
    const val PORT_DISCOVERY = 55000
    const val PORT_CHAT      = 55001
    const val PORT_AUDIO     = 55002
    const val PORT_VIDEO     = 55003

    const val BROADCAST_ADDR = "255.255.255.255"

    /** How often we broadcast our presence (ms) */
    const val DISCOVERY_INTERVAL_MS = 2_000L

    /** Peer is considered gone after this silence (ms) */
    const val PEER_TIMEOUT_MS = 8_000L

    /** Discovery beacon prefix — matches PC discovery.py */
    const val BEACON_PREFIX = "LAN_COMM"

    /** Video tick rate */
    const val VIDEO_FPS = 20

    /** Audio sample rate — must match PC audio.py */
    const val AUDIO_SAMPLE_RATE = 44_100
    const val AUDIO_CHANNELS    = 1          // mono
    const val AUDIO_CHUNK_MS    = 20         // 20 ms frames

    /** Max UDP payload (bytes) — video frames are JPEG-compressed to fit */
    const val MAX_UDP_PAYLOAD   = 65_000

    /** JPEG quality for video frames sent over the network */
    const val VIDEO_JPEG_QUALITY = 50

    /** Intent extras */
    const val EXTRA_MODE    = "mode"
    const val EXTRA_ROOM_ID = "room_id"
}
