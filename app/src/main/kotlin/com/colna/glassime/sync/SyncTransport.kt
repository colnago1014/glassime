package com.colna.glassime.sync

import java.io.Closeable
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyPair

/** 局域网监听端。每来一条连接就交给 onPeer，由调用方挂监听并 start()。 */
class SyncServer(
    private val keyPair: KeyPair,
    private val passphrase: String,
    private val deviceName: String,
    private val onPeer: (PeerChannel) -> Unit,
) : Closeable {

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

    var port: Int = 0
        private set

    fun start(preferredPort: Int = 0): Int {
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(preferredPort))
        serverSocket = socket
        port = socket.localPort
        acceptThread = Thread({ acceptLoop(socket) }, "glassime-accept").apply {
            isDaemon = true
            start()
        }
        return port
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            try {
                val client = socket.accept()
                client.tcpNoDelay = true
                onPeer(PeerChannel(client, keyPair, passphrase, deviceName))
            } catch (_: Throwable) {
                if (socket.isClosed) return
            }
        }
    }

    override fun close() {
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
            // 忽略
        }
        serverSocket = null
    }
}

/** 主动连对端。 */
class SyncClient(
    private val keyPair: KeyPair,
    private val passphrase: String,
    private val deviceName: String,
) {
    fun connect(host: String, port: Int, timeoutMs: Int = 4000): PeerChannel {
        val socket = Socket()
        socket.connect(InetSocketAddress(host, port), timeoutMs)
        return PeerChannel(socket, keyPair, passphrase, deviceName)
    }
}
