package com.colna.glassime.sync

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.security.KeyPair
import javax.crypto.spec.SecretKeySpec

/**
 * 一条已建立（或正在建立）的对端连接。
 * 流程：双方各发 HELLO（设备名 + 公钥）-> ECDH -> 派生会话密钥 -> 之后所有剪贴板内容加密。
 */
class PeerChannel(
    private val socket: Socket,
    private val keyPair: KeyPair,
    private val passphrase: String,
    private val deviceName: String,
) : Closeable {

    interface Listener {
        fun onReady(remoteName: String, fingerprint: String)
        fun onClip(text: String)
        fun onClosed(reason: String?)
    }

    var listener: Listener? = null

    val remoteAddress: String
        get() = socket.inetAddress?.hostAddress ?: ""

    private val writeLock = Any()
    @Volatile private var output: DataOutputStream? = null
    @Volatile private var sessionKey: SecretKeySpec? = null
    @Volatile private var closed = false

    fun start() {
        Thread({ runLoop() }, "glassime-peer").apply {
            isDaemon = true
            start()
        }
    }

    fun isReady(): Boolean = sessionKey != null && !closed

    private fun runLoop() {
        try {
            socket.tcpNoDelay = true
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            Wire.writeFrame(
                out, Wire.HELLO,
                Wire.helloPayload(deviceName, SyncCrypto.encodePublicKey(keyPair.public)),
            )
            output = out

            val hello = Wire.readFrame(input) ?: throw IOException("端点在握手时断开")
            if (hello.type != Wire.HELLO) throw IOException("握手消息类型不对: ${hello.type}")

            val (peerName, peerKeyBytes) = Wire.parseHello(hello.payload)
            val secret = SyncCrypto.sharedSecret(keyPair.private, SyncCrypto.decodePublicKey(peerKeyBytes))
            val key = SyncCrypto.sessionKey(secret, passphrase)
            sessionKey = key
            listener?.onReady(peerName, SyncCrypto.fingerprint(peerKeyBytes))

            while (!closed) {
                val frame = Wire.readFrame(input) ?: break
                when (frame.type) {
                    Wire.CLIP -> {
                        val text = String(SyncCrypto.open(key, frame.payload), Charsets.UTF_8)
                        listener?.onClip(text)
                    }

                    Wire.PING -> synchronized(writeLock) { Wire.writeFrame(out, Wire.PING, ByteArray(0)) }
                    Wire.BYE -> break
                }
            }
            listener?.onClosed(null)
        } catch (t: Throwable) {
            if (!closed) listener?.onClosed(t.message ?: t.javaClass.simpleName)
        } finally {
            close()
        }
    }

    /** 返回 false 表示这条连接还没握手完成或已经断了。 */
    fun sendClip(text: String): Boolean {
        val out = output ?: return false
        val key = sessionKey ?: return false
        if (closed) return false
        return try {
            synchronized(writeLock) {
                Wire.writeFrame(out, Wire.CLIP, SyncCrypto.seal(key, text.toByteArray(Charsets.UTF_8)))
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            socket.close()
        } catch (_: Throwable) {
            // 已经断了就算了
        }
    }
}
