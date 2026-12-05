package com.colna.glassime

import android.content.Context
import com.osfans.trime.core.CandidateProto
import com.osfans.trime.core.Rime
import com.osfans.trime.core.RimeKeyEvent
import java.io.File

/**
 * 把 Rime 引擎接进输入法：负责部署数据、转发按键、拿候选和上屏文本。
 *
 * 数据布局（首次启动从 assets 复制一次）：
 *   files/rime/shared  <- assets/rime/shared（方案、词典、opencc）
 *   files/rime/user    <- 用户词典与编译产物
 */
object RimeEngine {

    private const val SHARED_VERSION = "3"
    private const val SCHEMA = "luna_pinyin_simp"

    @Volatile
    private var ready = false

    @Volatile
    private var deploying = false

    private var sharedDir: File? = null
    private var userDir: File? = null

    fun isReady(): Boolean = ready

    /** 首次调用会解压数据并部署，耗时几秒，务必放后台线程。 */
    fun ensureStarted(context: Context): Boolean {
        if (ready) return true
        if (deploying) return false
        deploying = true
        return try {
            val root = File(context.filesDir, "rime")
            val shared = File(root, "shared")
            val user = File(root, "user")
            user.mkdirs()
            val stamp = File(shared, ".version")
            if (!stamp.exists() || stamp.readText() != SHARED_VERSION) {
                shared.mkdirs()
                extractZip(context, "rime_data.zip", shared)
                stamp.writeText(SHARED_VERSION)
            }
            sharedDir = shared
            userDir = user
            val probe = File(shared, "opencc/t2s.json")
            android.util.Log.d(
                "GlassIME",
                "rime data check: t2s.exists=${probe.exists()} size=${if (probe.exists()) probe.length() else -1}",
            )
            Rime.startupRime(shared.absolutePath, user.absolutePath, "0.1.0", false)
            // 首次部署是异步的：等引擎真正就绪（能报出当前方案）再切方案
            var waited = 0
            while (waited < 30_000) {
                val current = runCatching { Rime.getCurrentRimeSchema() }.getOrDefault("")
                if (current.isNotEmpty()) break
                Thread.sleep(250)
                waited += 250
            }
            val schemas = runCatching { Rime.getRimeSchemaList().joinToString(",") { it.schemaId } }
                .getOrDefault("?")
            val picked = runCatching { Rime.selectRimeSchema(SCHEMA) }.getOrDefault(false)
            // luna_pinyin_simp 的简体开关叫 zh_simp（不是 simplification），切完方案再强制打开
            runCatching { Rime.setRimeOption("zh_simp", true) }
            runCatching { Rime.setRimeOption("ascii_punct", false) }
            val simp = runCatching { Rime.getRimeOption("zh_simp") }.getOrDefault(false)
            android.util.Log.d(
                "GlassIME",
                "rime ready after ${waited}ms, picked=$picked, simp=$simp, current=${runCatching { Rime.getCurrentRimeSchema() }.getOrDefault("?")}, schemas=$schemas",
            )
            ready = true
            android.util.Log.d("GlassIME", "rime ready, shared=${shared.absolutePath}")
            true
        } catch (t: Throwable) {
            android.util.Log.e("GlassIME", "rime start failed", t)
            false
        } finally {
            deploying = false
        }
    }

    /** assets 里的 rime 数据是打包好的 zip，解压到 files 目录。 */
    private fun extractZip(context: Context, assetName: String, dest: File) {
        val buffer = ByteArray(64 * 1024)
        var count = 0
        context.assets.open(assetName).use { input ->
            java.util.zip.ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val target = File(dest, entry.name)
                    if (entry.isDirectory) {
                        target.mkdirs()
                        continue
                    }
                    target.parentFile?.mkdirs()
                    target.outputStream().use { output ->
                        while (true) {
                            val read = zip.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                    zip.closeEntry()
                    count++
                }
            }
        }
        android.util.Log.d("GlassIME", "rime data extracted: $count files")
    }

    private fun keycodeOf(name: String): Int = RimeKeyEvent.getKeycodeByName(name)

    /** 按键转发：字母、退格、空格、回车、数字符号。 */
    fun sendKey(name: String): Boolean {
        if (!ready) return false
        val code = runCatching { keycodeOf(name) }.getOrNull() ?: return false
        return runCatching { Rime.processRimeKey(code, 0) }.getOrDefault(false)
    }

    fun sendChar(ch: Char): Boolean {
        val name = when (ch) {
            ' ' -> "space"
            else -> ch.lowercaseChar().toString()
        }
        return sendKey(name)
    }

    fun backspace(): Boolean = sendKey("BackSpace")

    fun candidates(limit: Int = 9): List<String> {
        if (!ready) return emptyList()
        return runCatching {
            Rime.getRimeCandidates(0, limit).mapNotNull { it.text }
        }.getOrDefault(emptyList())
    }

    fun rawInput(): String {
        if (!ready) return ""
        return runCatching { Rime.getRimeContext()?.input ?: "" }.getOrDefault("")
    }

    fun preedit(): String {
        if (!ready) return ""
        return runCatching { Rime.getRimeContext()?.composition?.preedit ?: "" }.getOrDefault("")
    }

    fun select(index: Int): String? {
        if (!ready) return null
        return runCatching {
            // global = true：index 是整份候选表里的位置（我们一页最多取 30 个），
            // 用 false 只能选到当前页内的前几个，靠后的点了没反应
            if (!Rime.selectRimeCandidate(index, true)) return null
            val commit = Rime.getRimeCommit()
            Rime.getRimeContext() // 让引擎推进一次状态
            commit?.text
        }.getOrNull()
    }

    /** 提交当前拼写（空格/回车时用），返回要上屏的文本。 */
    fun commitComposition(): String? {
        if (!ready) return null
        return runCatching {
            if (!Rime.commitRimeComposition()) return null
            Rime.getRimeCommit()?.text
        }.getOrNull()
    }

    fun clear() {
        if (!ready) return
        runCatching { Rime.clearRimeComposition() }
    }

    /** 退出时把用户词典落盘（选词习惯保留）。 */
    fun syncUserData() {
        if (!ready) return
        runCatching { Rime.syncRimeUserData() }
    }

    fun candidatesDetailed(limit: Int = 9): List<CandidateProto> {
        if (!ready) return emptyList()
        return runCatching { Rime.getRimeCandidates(0, limit).toList() }.getOrDefault(emptyList())
    }
}
