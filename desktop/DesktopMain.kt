package com.colna.glassime.desktop

import com.colna.glassime.sync.Discovery
import com.colna.glassime.sync.PeerChannel
import com.colna.glassime.sync.SyncClient
import com.colna.glassime.sync.SyncCrypto
import com.colna.glassime.sync.SyncServer
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.spec.SecretKeySpec

/**
 * Windows 端的剪贴板同步小客户端。
 *
 * 用法：
 *   java -cp "dist/desktop.jar;kotlin-stdlib.jar" com.colna.glassime.desktop.DesktopMainKt \
 *        --name 我的电脑 --pass 两端一致的口令
 *
 * 默认自动发现同一局域网里的设备，也可以 --peer 192.168.1.5:12345 手动连。
 */
object DesktopMain {

    private val peers = ConcurrentHashMap<String, PeerChannel>()
    private val keystores = ConcurrentHashMap<String, SecretKeySpec>()

    @Volatile
    private var lastRemote: String? = null

    @JvmStatic
    fun main(args: Array<String>) {
        val name = option(args, "--name") ?: ("PC-" + (System.getProperty("user.name") ?: "user"))
        val passphrase = option(args, "--pass") ?: "glassime"
        val requestedPort = option(args, "--port")?.toIntOrNull() ?: 0

        val keys = SyncCrypto.generateKeyPair()
        println("glassime desktop sync")
        println("  设备名: $name")
        println("  指纹  : ${SyncCrypto.fingerprint(SyncCrypto.encodePublicKey(keys.public))}")

        val server = SyncServer(keys, passphrase, name) { channel -> attach(channel) }
        val port = server.start(requestedPort)
        println("  监听  : 0.0.0.0:$port")

        val discovery = Discovery(name, port) { host, peerPort, peerName ->
            connect(keys, passphrase, name, host, peerPort, peerName)
        }
        discovery.start()

        option(args, "--peer")?.split(',')?.forEach { spec ->
            val host = spec.substringBefore(':')
            val peerPort = spec.substringAfter(':', "0").toIntOrNull()
            if (peerPort != null && peerPort > 0) {
                connect(keys, passphrase, name, host, peerPort, "$host:$peerPort")
            }
        }

        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        var lastSeen = readClipboard(clipboard)
        println("  剪贴板监听已启动，Ctrl+C 退出")

        while (true) {
            Thread.sleep(350)
            val current = readClipboard(clipboard)
            if (current == null || current == lastSeen) continue
            lastSeen = current
            if (current == lastRemote) continue
            broadcast(current)
            println("  -> 发送 ${current.take(40)}")
        }
    }

    private fun attach(channel: PeerChannel) {
        channel.listener = object : PeerChannel.Listener {
            override fun onReady(remoteName: String, fingerprint: String) {
                peers[channel.remoteAddress] = channel
                println("  == 已连接 $remoteName (${channel.remoteAddress}) 指纹 $fingerprint")
            }

            override fun onClip(text: String) {
                lastRemote = text
                val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                try {
                    clipboard.setContents(StringSelection(text), null)
                } catch (_: Throwable) {
                    // 剪贴板被别的程序独占时忽略
                }
                println("  <- 收到 ${text.take(40)}")
            }

            override fun onClosed(reason: String?) {
                peers.remove(channel.remoteAddress)
                println("  -- 断开 ${channel.remoteAddress} (${reason ?: "对方关闭"})")
            }
        }
        channel.start()
    }

    private fun connect(
        keys: java.security.KeyPair,
        passphrase: String,
        name: String,
        host: String,
        port: Int,
        label: String,
    ) {
        val key = "$host:$port"
        if (peers.containsKey(key)) return
        Thread {
            try {
                val channel = SyncClient(keys, passphrase, name).connect(host, port)
                attach(channel)
            } catch (t: Throwable) {
                println("  !! 连不上 $label: ${t.message}")
            }
        }.apply { isDaemon = true }.start()
    }

    private fun broadcast(text: String) {
        peers.values.forEach { it.sendClip(text) }
    }

    private fun readClipboard(clipboard: Clipboard): String? {
        return try {
            if (!clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) return null
            (clipboard.getData(DataFlavor.stringFlavor) as? String)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun option(args: Array<String>, flag: String): String? {
        val index = args.indexOf(flag)
        return if (index >= 0 && index + 1 < args.size) args[index + 1] else null
    }
}
