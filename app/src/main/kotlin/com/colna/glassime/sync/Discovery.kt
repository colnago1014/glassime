package com.colna.glassime.sync

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/**
 * 局域网自动发现：UDP 广播自己的端口和设备名，收到别人的信标就回调。
 * 不用 mDNS 是因为路由器经常把组播吃掉，广播一般没事。
 * 信标只带名字和端口，不带任何密钥信息。
 */
class Discovery(
    private val deviceName: String,
    private val tcpPort: Int,
    private val onFound: (host: String, port: Int, name: String) -> Unit,
) {

    companion object {
        const val UDP_PORT = 45871
        private const val MAGIC = "GLASSIME1"
        private const val BEACON_INTERVAL_MS = 1500L
    }

    private var socket: DatagramSocket? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    fun start() {
        if (running) return
        running = true
        val s = DatagramSocket(null).apply {
            reuseAddress = true
            broadcast = true
            bind(InetSocketAddress(UDP_PORT))
            soTimeout = 400
        }
        socket = s
        thread = Thread({ loop(s) }, "glassime-discovery").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        try {
            socket?.close()
        } catch (_: Throwable) {
            // 忽略
        }
        socket = null
    }

    private fun loop(s: DatagramSocket) {
        val buffer = ByteArray(512)
        var lastSend = 0L
        while (running) {
            val now = System.currentTimeMillis()
            if (now - lastSend > BEACON_INTERVAL_MS) {
                sendBeacon(s)
                lastSend = now
            }
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                s.receive(packet)
                handle(packet)
            } catch (_: SocketTimeoutException) {
                // 正常，下一轮继续
            } catch (_: Throwable) {
                if (!running) return
            }
        }
    }

    private fun sendBeacon(s: DatagramSocket) {
        try {
            val text = "$MAGIC|$tcpPort|$deviceName"
            val bytes = text.toByteArray(Charsets.UTF_8)
            s.send(
                DatagramPacket(
                    bytes, bytes.size,
                    InetAddress.getByName("255.255.255.255"), UDP_PORT,
                ),
            )
        } catch (_: Throwable) {
            // 网络没起来就下一轮再试
        }
    }

    private fun handle(packet: DatagramPacket) {
        val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
        val parts = text.split('|')
        if (parts.size < 3 || parts[0] != MAGIC) return
        val port = parts[1].toIntOrNull() ?: return
        val name = parts[2]
        if (name == deviceName) return
        val host = packet.address?.hostAddress ?: return
        onFound(host, port, name)
    }
}
