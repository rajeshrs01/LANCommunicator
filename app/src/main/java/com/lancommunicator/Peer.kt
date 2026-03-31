package com.lancommunicator

data class Peer(
    val ip: String,
    val name: String,
    var lastSeen: Long = System.currentTimeMillis()
)
