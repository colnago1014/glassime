import com.colna.glassime.sync.PeerChannel
import com.colna.glassime.sync.SyncCrypto
import com.colna.glassime.sync.SyncServer

/** 测试用的假设备：开一个监听端，连上就发一条剪贴板。 */
fun main(args: Array<String>) {
    val port = args.getOrNull(0)?.toIntOrNull() ?: 46000
    val passphrase = args.getOrNull(1) ?: "test123"
    val payload = args.getOrNull(2) ?: "你好 from android 同步测试"

    val keys = SyncCrypto.generateKeyPair()
    val server = SyncServer(keys, passphrase, "fake-android") { channel ->
        channel.listener = object : PeerChannel.Listener {
            override fun onReady(remoteName: String, fingerprint: String) {
                println("READY $remoteName")
                Thread {
                    Thread.sleep(700)
                    val ok = channel.sendClip(payload)
                    println("SENT ok=$ok")
                }.apply { isDaemon = true }.start()
            }

            override fun onClip(text: String) {
                println("RECV $text")
            }

            override fun onClosed(reason: String?) {
                println("CLOSED ${reason ?: "-"}")
            }
        }
        channel.start()
    }
    val bound = server.start(port)
    println("LISTENING $bound")
    Thread.sleep(45_000)
    server.close()
}
