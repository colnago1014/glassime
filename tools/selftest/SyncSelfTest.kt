import com.colna.glassime.sync.PeerChannel
import com.colna.glassime.sync.SyncClient
import com.colna.glassime.sync.SyncCrypto
import com.colna.glassime.sync.SyncServer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * 不依赖 Android 的自测：在 localhost 上跑两个端点，验证
 * 1) ECDH 握手能完成 2) 剪贴板双向同步 3) 口令不对时拿到的是坏数据而不是明文。
 */
private var failures = 0

private fun check(name: String, condition: Boolean) {
    if (condition) {
        println("  PASS  $name")
    } else {
        failures++
        println("  FAIL  $name")
    }
}

fun main() {
    println("glassime sync self-test")
    testHandshakeAndClipBothWays()
    testWrongPassphraseFailsClosed()
    testFingerprintIsStable()
    println(if (failures == 0) "ALL PASSED" else "$failures FAILED")
    if (failures != 0) kotlin.system.exitProcess(1)
}

private class Peer(val name: String) {
    val keys = SyncCrypto.generateKeyPair()
    val inbox = LinkedBlockingQueue<String>()
    val ready = CountDownLatch(1)
    val readyName = java.util.concurrent.atomic.AtomicReference<String>()

    val listener = object : PeerChannel.Listener {
        override fun onReady(remoteName: String, fingerprint: String) {
            readyName.set(remoteName)
            ready.countDown()
        }

        override fun onClip(text: String) {
            inbox.add(text)
        }

        override fun onClosed(reason: String?) {
            // 测试里不关心断开原因
        }
    }

    fun role(pass: String) = listener
}

private fun testHandshakeAndClipBothWays() {
    println("[1] handshake + clip both ways")
    val passphrase = "correct horse battery staple"
    val alice = Peer("alice")
    val bob = Peer("bob")

    var aliceChannel: PeerChannel? = null
    val server = SyncServer(alice.keys, passphrase, "alice") { channel ->
        channel.listener = alice.listener
        aliceChannel = channel
        channel.start()
    }
    val port = server.start(0)

    val client = SyncClient(bob.keys, passphrase, "bob")
    val bobChannel = client.connect("127.0.0.1", port)
    bobChannel.listener = bob.listener
    bobChannel.start()

    check("bob 等到 alice 握手", bob.ready.await(5, TimeUnit.SECONDS))
    check("alice 认出了对端名字", bob.readyName.get() == "alice")

    Thread.sleep(300)
    val forward = bobChannel.sendClip("hello from bob")
    check("bob -> alice 发送成功", forward)
    val received = alice.inbox.poll(5, TimeUnit.SECONDS)
    check("alice 收到明文", received == "hello from bob")

    val back = aliceChannel?.sendClip("hi bob, 中文也行") ?: false
    check("alice -> bob 发送成功", back)
    val receivedBack = bob.inbox.poll(5, TimeUnit.SECONDS)
    check("bob 收到中文", receivedBack == "hi bob, 中文也行")

    bobChannel.close()
    server.close()
}

private fun testWrongPassphraseFailsClosed() {
    println("[2] wrong passphrase must not leak plaintext")
    val alice = Peer("alice")
    val mallory = Peer("mallory")

    var aliceChannel: PeerChannel? = null
    val server = SyncServer(alice.keys, "right-pass", "alice") { channel ->
        channel.listener = alice.listener
        aliceChannel = channel
        channel.start()
    }
    val port = server.start(0)

    val client = SyncClient(mallory.keys, "wrong-pass", "mallory")
    val channel = client.connect("127.0.0.1", port)
    channel.listener = mallory.listener
    channel.start()

    check("握手仍然完成（ECDH 不需要口令）", mallory.ready.await(5, TimeUnit.SECONDS))
    Thread.sleep(300)
    channel.sendClip("secret that must not leak")
    val leaked = alice.inbox.poll(2, TimeUnit.SECONDS)
    check("对端没有拿到明文", leaked == null)

    channel.close()
    server.close()
}

private fun testFingerprintIsStable() {
    println("[3] fingerprint")
    val keys = SyncCrypto.generateKeyPair()
    val encoded = SyncCrypto.encodePublicKey(keys.public)
    val a = SyncCrypto.fingerprint(encoded)
    val b = SyncCrypto.fingerprint(encoded)
    check("同一公钥指纹一致", a == b)
    check("指纹格式 A1B2-C3D4", Regex("^[0-9A-F]{4}-[0-9A-F]{4}$").matches(a))
    val other = SyncCrypto.fingerprint(SyncCrypto.encodePublicKey(SyncCrypto.generateKeyPair().public))
    check("不同公钥指纹不同", a != other)
}
