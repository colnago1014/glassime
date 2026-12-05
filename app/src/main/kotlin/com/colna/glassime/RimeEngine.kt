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

    private const val SHARED_VERSION = "1"
    private const val SCHEMA = "luna_pinyin_simp"

    @Volatile
    private var ready = false

    @Volatile
    private var deploying = false

    private var sharedDir: File? = null
    private var userDir: File? = null

    fun isReady(): Boolean = ready

    /** 首次调用会复制数据并部署，耗时几秒，务必放后台线程。 */
    fun ensureStarted(context: Context): Boolean {
        if (ready) return true
        if (deploying) return false
        deploying = true
        return try {
            val root = File(context.filesDir, "rime")
            val shared = File(root, "shared")
            val user = File(root, "user")
            user.mkdirs()
            if (!shared.exists() || shared.length() == 0L || !File(shared, ".version").exists()) {
                copyAssets(context, "rime/shared", shared)
                File(shared, ".version").writeText(SHARED_VERSION)
            }
            sharedDir = shared
            userDir = user
            Rime.startupRime(shared.absolutePath, user.absolutePath, "0.1.0", false)
            // 选一个简体全拼方案；失败也不致命，保持默认方案
            runCatching { Rime.selectRimeSchema(SCHEMA) }
            runCatching { Rime.setRimeOption("simplification", true) }
            ready = true
            true
        } catch (t: Throwable) {
            android.util.Log.e("GlassIME", "rime start failed", t)
            false
        } finally {
            deploying = false
        }
    }

    private fun copyAssets(context: Context, assetPath: String, dest: File) {
        val children = context.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            return
        }
        dest.mkdirs()
        for (name in children) {
            copyAssets(context, "$assetPath/$name", File(dest, name))
        }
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
            if (!Rime.selectRimeCandidate(index, false)) return null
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

    fun candidatesDetailed(limit: Int = 9): List<CandidateProto> {
        if (!ready) return emptyList()
        return runCatching { Rime.getRimeCandidates(0, limit).toList() }.getOrDefault(emptyList())
    }
}
